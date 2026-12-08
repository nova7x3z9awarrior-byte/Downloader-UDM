package com.example.engine

import android.app.DownloadManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import androidx.documentfile.provider.DocumentFile
import com.example.data.DownloadDao
import com.example.data.DownloadEntity
import com.example.data.StatsDailyEntity
import com.example.data.StatsDao
import com.example.data.TransferKind
import com.example.data.TransferStatus
import com.example.data.UdmSettings
import java.io.File
import java.io.FileInputStream
import java.io.RandomAccessFile
import java.net.InetSocketAddress
import java.net.Proxy
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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

data class StorageStats(val freeBytes: Long, val totalBytes: Long) {
  val freePercent: Double
    get() = if (totalBytes > 0L) (freeBytes.toDouble() / totalBytes.toDouble()) * 100.0 else 0.0
}

data class ItemDownloadOptions(
  val wifiOnly: Boolean? = null,
  val retryEnabled: Boolean? = null,
  val proxyAddress: String = "",
  val customTreeUri: String = ""
)

data class TransferLiveProgress(
  val downloadedBytes: Long,
  val totalBytes: Long,
  val speedBytesPerSec: Long,
  val etaSeconds: Long,
  val status: TransferStatus
)

/**
 * High-performance HTTP/HTTPS, Multi-Part (up to 32 chunks), HLS & DASH download engine
 * with central queue scheduling, VPN/Wi-Fi/Battery/Overnight window guards, strict HTTP 206 &
 * Content-Range validation, ETag/Last-Modified resume safety, SAF verification, and
 * separated high-frequency telemetry (StateFlow) vs low-frequency Room persistence.
 */
