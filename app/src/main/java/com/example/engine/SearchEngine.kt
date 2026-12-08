package com.example.engine

import android.net.Uri
import android.util.Xml
import com.example.data.SearchSourceDao
import com.example.data.SearchSourceEntity
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser

data class SearchResultItem(
  val id: String,
  val title: String,
  val sizeBytes: Long,
  val sourceName: String,
  val category: String,
  val seeders: Int,
  val leechers: Int,
  val downloadUrl: String, // magnet:, .torrent URL, or direct HTTP media URL
  val infoHash: String = "",
  val quality: String = "",
  val isDirectHttp: Boolean = false
)

enum class ProviderSearchStatus {
  SEARCHING,
  DONE,
  EMPTY,
  TIMED_OUT,
  ERROR
}

data class ProviderStatusSnapshot(
  val sourceId: String,
  val sourceName: String,
  val status: ProviderSearchStatus,
  val resultCount: Int = 0,
  val message: String = ""
)

/**
 * Real parallel multi-source search engine querying public open APIs & RSS/Torznab feeds
 * with error isolation, deduplication, and per-provider status tracking.
 */
class SearchEngine(
  baseClient: OkHttpClient,
  private val sourceDao: SearchSourceDao
) {
  private val searchClient =
    baseClient.newBuilder()
      .connectTimeout(8, TimeUnit.SECONDS)
      .readTimeout(10, TimeUnit.SECONDS)
      .build()

  suspend fun ensureDefaultSources() {
    val existing = sourceDao.getEnabled()
    val allExisting = mutableListOf<SearchSourceEntity>()
    if (existing.isEmpty()) {
      sourceDao.upsertAll(defaultSources())
    }
    allExisting.clear()
  }

  suspend fun searchParallel(
    query: String,
    category: String,
    onProviderUpdate: (List<ProviderStatusSnapshot>) -> Unit
  ): List<SearchResultItem> = withContext(Dispatchers.IO) {
    val sources = sourceDao.getEnabled()
    if (sources.isEmpty() || query.isBlank()) return@withContext emptyList()

    val statuses =
      sources.associateBy(
        { it.id },
        { ProviderStatusSnapshot(it.id, it.name, ProviderSearchStatus.SEARCHING) }
      ).toMutableMap()
    onProviderUpdate(statuses.values.toList())

    val allResults =
      coroutineScope {
        sources.map { src ->
          async {
            val startMs = System.currentTimeMillis()
            val res = runCatching { queryProvider(src, query, category) }
            val elapsed = System.currentTimeMillis() - startMs
            res.fold(
              onSuccess = { items ->
                statuses[src.id] =
                  ProviderStatusSnapshot(
                    sourceId = src.id,
                    sourceName = src.name,
                    status = if (items.isEmpty()) ProviderSearchStatus.EMPTY else ProviderSearchStatus.DONE,
                    resultCount = items.size
                  )
                sourceDao.upsert(src.copy(lastStatus = if (items.isEmpty()) "Empty" else "OK (${items.size})", lastLatencyMs = elapsed))
                onProviderUpdate(statuses.values.toList())
                items
              },
              onFailure = { err ->
                val timedOut = err.message?.contains("timeout", true) == true
                statuses[src.id] =
                  ProviderStatusSnapshot(
                    sourceId = src.id,
                    sourceName = src.name,
                    status = if (timedOut) ProviderSearchStatus.TIMED_OUT else ProviderSearchStatus.ERROR,
                    message = err.message ?: "Error"
                  )
                sourceDao.upsert(src.copy(lastStatus = if (timedOut) "Timeout" else "Error", lastLatencyMs = elapsed))
                onProviderUpdate(statuses.values.toList())
                emptyList()
              }
            )
          }
        }.awaitAll().flatten()
      }

    // Deduplicate by infoHash or normalized title
    val deduped = linkedMapOf<String, SearchResultItem>()
    allResults.forEach { item ->
      val key =
        if (item.infoHash.isNotBlank()) item.infoHash.lowercase()
        else item.title.lowercase().replace(Regex("[^a-z0-9]"), "") + "_" + item.sourceName
      val existing = deduped[key]
      if (existing == null || item.seeders > existing.seeders) {
        deduped[key] = item
      }
    }
    deduped.values.sortedByDescending { it.seeders }
  }

  private fun queryProvider(
    source: SearchSourceEntity,
    query: String,
    category: String
  ): List<SearchResultItem> {
    val encoded = Uri.encode(query)
    return when (source.kind) {
      "ARCHIVE" -> queryInternetArchive(encoded, category)
      "YTS" -> if (category == "All" || category == "Movies") queryYts(encoded) else emptyList()
      "EZTV" -> if (category == "All" || category == "TV") queryEztv(encoded) else emptyList()
      "TORRENTS_CSV" -> queryTorrentsCsv(encoded, category)
      "NYAA_RSS" -> if (category == "All" || category == "Anime") queryRssTorznab(source.name, "https://nyaa.si/?page=rss&q=$encoded", "Anime") else emptyList()
      "SOLID" -> querySolidTorrents(encoded, category)
      "TORZNAB" -> queryRssTorznab(source.name, source.endpointUrl.replace("{query}", encoded), category)
      else -> emptyList()
    }
  }

  private fun queryInternetArchive(encodedQuery: String, category: String): List<SearchResultItem> {
    val mediaTypeFilter =
      when (category) {
        "Movies", "TV", "Anime" -> "+AND+mediatype:(movies)"
        "Music" -> "+AND+mediatype:(audio)"
        "Books" -> "+AND+mediatype:(texts)"
        else -> ""
      }
    val url =
      "https://archive.org/advancedsearch.php?q=$encodedQuery$mediaTypeFilter&fl[]=identifier,title,mediatype,item_size&rows=15&output=json"
    val body = fetchString(url) ?: return emptyList()
    val docs = JSONObject(body).optJSONObject("response")?.optJSONArray("docs") ?: return emptyList()
    return (0 until docs.length()).mapNotNull { i ->
      val d = docs.getJSONObject(i)
      val id = d.optString("identifier").takeIf { it.isNotBlank() } ?: return@mapNotNull null
      val title = d.optString("title", id)
      val size = d.optLong("item_size", -1L)
      val mt = d.optString("mediatype", "media")
      SearchResultItem(
        id = "archive_$id",
        title = title,
        sizeBytes = size,
        sourceName = "Internet Archive",
        category = mt.replaceFirstChar { it.uppercase() },
        seeders = 100,
        leechers = 0,
        downloadUrl = "https://archive.org/download/$id/${id}_archive.torrent",
        isDirectHttp = false
      )
    }
  }

  private fun queryYts(encodedQuery: String): List<SearchResultItem> {
    val url = "https://yts.mx/api/v2/list_movies.json?query_term=$encodedQuery&limit=15"
    val body = fetchString(url) ?: return emptyList()
    val movies = JSONObject(body).optJSONObject("data")?.optJSONArray("movies") ?: return emptyList()
    val out = mutableListOf<SearchResultItem>()
    for (i in 0 until movies.length()) {
      val m = movies.getJSONObject(i)
      val title = m.optString("title_long", m.optString("title"))
      val torrents = m.optJSONArray("torrents") ?: continue
      for (tIdx in 0 until torrents.length()) {
        val t = torrents.getJSONObject(tIdx)
        val hash = t.optString("hash")
        val quality = t.optString("quality")
        out.add(
          SearchResultItem(
            id = "yts_${hash}_$quality",
            title = "$title [$quality]",
            sizeBytes = t.optLong("size_bytes", -1L),
            sourceName = "YTS",
            category = "Movies",
            seeders = t.optInt("seeds", 0),
            leechers = t.optInt("peers", 0),
            downloadUrl = "magnet:?xt=urn:btih:$hash&dn=${Uri.encode("$title $quality")}",
            infoHash = hash,
            quality = quality
          )
        )
      }
    }
    return out
  }

  private fun queryEztv(encodedQuery: String): List<SearchResultItem> {
    val url = "https://eztvx.to/api/get-torrents?limit=20&page=1"
    val body = fetchString(url) ?: return emptyList()
    val torrents = JSONObject(body).optJSONArray("torrents") ?: return emptyList()
    val needle = Uri.decode(encodedQuery).lowercase()
    return (0 until torrents.length()).mapNotNull { i ->
      val t = torrents.getJSONObject(i)
      val title = t.optString("title")
      if (!title.lowercase().contains(needle)) return@mapNotNull null
      SearchResultItem(
        id = "eztv_${t.optString("id")}",
        title = title,
        sizeBytes = t.optString("size_bytes").toLongOrNull() ?: -1L,
        sourceName = "EZTV",
        category = "TV",
        seeders = t.optInt("seeds", 0),
        leechers = t.optInt("peers", 0),
        downloadUrl = t.optString("magnet_url"),
        infoHash = t.optString("hash")
      )
    }
  }

  private fun queryTorrentsCsv(encodedQuery: String, category: String): List<SearchResultItem> {
    val url = "https://torrents-csv.com/service/search?q=$encodedQuery&size=20"
    val body = fetchString(url) ?: return emptyList()
    val arr = JSONObject(body).optJSONArray("torrents") ?: return emptyList()
    return (0 until arr.length()).mapNotNull { i ->
      val t = arr.getJSONObject(i)
      val hash = t.optString("infohash").takeIf { it.isNotBlank() } ?: return@mapNotNull null
      val name = t.optString("name", hash)
      SearchResultItem(
        id = "tcsv_$hash",
        title = name,
        sizeBytes = t.optLong("size_bytes", -1L),
        sourceName = "Torrents-CSV",
        category = category,
        seeders = t.optInt("seeders", 0),
        leechers = t.optInt("leechers", 0),
        downloadUrl = "magnet:?xt=urn:btih:$hash&dn=${Uri.encode(name)}",
        infoHash = hash
      )
    }
  }

  private fun querySolidTorrents(encodedQuery: String, category: String): List<SearchResultItem> {
    val url = "https://solidtorrents.to/api/v1/search?q=$encodedQuery&sort=seeders"
    val body = fetchString(url) ?: return emptyList()
    val arr = JSONObject(body).optJSONArray("results") ?: return emptyList()
    return (0 until arr.length()).mapNotNull { i ->
      val t = arr.getJSONObject(i)
      val magnet = t.optString("magnet").takeIf { it.isNotBlank() } ?: return@mapNotNull null
      val swarm = t.optJSONObject("swarm")
      SearchResultItem(
        id = "solid_${t.optString("_id", i.toString())}",
        title = t.optString("title"),
        sizeBytes = t.optLong("size", -1L),
        sourceName = "SolidTorrents",
        category = t.optString("category", category),
        seeders = swarm?.optInt("seeders", 0) ?: 0,
        leechers = swarm?.optInt("leechers", 0) ?: 0,
        downloadUrl = magnet,
        infoHash = t.optString("infohash")
      )
    }
  }

  private fun queryRssTorznab(sourceName: String, url: String, category: String): List<SearchResultItem> {
    val xml = fetchString(url) ?: return emptyList()
    val results = mutableListOf<SearchResultItem>()
    val parser = Xml.newPullParser()
    parser.setInput(xml.reader())
    var event = parser.eventType
    var inItem = false
    var title = ""
    var link = ""
    var size = -1L
    var seeders = 0
    var leechers = 0
    var hash = ""

    while (event != XmlPullParser.END_DOCUMENT) {
      when (event) {
        XmlPullParser.START_TAG -> {
          val tag = parser.name
          if (tag == "item") {
            inItem = true
            title = ""; link = ""; size = -1L; seeders = 0; leechers = 0; hash = ""
          } else if (inItem) {
            when (tag) {
              "title" -> title = parser.nextText().trim()
              "link" -> link = parser.nextText().trim()
              "nyaa:seeders" -> seeders = parser.nextText().toIntOrNull() ?: 0
              "nyaa:leechers" -> leechers = parser.nextText().toIntOrNull() ?: 0
              "nyaa:infoHash" -> hash = parser.nextText().trim()
              "enclosure" -> {
                val encUrl = parser.getAttributeValue(null, "url")
                if (!encUrl.isNullOrBlank()) link = encUrl
                val encLen = parser.getAttributeValue(null, "length")?.toLongOrNull()
                if (encLen != null && encLen > 0) size = encLen
              }
              "torznab:attr" -> {
                val attrName = parser.getAttributeValue(null, "name")
                val attrVal = parser.getAttributeValue(null, "value")
                when (attrName) {
                  "seeders" -> seeders = attrVal?.toIntOrNull() ?: seeders
                  "peers" -> leechers = attrVal?.toIntOrNull() ?: leechers
                  "size" -> size = attrVal?.toLongOrNull() ?: size
                  "magneturl" -> if (!attrVal.isNullOrBlank()) link = attrVal
                  "infohash" -> if (!attrVal.isNullOrBlank()) hash = attrVal
                }
              }
            }
          }
        }
        XmlPullParser.END_TAG -> {
          if (parser.name == "item" && inItem && title.isNotBlank() && link.isNotBlank()) {
            val magnetOrLink =
              if (hash.isNotBlank() && !link.startsWith("magnet:")) {
                "magnet:?xt=urn:btih:$hash&dn=${Uri.encode(title)}"
              } else link
            results.add(
              SearchResultItem(
                id = "${sourceName}_${results.size}_$hash",
                title = title,
                sizeBytes = size,
                sourceName = sourceName,
                category = category,
                seeders = seeders,
                leechers = leechers,
                downloadUrl = magnetOrLink,
                infoHash = hash
              )
            )
            inItem = false
          }
        }
      }
      event = parser.next()
    }
    return results
  }

  private fun fetchString(url: String): String? {
    val req = Request.Builder().url(url).header("User-Agent", "UDM/1.5").build()
    searchClient.newCall(req).execute().use { resp ->
      if (!resp.isSuccessful) return null
      return resp.body?.string()
    }
  }

  companion object {
    fun defaultSources(): List<SearchSourceEntity> =
      listOf(
        SearchSourceEntity("archive", "Internet Archive", "All,Movies,Music,Books", "https://archive.org", "ARCHIVE", true, true),
        SearchSourceEntity("yts", "YTS", "Movies", "https://yts.mx", "YTS", true, true),
        SearchSourceEntity("eztv", "EZTV", "TV", "https://eztvx.to", "EZTV", true, true),
        SearchSourceEntity("torrents_csv", "Torrents-CSV", "All,Movies,TV,Music,Apps", "https://torrents-csv.com", "TORRENTS_CSV", true, true),
        SearchSourceEntity("nyaa", "Nyaa", "Anime", "https://nyaa.si", "NYAA_RSS", true, true),
        SearchSourceEntity("solid", "SolidTorrents", "All,Movies,TV,Music,Apps", "https://solidtorrents.to", "SOLID", true, true)
      )
  }
}
