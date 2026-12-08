package com.example.engine

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import androidx.documentfile.provider.DocumentFile
import com.example.data.DownloadDao
import com.example.data.DownloadEntity
import com.example.data.TransferKind
import com.example.data.TransferStatus
import com.example.data.UdmSettings
import java.io.File
import java.io.FileInputStream
import java.io.RandomAccessFile
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

data class UrlProbeResult(
  val finalUrl: String,
  val fileName: String,
  val totalBytes: Long,
  val mimeType: String,
  val supportsRange: Boolean,
  val eTag: String,
  val lastModified: String,
  val isAccessible: Boolean,
  val errorMessage: String? = null
)

data class DownloadCompletionEvent(val id: String, val title: String, val filePath: String)

/**
 * Multi-part & resumable HTTP/HTTPS + HLS/DASH download engine backed by OkHttp,
 * RandomAccessFile, SAF DocumentFile export, and Room persistence.
 */
class HttpDownloadEngine(
  private val context: Context,
  private val client: OkHttpClient,
  private val downloadDao: DownloadDao,
  private val hlsDashEngine: HlsDashEngine
) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val activeJobs = ConcurrentHashMap<String, Job>()
  private val activeCalls = ConcurrentHashMap<String, CopyOnWriteArrayList<Call>>()
  private val pauseFlags = ConcurrentHashMap<String, AtomicBoolean>()
  private val deletedIds = ConcurrentHashMap.newKeySet<String>()

  private val _completions = MutableSharedFlow<DownloadCompletionEvent>(extraBufferCapacity = 16)
  val completions: SharedFlow<DownloadCompletionEvent> = _completions

  fun baseDownloadDir(): File {
    val ext = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
    val dir = File(ext ?: context.filesDir, "UDM")
    if (!dir.exists()) dir.mkdirs()
    return dir
  }

  fun hasEnoughStorage(requiredBytes: Long): Boolean {
    if (requiredBytes <= 0L) return true
    return runCatching {
        val stat = StatFs(baseDownloadDir().absolutePath)
        stat.availableBytes > requiredBytes + (16L * 1024L * 1024L)
      }
      .getOrDefault(true)
  }

  fun probeUrl(
    url: String,
    referer: String = "",
    userAgent: String = VideoExtractorEngine.DEFAULT_UA
  ): UrlProbeResult {
    return runCatching {
        val headReq =
          Request.Builder()
            .url(url)
            .head()
            .header("User-Agent", userAgent)
            .apply { if (referer.isNotBlank()) header("Referer", referer) }
            .build()

        client.newCall(headReq).execute().use { resp ->
          val finalUrl = resp.request.url.toString()
          val length = resp.header("Content-Length")?.toLongOrNull() ?: -1L
          val acceptRanges = resp.header("Accept-Ranges")?.contains("bytes", true) == true
          val mime = resp.header("Content-Type")?.substringBefore(';')?.trim().orEmpty()
          val disp = resp.header("Content-Disposition")
          val eTag = resp.header("ETag").orEmpty()
          val lastMod = resp.header("Last-Modified").orEmpty()

          if (resp.isSuccessful && (length >= 0L || acceptRanges)) {
            return@runCatching UrlProbeResult(
              finalUrl = finalUrl,
              fileName = FormatUtils.guessFileName(finalUrl, disp, mime),
              totalBytes = length,
              mimeType = mime.ifBlank { "application/octet-stream" },
              supportsRange = acceptRanges && length > 0L,
              eTag = eTag,
              lastModified = lastMod,
              isAccessible = true
            )
          }
        }

        // Fallback Range: bytes=0-0 probe when servers reject HEAD
        val rangeReq =
          Request.Builder()
            .url(url)
            .get()
            .header("User-Agent", userAgent)
            .header("Range", "bytes=0-0")
            .apply { if (referer.isNotBlank()) header("Referer", referer) }
            .build()

        client.newCall(rangeReq).execute().use { resp ->
          val finalUrl = resp.request.url.toString()
          val contentRange = resp.header("Content-Range")
          val totalFromRange = contentRange?.substringAfter('/')?.toLongOrNull() ?: -1L
          val length =
            if (totalFromRange > 0L) totalFromRange
            else resp.header("Content-Length")?.toLongOrNull() ?: -1L
          val mime = resp.header("Content-Type")?.substringBefore(';')?.trim().orEmpty()
          val disp = resp.header("Content-Disposition")
          val eTag = resp.header("ETag").orEmpty()
          val lastMod = resp.header("Last-Modified").orEmpty()
          val ok = resp.isSuccessful || resp.code == 206
          UrlProbeResult(
            finalUrl = finalUrl,
            fileName = FormatUtils.guessFileName(finalUrl, disp, mime),
            totalBytes = length,
            mimeType = mime.ifBlank { "application/octet-stream" },
            supportsRange = resp.code == 206 && length > 0L,
            eTag = eTag,
            lastModified = lastMod,
            isAccessible = ok,
            errorMessage = if (!ok) "HTTP ${resp.code}" else null
          )
        }
      }
      .getOrElse { err ->
        UrlProbeResult(
          finalUrl = url,
          fileName = FormatUtils.guessFileName(url),
          totalBytes = -1L,
          mimeType = "application/octet-stream",
          supportsRange = false,
          eTag = "",
          lastModified = "",
          isAccessible = false,
          errorMessage = err.message ?: "Network error"
        )
      }
  }

  fun startOrResume(item: DownloadEntity, settings: UdmSettings) {
    if (activeJobs[item.id]?.isActive == true) return
    deletedIds.remove(item.id)
    val cancelFlag = AtomicBoolean(false)
    pauseFlags[item.id] = cancelFlag
    activeCalls[item.id] = CopyOnWriteArrayList()

    val job =
      scope.launch {
        try {
          if (deletedIds.contains(item.id)) return@launch
          downloadDao.upsert(
            item.copy(
              status = TransferStatus.RESOLVING,
              errorMessage = "",
              isPausedByRule = false,
              pausedReason = ""
            )
          )

          if (item.kind == TransferKind.HLS || hlsDashEngine.isHls(item.url, item.mimeType)) {
            runHlsDownload(item, settings, cancelFlag)
            return@launch
          }

          val probe = probeUrl(item.url, item.referer, item.userAgent.ifBlank { VideoExtractorEngine.DEFAULT_UA })
          if (!probe.isAccessible) {
            val expired = probe.errorMessage?.contains("403") == true || probe.errorMessage?.contains("410") == true
            downloadDao.upsert(
              item.copy(
                status = if (expired) TransferStatus.NEEDS_LINK else TransferStatus.ERROR,
                errorMessage = probe.errorMessage ?: "Resource unreachable",
                speedBytesPerSec = 0L,
                etaSeconds = -1L
              )
            )
            return@launch
          }

          if (!hasEnoughStorage(probe.totalBytes)) {
            downloadDao.upsert(
              item.copy(
                status = TransferStatus.ERROR,
                errorMessage = "Insufficient free storage space",
                speedBytesPerSec = 0L
              )
            )
            return@launch
          }

          val subFolder =
            if (settings.sortByTypeSubfolders) {
              File(baseDownloadDir(), FormatUtils.categorySubfolder(probe.fileName, probe.mimeType))
            } else {
              baseDownloadDir()
            }
          subFolder.mkdirs()

          val finalName = item.title.ifBlank { probe.fileName }.let { FormatUtils.sanitizeFileName(it) }
          val targetFile =
            if (item.filePath.isNotBlank()) File(item.filePath) else uniqueFile(subFolder, finalName)
          val partFile = File(targetFile.parentFile, "${targetFile.name}.udmpart")

          val resolvedItem =
            item.copy(
              title = targetFile.name,
              url = probe.finalUrl,
              mimeType = probe.mimeType,
              totalBytes = probe.totalBytes,
              supportsRange = probe.supportsRange,
              eTag = probe.eTag,
              lastModified = probe.lastModified,
              filePath = targetFile.absolutePath,
              status = TransferStatus.DOWNLOADING
            )
          downloadDao.upsert(resolvedItem)

          val effectiveParts =
            if (probe.supportsRange && probe.totalBytes > 512L * 1024L) {
              settings.partsCount.coerceIn(1, 8)
            } else {
              1
            }

          val success =
            if (effectiveParts > 1) {
              downloadMultipart(resolvedItem, partFile, effectiveParts, settings, cancelFlag)
            } else {
              downloadSingleStream(resolvedItem, partFile, settings, cancelFlag)
            }

          if (cancelFlag.get() || deletedIds.contains(item.id)) {
            if (!deletedIds.contains(item.id)) {
              val current = downloadDao.getById(item.id)
              if (current != null && current.status != TransferStatus.PAUSED) {
                downloadDao.updateStatus(item.id, TransferStatus.PAUSED)
              }
            }
            return@launch
          }

          if (success && !deletedIds.contains(item.id)) {
            downloadDao.updateStatus(item.id, TransferStatus.VERIFYING)
            if (targetFile.exists()) targetFile.delete()
            partFile.renameTo(targetFile)
            val safUri = copyToSafIfConfigured(targetFile, probe.mimeType, settings.storageTreeUri)
            val finalSize = targetFile.length()
            if (!deletedIds.contains(item.id)) {
              downloadDao.upsert(
                resolvedItem.copy(
                  downloadedBytes = finalSize,
                  totalBytes = if (probe.totalBytes > 0) probe.totalBytes else finalSize,
                  speedBytesPerSec = 0L,
                  etaSeconds = 0L,
                  status = TransferStatus.FINISHED,
                  safUri = safUri,
                  completedAt = System.currentTimeMillis()
                )
              )
              _completions.tryEmit(DownloadCompletionEvent(item.id, targetFile.name, targetFile.absolutePath))
            }
          }
        } catch (_: CancellationException) {
          // Handled via pause/cancel status
        } catch (e: Exception) {
          if (!cancelFlag.get() && !deletedIds.contains(item.id)) {
            downloadDao.upsert(
              item.copy(
                status = TransferStatus.ERROR,
                errorMessage = e.message ?: "Download failed",
                speedBytesPerSec = 0L,
                etaSeconds = -1L
              )
            )
          }
        } finally {
          activeJobs.remove(item.id)
          activeCalls.remove(item.id)
        }
      }
    activeJobs[item.id] = job
  }

  private suspend fun runHlsDownload(
    item: DownloadEntity,
    settings: UdmSettings,
    cancelFlag: AtomicBoolean
  ) {
    val dir = baseDownloadDir()
    val safeName =
      FormatUtils.sanitizeFileName(item.title.ifBlank { "stream_${System.currentTimeMillis()}" })
        .let { if (it.endsWith(".mp4", true) || it.endsWith(".ts", true)) it else "$it.ts" }
    val outFile = uniqueFile(dir, safeName)
    val headers = buildMap {
      put("User-Agent", item.userAgent.ifBlank { VideoExtractorEngine.DEFAULT_UA })
      if (item.referer.isNotBlank()) put("Referer", item.referer)
    }

    val ok =
      hlsDashEngine.downloadHlsToFile(
        playlistUrl = item.url,
        outputFile = outFile,
        headers = headers,
        isCancelled = { cancelFlag.get() },
        onProgress = { bytes, segDone, segTotal, speed ->
          scope.launch {
            val estTotal =
              if (segDone > 0) (bytes * segTotal) / segDone else -1L
            val eta = if (speed > 0 && estTotal > bytes) (estTotal - bytes) / speed else -1L
            downloadDao.updateProgress(
              id = item.id,
              downloaded = bytes,
              total = estTotal,
              speed = speed,
              eta = eta,
              status = TransferStatus.DOWNLOADING
            )
          }
        }
      )

    if (cancelFlag.get()) {
      downloadDao.updateStatus(item.id, TransferStatus.PAUSED)
      return
    }
    if (ok) {
      val finalLen = outFile.length()
      val safUri = copyToSafIfConfigured(outFile, "video/mp2t", settings.storageTreeUri)
      downloadDao.upsert(
        item.copy(
          title = outFile.name,
          filePath = outFile.absolutePath,
          safUri = safUri,
          downloadedBytes = finalLen,
          totalBytes = finalLen,
          speedBytesPerSec = 0L,
          etaSeconds = 0L,
          status = TransferStatus.FINISHED,
          completedAt = System.currentTimeMillis()
        )
      )
      _completions.tryEmit(DownloadCompletionEvent(item.id, outFile.name, outFile.absolutePath))
    } else {
      downloadDao.upsert(
        item.copy(
          status = TransferStatus.ERROR,
          errorMessage = "Stream segment error",
          speedBytesPerSec = 0L
        )
      )
    }
  }

  private suspend fun downloadSingleStream(
    item: DownloadEntity,
    partFile: File,
    settings: UdmSettings,
    cancelFlag: AtomicBoolean
  ): Boolean {
    val existing = if (partFile.exists() && item.supportsRange) partFile.length() else 0L
    val reqBuilder =
      Request.Builder()
        .url(item.url)
        .header("User-Agent", item.userAgent.ifBlank { VideoExtractorEngine.DEFAULT_UA })
    if (item.referer.isNotBlank()) reqBuilder.header("Referer", item.referer)
    if (existing > 0L) reqBuilder.header("Range", "bytes=$existing-")

    val call = client.newCall(reqBuilder.build())
    activeCalls[item.id]?.add(call)
    call.execute().use { resp ->
      if (!resp.isSuccessful && resp.code != 206) {
        if (resp.code == 403 || resp.code == 410) {
          downloadDao.updateStatus(item.id, TransferStatus.NEEDS_LINK)
        } else {
          downloadDao.upsert(item.copy(status = TransferStatus.ERROR, errorMessage = "HTTP ${resp.code}"))
        }
        return false
      }

      val append = existing > 0L && resp.code == 206
      val startOffset = if (append) existing else 0L
      val body = resp.body ?: return false
      val downloadedCounter = AtomicLong(startOffset)
      var lastEmitTime = System.currentTimeMillis()
      var lastBytes = startOffset

      RandomAccessFile(partFile, "rw").use { raf ->
        if (!append) raf.setLength(0L)
        raf.seek(startOffset)
        val buffer = ByteArray(32 * 1024)
        body.byteStream().use { input ->
          while (!cancelFlag.get()) {
            val read = input.read(buffer)
            if (read == -1) break
            raf.write(buffer, 0, read)
            val totalNow = downloadedCounter.addAndGet(read.toLong())
            throttleIfNeeded(settings.speedLimitKbps, read)

            val now = System.currentTimeMillis()
            if (now - lastEmitTime >= 300L) {
              val elapsedSec = ((now - lastEmitTime) / 1000.0).coerceAtLeast(0.1)
              val speed = ((totalNow - lastBytes) / elapsedSec).toLong().coerceAtLeast(0L)
              val eta =
                if (speed > 0 && item.totalBytes > totalNow) (item.totalBytes - totalNow) / speed
                else -1L
              downloadDao.updateProgress(
                id = item.id,
                downloaded = totalNow,
                total = item.totalBytes,
                speed = speed,
                eta = eta,
                status = TransferStatus.DOWNLOADING
              )
              lastEmitTime = now
              lastBytes = totalNow
            }
          }
        }
      }
      return !cancelFlag.get()
    }
  }

  private suspend fun downloadMultipart(
    item: DownloadEntity,
    partFile: File,
    parts: Int,
    settings: UdmSettings,
    cancelFlag: AtomicBoolean
  ): Boolean = coroutineScope {
    val total = item.totalBytes
    RandomAccessFile(partFile, "rw").use { raf ->
      if (raf.length() != total) raf.setLength(total)
    }

    val chunkRanges = loadOrInitChunks(item.metadataJson, total, parts)
    val totalDownloaded = AtomicLong(chunkRanges.sumOf { it.currentOffset - it.start })

    val monitorJob =
      launch {
        var lastBytes = totalDownloaded.get()
        var lastTime = System.currentTimeMillis()
        while (isActive && !cancelFlag.get()) {
          delay(300L)
          val now = System.currentTimeMillis()
          val current = totalDownloaded.get()
          val elapsed = ((now - lastTime) / 1000.0).coerceAtLeast(0.1)
          val speed = ((current - lastBytes) / elapsed).toLong().coerceAtLeast(0L)
          val eta = if (speed > 0 && total > current) (total - current) / speed else -1L
          val updatedMeta = serializeChunks(chunkRanges)
          val latest = downloadDao.getById(item.id)
          if (latest != null && latest.status == TransferStatus.DOWNLOADING) {
            downloadDao.upsert(
              latest.copy(
                downloadedBytes = current,
                speedBytesPerSec = speed,
                etaSeconds = eta,
                metadataJson = updatedMeta
              )
            )
          }
          lastBytes = current
          lastTime = now
        }
      }

    val results =
      chunkRanges.map { chunk ->
        async(Dispatchers.IO) {
          if (chunk.currentOffset > chunk.end) return@async true
          val req =
            Request.Builder()
              .url(item.url)
              .header("User-Agent", item.userAgent.ifBlank { VideoExtractorEngine.DEFAULT_UA })
              .header("Range", "bytes=${chunk.currentOffset}-${chunk.end}")
              .apply { if (item.referer.isNotBlank()) header("Referer", item.referer) }
              .build()

          val call = client.newCall(req)
          activeCalls[item.id]?.add(call)
          call.execute().use { resp ->
            if (!resp.isSuccessful && resp.code != 206) return@async false
            val stream = resp.body?.byteStream() ?: return@async false
            RandomAccessFile(partFile, "rw").use { raf ->
              raf.seek(chunk.currentOffset)
              val buf = ByteArray(32 * 1024)
              while (!cancelFlag.get()) {
                val read = stream.read(buf)
                if (read == -1) break
                val remaining = (chunk.end - chunk.currentOffset + 1).toInt().coerceAtMost(read)
                if (remaining <= 0) break
                raf.write(buf, 0, remaining)
                chunk.currentOffset += remaining
                totalDownloaded.addAndGet(remaining.toLong())
                throttleIfNeeded(settings.speedLimitKbps / parts.coerceAtLeast(1), remaining)
              }
            }
            !cancelFlag.get()
          }
        }
      }.awaitAll()

    monitorJob.cancel()
    val latest = downloadDao.getById(item.id)
    if (latest != null) {
      downloadDao.upsert(
        latest.copy(
          downloadedBytes = totalDownloaded.get(),
          metadataJson = serializeChunks(chunkRanges)
        )
      )
    }
    results.all { it }
  }

  fun pause(id: String, byRule: Boolean = false, reason: String = "") {
    pauseFlags[id]?.set(true)
    activeCalls.remove(id)?.forEach { runCatching { it.cancel() } }
    activeJobs[id]?.cancel()
    scope.launch {
      if (!deletedIds.contains(id)) {
        downloadDao.updateStatus(id, TransferStatus.PAUSED, byRule, reason)
      }
    }
  }

  fun cancelAndRemove(item: DownloadEntity, deleteFile: Boolean) {
    deletedIds.add(item.id)
    pauseFlags[item.id]?.set(true)
    activeCalls.remove(item.id)?.forEach { runCatching { it.cancel() } }
    activeJobs.remove(item.id)?.cancel()
    scope.launch {
      if (deleteFile) deleteFilesFor(item)
      downloadDao.deleteById(item.id)
    }
  }

  fun pauseAll(byRule: Boolean = false, reason: String = "") {
    pauseFlags.values.forEach { it.set(true) }
    activeCalls.values.forEach { list -> list.forEach { runCatching { it.cancel() } } }
    activeCalls.clear()
    activeJobs.values.forEach { it.cancel() }
    scope.launch {
      downloadDao.getAllOnce()
        .filter { it.status.isActive }
        .forEach { downloadDao.updateStatus(it.id, TransferStatus.PAUSED, byRule, reason) }
    }
  }

  fun resumeAll(settings: UdmSettings, onlyRulePaused: Boolean = false) {
    scope.launch {
      downloadDao.getAllOnce()
        .filter { it.status == TransferStatus.PAUSED && (!onlyRulePaused || it.isPausedByRule) }
        .take(settings.maxConcurrentDownloads.coerceIn(1, 6))
        .forEach { startOrResume(it, settings) }
    }
  }

  fun restart(item: DownloadEntity, settings: UdmSettings) {
    pauseFlags[item.id]?.set(true)
    activeJobs[item.id]?.cancel()
    scope.launch {
      if (item.filePath.isNotBlank()) {
        File(item.filePath).delete()
        File("${item.filePath}.udmpart").delete()
      }
      val fresh =
        item.copy(
          downloadedBytes = 0L,
          speedBytesPerSec = 0L,
          etaSeconds = -1L,
          metadataJson = "",
          status = TransferStatus.QUEUED,
          errorMessage = ""
        )
      downloadDao.upsert(fresh)
      startOrResume(fresh, settings)
    }
  }

  fun deleteFilesFor(item: DownloadEntity) {
    if (item.filePath.isNotBlank()) {
      File(item.filePath).delete()
      File("${item.filePath}.udmpart").delete()
    }
  }

  private suspend fun throttleIfNeeded(limitKbps: Int, bytesRead: Int) {
    if (limitKbps <= 0) return
    val limitBps = limitKbps * 1024.0
    val delayMs = ((bytesRead / limitBps) * 1000.0).toLong()
    if (delayMs > 0L) delay(delayMs.coerceAtMost(250L))
  }

  private fun copyToSafIfConfigured(localFile: File, mime: String, treeUriStr: String): String {
    if (treeUriStr.isBlank() || !localFile.exists()) return ""
    return runCatching {
        val tree = DocumentFile.fromTreeUri(context, Uri.parse(treeUriStr)) ?: return ""
        val created = tree.createFile(mime, localFile.name) ?: return ""
        context.contentResolver.openOutputStream(created.uri)?.use { out ->
          FileInputStream(localFile).use { input -> input.copyTo(out) }
        }
        created.uri.toString()
      }
      .getOrDefault("")
  }

  private fun uniqueFile(dir: File, name: String): File {
    var candidate = File(dir, name)
    if (!candidate.exists()) return candidate
    val stem = name.substringBeforeLast('.', name)
    val ext = if (name.contains('.')) ".${name.substringAfterLast('.')}" else ""
    var idx = 1
    while (candidate.exists() && idx < 500) {
      candidate = File(dir, "$stem ($idx)$ext")
      idx++
    }
    return candidate
  }

  private data class ChunkRange(val start: Long, val end: Long, var currentOffset: Long)

  private fun loadOrInitChunks(metaJson: String, total: Long, parts: Int): List<ChunkRange> {
    if (metaJson.isNotBlank()) {
      runCatching {
        val obj = JSONObject(metaJson)
        val arr = obj.optJSONArray("chunks")
        if (arr != null && arr.length() > 0) {
          return (0 until arr.length()).map { i ->
            val c = arr.getJSONObject(i)
            ChunkRange(c.getLong("s"), c.getLong("e"), c.getLong("c"))
          }
        }
      }
    }
    val chunkSize = total / parts
    return (0 until parts).map { idx ->
      val start = idx * chunkSize
      val end = if (idx == parts - 1) total - 1 else ((idx + 1) * chunkSize) - 1
      ChunkRange(start, end, start)
    }
  }

  private fun serializeChunks(chunks: List<ChunkRange>): String {
    val arr = JSONArray()
    chunks.forEach { c ->
      arr.put(
        JSONObject().apply {
          put("s", c.start)
          put("e", c.end)
          put("c", c.currentOffset)
        }
      )
    }
    return JSONObject().put("chunks", arr).toString()
  }
}