class HttpDownloadEngine(
  private val context: Context,
  private val client: OkHttpClient,
  private val downloadDao: DownloadDao,
  private val hlsDashEngine: HlsDashEngine,
  private val statsDao: StatsDao? = null
) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val activeJobs = ConcurrentHashMap<String, Job>()
  private val activeCalls = ConcurrentHashMap<String, CopyOnWriteArrayList<Call>>()
  private val pauseFlags = ConcurrentHashMap<String, AtomicBoolean>()
  private val deletedIds = ConcurrentHashMap.newKeySet<String>()
  private val schedulerMutex = Mutex()
  private val statsMutex = Mutex()
  @Volatile private var latestSettings: UdmSettings = UdmSettings()

  private val _liveProgress = MutableStateFlow<Map<String, TransferLiveProgress>>(emptyMap())
  val liveProgress: StateFlow<Map<String, TransferLiveProgress>> = _liveProgress.asStateFlow()

  private val _completions = MutableSharedFlow<DownloadCompletionEvent>(extraBufferCapacity = 16)
  val completions: SharedFlow<DownloadCompletionEvent> = _completions

  private val _closeWhenDoneEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
  val closeWhenDoneEvents: SharedFlow<Unit> = _closeWhenDoneEvents

  fun baseDownloadDir(): File {
    val ext = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
    val dir = File(ext ?: context.filesDir, "UDM")
    if (!dir.exists()) dir.mkdirs()
    return dir
  }

  fun storageStats(path: File = baseDownloadDir()): StorageStats =
    runCatching {
        val dir = path.apply { if (!exists()) mkdirs() }
        val stat = StatFs(dir.absolutePath)
        StorageStats(freeBytes = stat.availableBytes, totalBytes = stat.totalBytes)
      }
      .getOrDefault(StorageStats(0L, 0L))

  fun hasEnoughStorage(requiredBytes: Long): Boolean {
    if (requiredBytes <= 0L) return true
    return runCatching {
        val stat = StatFs(baseDownloadDir().absolutePath)
        stat.availableBytes > requiredBytes + (16L * 1024L * 1024L)
      }
      .getOrDefault(true)
  }

  private fun isWifiAvailable(): Boolean {
    val cm = context.getSystemService(ConnectivityManager::class.java) ?: return true
    val net = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(net) ?: return false
    return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) ||
      caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
  }

  fun evaluateBlockingRuleForItem(item: DownloadEntity, settings: UdmSettings): String? {
    evaluateBlockingRule(settings)?.let { return it }
    val itemOpts = parseItemOptions(item.metadataJson)
    if (itemOpts.wifiOnly == true && !isWifiAvailable()) {
      return "Waiting for Wi-Fi connection"
    }
    return null
  }

  fun evaluateBlockingRule(settings: UdmSettings): String? {
    if (settings.globalPausedAll) return "Paused all transfers"
    if (settings.schedulingEnabled) {
      val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
      if (!isHourInScheduleWindow(hour, settings.scheduleStartHour, settings.scheduleEndHour)) {
        return "Waiting for scheduled window (${settings.scheduleStartHour}:00–${settings.scheduleEndHour}:00)"
      }
    }
    val cm = context.getSystemService(ConnectivityManager::class.java)
    val net = cm?.activeNetwork
    val caps = cm?.getNetworkCapabilities(net)
    if (settings.requireVpn && caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) != true) {
      return "Waiting for VPN connection"
    }
    if (settings.wifiOnly && caps != null && !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) && !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
      return "Waiting for Wi-Fi connection"
    }
    val bm = context.getSystemService(BatteryManager::class.java)
    val batteryPct = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: 100
    val isCharging = bm?.isCharging ?: false
    if (settings.chargingOnly && !isCharging) {
      return "Waiting for charger"
    }
    if (!isCharging && settings.pauseBelowBatteryPercent > 0 && batteryPct in 1 until settings.pauseBelowBatteryPercent) {
      return "Paused: battery below ${settings.pauseBelowBatteryPercent}%"
    }
    return null
  }

  fun scheduleQueue(settings: UdmSettings) {
    latestSettings = settings
    scope.launch {
      schedulerMutex.withLock {
        val all = downloadDao.getAllOnce()
        val blockingRule = evaluateBlockingRule(settings)
        if (blockingRule != null) {
          all.filter { it.status == TransferStatus.DOWNLOADING || it.status == TransferStatus.RESOLVING || it.status == TransferStatus.QUEUED }
            .forEach { d ->
              pauseFlags[d.id]?.set(true)
              activeCalls.remove(d.id)?.forEach { runCatching { it.cancel() } }
              activeJobs.remove(d.id)?.cancel()
              downloadDao.updateStatus(d.id, TransferStatus.PAUSED, byRule = true, reason = blockingRule)
            }
          return@withLock
        }

        val maxConc = settings.maxConcurrentDownloads.coerceIn(1, 6)
        val runningCount = activeJobs.count { it.value.isActive }
        var slotsAvailable = (maxConc - runningCount).coerceAtLeast(0)
        if (slotsAvailable <= 0) return@withLock

        val candidates =
          all.filter {
            (it.status == TransferStatus.QUEUED || (it.status == TransferStatus.PAUSED && it.isPausedByRule)) &&
              activeJobs[it.id]?.isActive != true &&
              !deletedIds.contains(it.id)
          }.sortedWith(compareByDescending<DownloadEntity> { it.priority }.thenBy { it.createdAt })

        candidates.forEach { entity ->
          if (slotsAvailable <= 0) return@forEach
          val itemRule = evaluateBlockingRuleForItem(entity, settings)
          if (itemRule != null) {
            if (entity.status != TransferStatus.PAUSED || !entity.isPausedByRule || entity.pausedReason != itemRule) {
              downloadDao.updateStatus(entity.id, TransferStatus.PAUSED, byRule = true, reason = itemRule)
            }
          } else {
            launchWorker(entity, settings)
            slotsAvailable--
          }
        }
      }
    }
  }

  fun enqueueAndStart(item: DownloadEntity, settings: UdmSettings) {
    latestSettings = settings
    deletedIds.remove(item.id)
    scope.launch {
      val itemRule = evaluateBlockingRuleForItem(item, settings)
      if (itemRule != null) {
        downloadDao.upsert(item.copy(status = TransferStatus.PAUSED, isPausedByRule = true, pausedReason = itemRule))
      } else {
        downloadDao.upsert(item.copy(status = TransferStatus.QUEUED, isPausedByRule = false, pausedReason = ""))
        scheduleQueue(settings)
      }
    }
  }

  fun startOrResume(item: DownloadEntity, settings: UdmSettings) {
    latestSettings = settings
    deletedIds.remove(item.id)
    val ruleReason = evaluateBlockingRuleForItem(item, settings)
    if (ruleReason != null) {
      scope.launch {
        downloadDao.updateStatus(item.id, TransferStatus.PAUSED, byRule = true, reason = ruleReason)
      }
      return
    }
    val maxConc = settings.maxConcurrentDownloads.coerceIn(1, 6)
    val runningCount = activeJobs.count { it.value.isActive }
    if (runningCount >= maxConc) {
      scope.launch {
        downloadDao.upsert(item.copy(status = TransferStatus.QUEUED, errorMessage = "", isPausedByRule = false, pausedReason = ""))
      }
      return
    }
    launchWorker(item, settings)
  }

  private fun launchWorker(item: DownloadEntity, settings: UdmSettings) {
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

          when {
            item.kind == TransferKind.HLS || hlsDashEngine.isHls(item.url, item.mimeType) -> {
              runHlsDownload(item, settings, cancelFlag)
            }
            item.kind == TransferKind.DASH || hlsDashEngine.isDash(item.url, item.mimeType) -> {
              runDashDownload(item, settings, cancelFlag)
            }
            else -> {
              runHttpDownload(item, settings, cancelFlag)
            }
          }
        } catch (_: CancellationException) {
          // Handled via pause/cancel
        } catch (e: Exception) {
          if (!cancelFlag.get() && !deletedIds.contains(item.id)) {
            handleTransientFailure(item, e.message ?: "Download failed", latestSettings, retryable = true)
          }
        } finally {
          activeJobs.remove(item.id)
          activeCalls.remove(item.id)
          removeLiveProgress(item.id)
          scheduleQueue(latestSettings)
          checkCloseWhenDone(latestSettings)
        }
      }
    activeJobs[item.id] = job
  }

  private suspend fun runHttpDownload(
    item: DownloadEntity,
    settings: UdmSettings,
    cancelFlag: AtomicBoolean
  ) {
    val itemOpts = parseItemOptions(item.metadataJson)
    val probe = probeUrl(item.url, item.referer, item.userAgent.ifBlank { VideoExtractorEngine.DEFAULT_UA }, itemOpts.proxyAddress)
    if (!probe.isAccessible) {
      val expired = probe.errorMessage?.contains("403") == true || probe.errorMessage?.contains("410") == true
      if (expired) {
        downloadDao.upsert(
          item.copy(
            status = TransferStatus.NEEDS_LINK,
            errorMessage = probe.errorMessage ?: "Download link expired (HTTP 403/410)",
            speedBytesPerSec = 0L,
            etaSeconds = -1L
          )
        )
        recordDailyFailure()
      } else {
        handleTransientFailure(item, probe.errorMessage ?: "Resource unreachable", settings, retryable = true)
      }
      return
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
      if (item.filePath.isNotBlank()) {
        File(item.filePath).apply { parentFile?.mkdirs() }
      } else {
        uniqueFile(subFolder, finalName)
      }
    if (!hasEnoughStorage(probe.totalBytes)) {
      downloadDao.upsert(
        item.copy(
          status = TransferStatus.ERROR,
          errorMessage = "Insufficient free storage space",
          speedBytesPerSec = 0L
        )
      )
      recordDailyFailure()
      return
    }
    val partFile = File(targetFile.parentFile, "${targetFile.name}.udmpart")

    // Verify ETag / Last-Modified before resuming existing partial data
    val validatorChanged =
      hasRemoteValidatorChanged(
        previousETag = item.eTag,
        newETag = probe.eTag,
        previousLastModified = item.lastModified,
        newLastModified = probe.lastModified
      )
    val effectiveMeta =
      if (validatorChanged) {
        if (partFile.exists()) partFile.delete()
        clearChunksInMeta(item.metadataJson)
      } else {
        item.metadataJson
      }

    val resolvedItem =
      item.copy(
        title = targetFile.name,
        url = probe.finalUrl,
        mimeType = probe.mimeType,
        totalBytes = probe.totalBytes,
        downloadedBytes = if (validatorChanged) 0L else item.downloadedBytes,
        supportsRange = probe.supportsRange,
        eTag = probe.eTag,
        lastModified = probe.lastModified,
        filePath = targetFile.absolutePath,
        metadataJson = effectiveMeta,
        status = TransferStatus.DOWNLOADING
      )
    downloadDao.upsert(resolvedItem)

    val requestedParts = (if (item.partsCount > 0) item.partsCount else settings.partsCount).coerceIn(1, 32)
    val effectiveParts =
      if (probe.supportsRange && probe.totalBytes > 512L * 1024L) {
        requestedParts
      } else {
        1
      }

    val success =
      if (effectiveParts > 1) {
        val multiOk = downloadMultipart(resolvedItem, partFile, effectiveParts, settings, cancelFlag)
        if (!multiOk && !cancelFlag.get() && !deletedIds.contains(item.id)) {
          // Graceful fallback to single stream when server ignores multipart Range requests
          if (partFile.exists()) partFile.delete()
          downloadSingleStream(resolvedItem.copy(supportsRange = false), partFile, settings, cancelFlag)
        } else multiOk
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
      return
    }

    if (success && !deletedIds.contains(item.id)) {
      finalizeCompletedFile(resolvedItem, partFile, targetFile, probe.mimeType, probe.totalBytes, settings)
    }
  }

  private suspend fun finalizeCompletedFile(
    item: DownloadEntity,
    partFile: File,
    targetFile: File,
    mimeType: String,
    expectedTotalBytes: Long,
    settings: UdmSettings
  ) {
    downloadDao.updateStatus(item.id, TransferStatus.VERIFYING)
    if (partFile.absolutePath != targetFile.absolutePath) {
      if (targetFile.exists()) targetFile.delete()
      val renamed = partFile.renameTo(targetFile)
      if (!renamed) {
        val copied =
          runCatching {
            partFile.copyTo(targetFile, overwrite = true)
            partFile.delete()
            targetFile.exists()
          }.getOrDefault(false)
        if (!copied) {
          downloadDao.upsert(
            item.copy(
              status = TransferStatus.ERROR,
              errorMessage = "Could not finalize file on storage",
              speedBytesPerSec = 0L
            )
          )
          recordDailyFailure()
          return
        }
      }
    }

    if (!targetFile.exists() || (expectedTotalBytes > 0L && targetFile.length() == 0L)) {
      downloadDao.upsert(
        item.copy(
          status = TransferStatus.ERROR,
          errorMessage = "Downloaded file is missing or empty",
          speedBytesPerSec = 0L
        )
      )
      recordDailyFailure()
      return
    }

    val itemOpts = parseItemOptions(item.metadataJson)
    val effectiveTreeUri = itemOpts.customTreeUri.ifBlank { settings.storageTreeUri }
    val safUri =
      if (effectiveTreeUri.isNotBlank()) {
        downloadDao.updateStatus(item.id, TransferStatus.MOVING)
        val outUri = copyToSafIfConfigured(targetFile, mimeType, effectiveTreeUri)
        if (outUri.isBlank()) {
          downloadDao.upsert(
            item.copy(
              status = TransferStatus.ERROR,
              errorMessage = "Failed exporting to selected SAF folder",
              speedBytesPerSec = 0L
            )
          )
          recordDailyFailure()
          return
        }
        outUri
      } else ""

    val finalSize = targetFile.length()
    if (!deletedIds.contains(item.id)) {
      downloadDao.upsert(
        item.copy(
          downloadedBytes = finalSize,
          totalBytes = if (expectedTotalBytes > 0L) expectedTotalBytes else finalSize,
          speedBytesPerSec = 0L,
          etaSeconds = 0L,
          status = TransferStatus.FINISHED,
          safUri = safUri,
          retryCount = 0,
          completedAt = System.currentTimeMillis()
        )
      )
      recordDailyFinished()
      _completions.tryEmit(DownloadCompletionEvent(item.id, targetFile.name, targetFile.absolutePath))
    }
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
    val partFile = File(outFile.parentFile, "${outFile.name}.udmpart")
    val headers = buildMap {
      put("User-Agent", item.userAgent.ifBlank { VideoExtractorEngine.DEFAULT_UA })
      if (item.referer.isNotBlank()) put("Referer", item.referer)
    }

    var lastPersistMs = 0L
    var lastLiveMs = 0L
    var prevBytes = 0L

    val ok =
      hlsDashEngine.downloadHlsToFile(
        playlistUrl = item.url,
        outputFile = partFile,
        headers = headers,
        concurrency = settings.videoStreamChunks,
        preferredQuality = settings.videoDefaultQuality,
        isCancelled = { cancelFlag.get() },
        onProgress = { bytes, segDone, segTotal, speed ->
          val now = System.currentTimeMillis()
          val estTotal = if (segDone > 0) (bytes * segTotal) / segDone else -1L
          val eta = if (speed > 0 && estTotal > bytes) (estTotal - bytes) / speed else -1L
          if (now - lastLiveMs >= 450L) {
            emitLiveProgress(item.id, TransferLiveProgress(bytes, estTotal, speed, eta, TransferStatus.DOWNLOADING))
            lastLiveMs = now
          }
          if (now - lastPersistMs >= 1500L) {
            val delta = (bytes - prevBytes).coerceAtLeast(0L)
            prevBytes = bytes
            lastPersistMs = now
            scope.launch {
              downloadDao.updateProgress(item.id, bytes, estTotal, speed, eta, TransferStatus.DOWNLOADING)
              recordDailyTraffic(delta, 1L)
            }
          }
        }
      )

    if (cancelFlag.get()) {
      downloadDao.updateStatus(item.id, TransferStatus.PAUSED)
      return
    }
    if (ok) {
      val finalDelta = (partFile.length() - prevBytes).coerceAtLeast(0L)
      if (finalDelta > 0L) recordDailyTraffic(finalDelta, 1L)
      finalizeCompletedFile(
        item.copy(title = outFile.name, filePath = outFile.absolutePath),
        partFile,
        outFile,
        "video/mp2t",
        -1L,
        settings
      )
    } else {
      handleTransientFailure(item, "HLS stream segment error", settings, retryable = true)
    }
  }

  private suspend fun runDashDownload(
    item: DownloadEntity,
    settings: UdmSettings,
    cancelFlag: AtomicBoolean
  ) {
    val dir = baseDownloadDir()
    val safeName =
      FormatUtils.sanitizeFileName(item.title.ifBlank { "dash_${System.currentTimeMillis()}" })
        .let { if (it.endsWith(".mp4", true)) it else "${it.substringBeforeLast('.', it)}.mp4" }
    val outFile = uniqueFile(dir, safeName)
    val partFile = File(outFile.parentFile, "${outFile.name}.udmpart")
    val headers = buildMap {
      put("User-Agent", item.userAgent.ifBlank { VideoExtractorEngine.DEFAULT_UA })
      if (item.referer.isNotBlank()) put("Referer", item.referer)
    }

    var lastPersistMs = 0L
    var lastLiveMs = 0L
    var prevBytes = 0L

    val result =
      hlsDashEngine.downloadDashToFile(
        mpdUrl = item.url,
        outputFile = partFile,
        headers = headers,
        concurrency = settings.videoStreamChunks,
        preferredQuality = settings.videoDefaultQuality,
        isCancelled = { cancelFlag.get() },
        onProgress = { bytes, segDone, segTotal, speed ->
          val now = System.currentTimeMillis()
          val estTotal = if (segDone > 0) (bytes * segTotal) / segDone else -1L
          val eta = if (speed > 0 && estTotal > bytes) (estTotal - bytes) / speed else -1L
          if (now - lastLiveMs >= 450L) {
            emitLiveProgress(item.id, TransferLiveProgress(bytes, estTotal, speed, eta, TransferStatus.DOWNLOADING))
            lastLiveMs = now
          }
          if (now - lastPersistMs >= 1500L) {
            val delta = (bytes - prevBytes).coerceAtLeast(0L)
            prevBytes = bytes
            lastPersistMs = now
            scope.launch {
              downloadDao.updateProgress(item.id, bytes, estTotal, speed, eta, TransferStatus.DOWNLOADING)
              recordDailyTraffic(delta, 1L)
            }
          }
        }
      )

    if (cancelFlag.get()) {
      downloadDao.updateStatus(item.id, TransferStatus.PAUSED)
      return
    }
    if (result.success) {
      val finalDelta = (partFile.length() - prevBytes).coerceAtLeast(0L)
      if (finalDelta > 0L) recordDailyTraffic(finalDelta, 1L)
      finalizeCompletedFile(
        item.copy(title = outFile.name, filePath = outFile.absolutePath, mimeType = result.resolvedMimeType),
        partFile,
        outFile,
        result.resolvedMimeType,
        -1L,
        settings
      )
    } else {
      val msg = result.errorMessage ?: "DASH download failed"
      val nonRetryable = msg.contains("DRM", true) || msg.contains("No playable", true)
      handleTransientFailure(item, msg, settings, retryable = !nonRetryable)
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

    val itemClient = clientForProxy(parseItemOptions(item.metadataJson).proxyAddress)
    val call = itemClient.newCall(reqBuilder.build())
    activeCalls[item.id]?.add(call)
    call.execute().use { resp ->
      if (!resp.isSuccessful && resp.code != 206) {
        if (resp.code == 403 || resp.code == 410) {
          downloadDao.updateStatus(item.id, TransferStatus.NEEDS_LINK)
        } else {
          handleTransientFailure(item, "HTTP ${resp.code}", settings, retryable = resp.code in 500..599 || resp.code == 429)
        }
        return false
      }

      val append = existing > 0L && resp.code == 206
      val startOffset = if (append) existing else 0L
      val body = resp.body ?: return false
      val downloadedCounter = AtomicLong(startOffset)
      var lastLiveTime = System.currentTimeMillis()
      var lastDbTime = System.currentTimeMillis()
      var lastLiveBytes = startOffset
      var lastDbBytes = startOffset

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
            if (now - lastLiveTime >= 450L) {
              val elapsedSec = ((now - lastLiveTime) / 1000.0).coerceAtLeast(0.1)
              val speed = ((totalNow - lastLiveBytes) / elapsedSec).toLong().coerceAtLeast(0L)
              val eta = if (speed > 0 && item.totalBytes > totalNow) (item.totalBytes - totalNow) / speed else -1L
              emitLiveProgress(item.id, TransferLiveProgress(totalNow, item.totalBytes, speed, eta, TransferStatus.DOWNLOADING))
              lastLiveTime = now
              lastLiveBytes = totalNow
            }
            if (now - lastDbTime >= 1500L) {
              val elapsedSec = ((now - lastDbTime) / 1000.0).coerceAtLeast(0.1)
              val dbDelta = (totalNow - lastDbBytes).coerceAtLeast(0L)
              val speed = (dbDelta / elapsedSec).toLong().coerceAtLeast(0L)
              val eta = if (speed > 0 && item.totalBytes > totalNow) (item.totalBytes - totalNow) / speed else -1L
              downloadDao.updateProgress(item.id, totalNow, item.totalBytes, speed, eta, TransferStatus.DOWNLOADING)
              recordDailyTraffic(dbDelta, ((now - lastDbTime) / 1000L).coerceAtLeast(1L))
              lastDbTime = now
              lastDbBytes = totalNow
            }
          }
        }
      }
      val leftover = (downloadedCounter.get() - lastDbBytes).coerceAtLeast(0L)
      if (leftover > 0L) recordDailyTraffic(leftover, 1L)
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
        var lastLiveBytes = totalDownloaded.get()
        var lastLiveTime = System.currentTimeMillis()
        var lastDbBytes = lastLiveBytes
        var lastDbTime = lastLiveTime
        while (isActive && !cancelFlag.get()) {
          delay(450L)
          val now = System.currentTimeMillis()
          val current = totalDownloaded.get()
          val liveElapsed = ((now - lastLiveTime) / 1000.0).coerceAtLeast(0.1)
          val speed = ((current - lastLiveBytes) / liveElapsed).toLong().coerceAtLeast(0L)
          val eta = if (speed > 0 && total > current) (total - current) / speed else -1L
          emitLiveProgress(item.id, TransferLiveProgress(current, total, speed, eta, TransferStatus.DOWNLOADING))
          lastLiveBytes = current
          lastLiveTime = now

          if (now - lastDbTime >= 1500L) {
            val delta = (current - lastDbBytes).coerceAtLeast(0L)
            val latest = downloadDao.getById(item.id)
            val updatedMeta = serializeChunks(chunkRanges, latest?.metadataJson ?: item.metadataJson)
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
            recordDailyTraffic(delta, ((now - lastDbTime) / 1000L).coerceAtLeast(1L))
            lastDbBytes = current
            lastDbTime = now
          }
        }
      }

    val results =
      chunkRanges.map { chunk ->
        async(Dispatchers.IO) {
          if (chunk.currentOffset > chunk.end) return@async true
          val expectedStart = chunk.currentOffset
          val req =
            Request.Builder()
              .url(item.url)
              .header("User-Agent", item.userAgent.ifBlank { VideoExtractorEngine.DEFAULT_UA })
              .header("Range", "bytes=$expectedStart-${chunk.end}")
              .apply { if (item.referer.isNotBlank()) header("Referer", item.referer) }
              .build()

          val itemClient = clientForProxy(parseItemOptions(item.metadataJson).proxyAddress)
          val call = itemClient.newCall(req)
          activeCalls[item.id]?.add(call)
          call.execute().use { resp ->
            // Strict HTTP 206 + Content-Range validation to guarantee chunk integrity
            if (resp.code != 206) return@async false
            val crHeader = resp.header("Content-Range")
            if (!isValidContentRange(crHeader, expectedStart)) return@async false
            val stream = resp.body?.byteStream() ?: return@async false
            RandomAccessFile(partFile, "rw").use { raf ->
              raf.seek(chunk.currentOffset)
              val buf = ByteArray(32 * 1024)
              while (!cancelFlag.get()) {
                val read = stream.read(buf)
                if (read == -1) break
                val remainingLong = chunk.end - chunk.currentOffset + 1L
                val remaining = remainingLong.coerceAtMost(read.toLong()).toInt()
                if (remaining <= 0) break
                raf.write(buf, 0, remaining)
                chunk.currentOffset += remaining.toLong()
                totalDownloaded.addAndGet(remaining.toLong())
                throttleIfNeeded(settings.speedLimitKbps / parts.coerceAtLeast(1), remaining)
              }
            }
            !cancelFlag.get() && chunk.currentOffset > chunk.end
          }
        }
      }.awaitAll()

    monitorJob.cancel()
    val latest = downloadDao.getById(item.id)
    if (latest != null) {
      downloadDao.upsert(
        latest.copy(
          downloadedBytes = totalDownloaded.get(),
          metadataJson = serializeChunks(chunkRanges, latest.metadataJson)
        )
      )
    }
    results.all { it }
  }

  private suspend fun handleTransientFailure(
    item: DownloadEntity,
    message: String,
    settings: UdmSettings,
    retryable: Boolean
  ) {
    val itemOpts = parseItemOptions(item.metadataJson)
    val effectiveDelayMin =
      when (itemOpts.retryEnabled) {
        false -> 0
        true -> if (settings.retryDelayMinutes > 0) settings.retryDelayMinutes else 1
        null -> settings.retryDelayMinutes
      }
    val canRetry =
      retryable &&
        effectiveDelayMin > 0 &&
        (settings.keepTrying || item.retryCount < 3)
    if (canRetry) {
      val nextRetry = item.retryCount + 1
      val waitMin = effectiveDelayMin
      downloadDao.updateRetryState(
        id = item.id,
        status = TransferStatus.PAUSED,
        retryCount = nextRetry,
        errorMessage = "$message (Retry $nextRetry in ${waitMin}m)",
        byRule = true,
        reason = "Retrying in ${waitMin}m"
      )
      scope.launch {
        delay(waitMin * 60_000L)
        val latest = downloadDao.getById(item.id) ?: return@launch
        if (latest.status == TransferStatus.PAUSED && latest.isPausedByRule && !deletedIds.contains(item.id)) {
          startOrResume(latest.copy(retryCount = nextRetry), latestSettings)
        }
      }
    } else {
      downloadDao.upsert(
        item.copy(
          status = TransferStatus.ERROR,
          errorMessage = message,
          speedBytesPerSec = 0L,
          etaSeconds = -1L
        )
      )
      recordDailyFailure()
    }
  }

  fun pause(id: String, byRule: Boolean = false, reason: String = "") {
    pauseFlags[id]?.set(true)
    activeCalls.remove(id)?.forEach { runCatching { it.cancel() } }
    activeJobs.remove(id)?.cancel()
    removeLiveProgress(id)
    scope.launch {
      if (!deletedIds.contains(id)) {
        downloadDao.updateStatus(id, TransferStatus.PAUSED, byRule, reason)
      }
      scheduleQueue(latestSettings)
    }
  }

  fun cancelAndRemove(item: DownloadEntity, deleteFile: Boolean) {
    deletedIds.add(item.id)
    pauseFlags[item.id]?.set(true)
    activeCalls.remove(item.id)?.forEach { runCatching { it.cancel() } }
    activeJobs.remove(item.id)?.cancel()
    removeLiveProgress(item.id)
    scope.launch {
      if (deleteFile) deleteFilesFor(item)
      downloadDao.deleteById(item.id)
      scheduleQueue(latestSettings)
    }
  }

  fun pauseAll(byRule: Boolean = false, reason: String = "") {
    pauseFlags.values.forEach { it.set(true) }
    activeCalls.values.forEach { list -> list.forEach { runCatching { it.cancel() } } }
    activeCalls.clear()
    activeJobs.values.forEach { it.cancel() }
    activeJobs.clear()
    _liveProgress.value = emptyMap()
    scope.launch {
      downloadDao.getAllOnce()
        .filter { it.status.isActive }
        .forEach { downloadDao.updateStatus(it.id, TransferStatus.PAUSED, byRule, reason) }
    }
  }

  fun resumeAll(settings: UdmSettings, onlyRulePaused: Boolean = false) {
    latestSettings = settings
    scope.launch {
      val paused =
        downloadDao.getAllOnce()
          .filter { it.status == TransferStatus.PAUSED && (!onlyRulePaused || it.isPausedByRule) }
      paused.forEach {
        downloadDao.updateStatus(it.id, TransferStatus.QUEUED, byRule = false, reason = "")
      }
      scheduleQueue(settings)
    }
  }

  fun restart(item: DownloadEntity, settings: UdmSettings) {
    latestSettings = settings
    pauseFlags[item.id]?.set(true)
    activeJobs.remove(item.id)?.cancel()
    removeLiveProgress(item.id)
    scope.launch {
      deleteFilesFor(item)
      val fresh =
        item.copy(
          downloadedBytes = 0L,
          speedBytesPerSec = 0L,
          etaSeconds = -1L,
          metadataJson = "",
          status = TransferStatus.QUEUED,
          errorMessage = "",
          retryCount = 0,
          isPausedByRule = false,
          pausedReason = ""
        )
      downloadDao.upsert(fresh)
      scheduleQueue(settings)
    }
  }

  fun deleteFilesFor(item: DownloadEntity) {
    if (item.filePath.isNotBlank()) {
      File(item.filePath).delete()
      File("${item.filePath}.udmpart").delete()
    }
    if (item.safUri.isNotBlank()) {
      runCatching { DocumentFile.fromSingleUri(context, Uri.parse(item.safUri))?.delete() }
    }
  }

  fun enqueueViaSystemDownloadManager(
    title: String,
    url: String,
    referer: String = "",
    userAgent: String = VideoExtractorEngine.DEFAULT_UA,
    mimeType: String = "application/octet-stream",
    wifiOnly: Boolean = false
  ): Result<Long> =
    runCatching {
      val dm = context.getSystemService(DownloadManager::class.java)
        ?: error("System DownloadManager unavailable")
      val safeTitle = FormatUtils.sanitizeFileName(title)
      val req =
        DownloadManager.Request(Uri.parse(url))
          .setTitle(safeTitle)
          .setDescription("Downloading via Android DownloadManager (UDM)")
          .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
          .setAllowedOverMetered(!wifiOnly)
          .setAllowedOverRoaming(!wifiOnly)
          .addRequestHeader("User-Agent", userAgent.ifBlank { VideoExtractorEngine.DEFAULT_UA })
          .apply {
            if (mimeType.isNotBlank() && mimeType != "*/*") setMimeType(mimeType)
            if (referer.isNotBlank()) addRequestHeader("Referer", referer)
            runCatching {
              setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, "UDM/$safeTitle")
            }
          }
      dm.enqueue(req)
    }

  private fun clientForProxy(proxyAddress: String): OkHttpClient {
    val trimmed = proxyAddress.trim()
    if (trimmed.isBlank()) return client
    val host = trimmed.substringBeforeLast(':').trim()
    val port = trimmed.substringAfterLast(':', "").trim().toIntOrNull() ?: 8080
    if (host.isBlank() || port !in 1..65535) return client
    return client.newBuilder()
      .proxy(Proxy(Proxy.Type.HTTP, InetSocketAddress(host, port)))
      .build()
  }

  fun probeUrl(
    url: String,
    referer: String = "",
    userAgent: String = VideoExtractorEngine.DEFAULT_UA,
    proxyAddress: String = ""
  ): UrlProbeResult {
    val effectiveClient = clientForProxy(proxyAddress)
    return runCatching {
        val headReq =
          Request.Builder()
            .url(url)
            .head()
            .header("User-Agent", userAgent)
            .apply { if (referer.isNotBlank()) header("Referer", referer) }
            .build()

        effectiveClient.newCall(headReq).execute().use { resp ->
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

        val rangeReq =
          Request.Builder()
            .url(url)
            .get()
            .header("User-Agent", userAgent)
            .header("Range", "bytes=0-0")
            .apply { if (referer.isNotBlank()) header("Referer", referer) }
            .build()

        effectiveClient.newCall(rangeReq).execute().use { resp ->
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

  private fun emitLiveProgress(id: String, progress: TransferLiveProgress) {
    _liveProgress.value = _liveProgress.value.toMutableMap().apply { put(id, progress) }
  }

  private fun removeLiveProgress(id: String) {
    if (_liveProgress.value.containsKey(id)) {
      _liveProgress.value = _liveProgress.value.toMutableMap().apply { remove(id) }
    }
  }

  private suspend fun checkCloseWhenDone(settings: UdmSettings) {
    if (!settings.closeWhenDone) return
    val remainingActive = downloadDao.getAllOnce().any { it.status.isActive }
    if (!remainingActive) {
      _closeWhenDoneEvents.tryEmit(Unit)
    }
  }

  private suspend fun recordDailyTraffic(bytesDelta: Long, secondsDelta: Long) {
    if (statsDao == null || (bytesDelta <= 0L && secondsDelta <= 0L)) return
    val isMetered = isOnMeteredNetwork()
    statsMutex.withLock {
      val key = todayKey()
      val existing = statsDao.getDay(key) ?: StatsDailyEntity(dayKey = key)
      statsDao.upsert(
        existing.copy(
          downloadedBytes = existing.downloadedBytes + bytesDelta,
          mobileBytes = existing.mobileBytes + if (isMetered) bytesDelta else 0L,
          activeSeconds = existing.activeSeconds + secondsDelta
        )
      )
    }
  }

  private suspend fun recordDailyFinished() {
    if (statsDao == null) return
    statsMutex.withLock {
      val key = todayKey()
      val existing = statsDao.getDay(key) ?: StatsDailyEntity(dayKey = key)
      statsDao.upsert(existing.copy(finishedCount = existing.finishedCount + 1))
    }
  }

  private suspend fun recordDailyFailure() {
    if (statsDao == null) return
    statsMutex.withLock {
      val key = todayKey()
      val existing = statsDao.getDay(key) ?: StatsDailyEntity(dayKey = key)
      statsDao.upsert(existing.copy(failedCount = existing.failedCount + 1))
    }
  }

  private fun isOnMeteredNetwork(): Boolean {
    val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
    val net = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(net) ?: return false
    return !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) &&
      caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
  }

  private fun todayKey(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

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
        val outStream = context.contentResolver.openOutputStream(created.uri) ?: return ""
        outStream.use { out ->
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
        if (arr != null && arr.length() == parts) {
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

  private fun serializeChunks(chunks: List<ChunkRange>, existingMeta: String = ""): String {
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
    val obj =
      if (existingMeta.isNotBlank()) runCatching { JSONObject(existingMeta) }.getOrDefault(JSONObject())
      else JSONObject()
    return obj.put("chunks", arr).toString()
  }

  private fun clearChunksInMeta(existingMeta: String): String {
    if (existingMeta.isBlank()) return ""
    return runCatching {
      JSONObject(existingMeta).apply { remove("chunks") }.toString()
    }.getOrDefault("")
  }

  companion object {
    private val optionsJsonAdapter by lazy {
      com.squareup.moshi.Moshi.Builder().build().adapter(Map::class.java)
    }

    fun encodeItemOptions(options: ItemDownloadOptions): String {
      val map = LinkedHashMap<String, Any>()
      options.wifiOnly?.let { map["wifiOnly"] = it }
      options.retryEnabled?.let { map["retryEnabled"] = it }
      if (options.proxyAddress.isNotBlank()) map["proxy"] = options.proxyAddress.trim()
      if (options.customTreeUri.isNotBlank()) map["customTreeUri"] = options.customTreeUri.trim()
      return if (map.isEmpty()) "" else optionsJsonAdapter.toJson(map)
    }

    fun parseItemOptions(metaJson: String): ItemDownloadOptions {
      if (metaJson.isBlank()) return ItemDownloadOptions()
      return runCatching {
        @Suppress("UNCHECKED_CAST")
        val map = optionsJsonAdapter.fromJson(metaJson) as? Map<String, Any?> ?: return ItemDownloadOptions()
        ItemDownloadOptions(
          wifiOnly = map["wifiOnly"] as? Boolean,
          retryEnabled = map["retryEnabled"] as? Boolean,
          proxyAddress = (map["proxy"] as? String).orEmpty(),
          customTreeUri = (map["customTreeUri"] as? String).orEmpty()
        )
      }.getOrDefault(ItemDownloadOptions())
    }

    fun isValidContentRange(header: String?, expectedStart: Long): Boolean {
      if (header.isNullOrBlank()) return false
      val match = Regex("bytes\\s+(\\d+)-(\\d+)/(\\d+|\\*)", RegexOption.IGNORE_CASE).find(header.trim())
        ?: return false
      val start = match.groupValues[1].toLongOrNull() ?: return false
      val end = match.groupValues[2].toLongOrNull() ?: return false
      return start == expectedStart && end >= start
    }

    fun hasRemoteValidatorChanged(
      previousETag: String,
      newETag: String,
      previousLastModified: String,
      newLastModified: String
    ): Boolean {
      if (previousETag.isNotBlank() && newETag.isNotBlank() && previousETag != newETag) return true
      if (previousLastModified.isNotBlank() && newLastModified.isNotBlank() && previousLastModified != newLastModified) {
        return true
      }
      return false
    }

    fun isHourInScheduleWindow(hour: Int, startHour: Int, endHour: Int): Boolean {
      if (startHour == endHour) return true
      return if (startHour < endHour) {
        hour in startHour until endHour
      } else {
        // Overnight wrap, e.g., 22:00 -> 06:00
        hour >= startHour || hour < endHour
      }
    }
  }
}
