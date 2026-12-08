package com.example.service

import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.UdmApplication
import com.example.data.TransferStatus
import com.example.engine.FormatUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class DownloadForegroundService : Service() {

  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private var observerJob: Job? = null

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    val app = application as UdmApplication
    when (intent?.action) {
      ACTION_PAUSE_ALL -> {
        app.httpDownloadEngine.pauseAll()
        stopSelf()
        return START_NOT_STICKY
      }
      ACTION_STOP_SERVICE -> {
        app.httpDownloadEngine.pauseAll()
        stopSelf()
        return START_NOT_STICKY
      }
    }

    promoteToForeground("UDM Transfers", "Preparing background downloads...", 0, true)
    startObservingDownloads(app)
    return START_STICKY
  }

  private fun startObservingDownloads(app: UdmApplication) {
    if (observerJob?.isActive == true) return
    observerJob =
      serviceScope.launch {
        launch {
          app.httpDownloadEngine.completions.collect { done ->
            val settings = app.settingsStore.settingsFlow.first()
            if (settings.notificationsEnabled && settings.completionNotifications) {
              postCompletionNotification(done.id.hashCode(), done.title)
            }
          }
        }
        launch {
          app.httpDownloadEngine.closeWhenDoneEvents.collect {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
          }
        }
        combine(
          app.database.downloadDao().observeAll(),
          app.httpDownloadEngine.liveProgress
        ) { items, live ->
          items to live
        }.collect { (items, live) ->
          val active = items.filter { it.status.isActive }
          if (active.isEmpty()) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
          } else {
            val totalSpeed =
              active.sumOf { d -> live[d.id]?.speedBytesPerSec ?: d.speedBytesPerSec }
            val knownTotal =
              active.map { d -> live[d.id]?.totalBytes ?: d.totalBytes }.filter { it > 0 }.sum()
            val knownDone =
              active
                .filter { d -> (live[d.id]?.totalBytes ?: d.totalBytes) > 0 }
                .sumOf { d -> live[d.id]?.downloadedBytes ?: d.downloadedBytes }
            val pct =
              if (knownTotal > 0) ((knownDone * 100L) / knownTotal).toInt().coerceIn(0, 100) else 0
            val title =
              if (active.size == 1) active.first().title else "${active.size} active transfers"
            val text =
              "${FormatUtils.formatSpeed(totalSpeed)} • ${active.count { it.status == TransferStatus.DOWNLOADING }} downloading"
            promoteToForeground(title, text, pct, knownTotal <= 0)
          }
        }
      }
  }

  private fun promoteToForeground(title: String, text: String, progress: Int, indeterminate: Boolean) {
    val openIntent =
      PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
      )
    val pauseIntent =
      PendingIntent.getService(
        this,
        1,
        Intent(this, DownloadForegroundService::class.java).apply { action = ACTION_PAUSE_ALL },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
      )

    val notification =
      NotificationCompat.Builder(this, UdmApplication.CHANNEL_DOWNLOADS)
        .setSmallIcon(R.drawable.ic_launcher_foreground)
        .setContentTitle(title)
        .setContentText(text)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setContentIntent(openIntent)
        .setProgress(100, progress, indeterminate)
        .addAction(0, "Pause all", pauseIntent)
        .build()

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      startForeground(
        NOTIFICATION_ID,
        notification,
        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
      )
    } else {
      startForeground(NOTIFICATION_ID, notification)
    }
  }

  private fun postCompletionNotification(id: Int, title: String) {
    val openIntent =
      PendingIntent.getActivity(
        this,
        id,
        Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
      )
    val notif =
      NotificationCompat.Builder(this, UdmApplication.CHANNEL_COMPLETED)
        .setSmallIcon(R.drawable.ic_launcher_foreground)
        .setContentTitle("Download finished")
        .setContentText(title)
        .setAutoCancel(true)
        .setContentIntent(openIntent)
        .build()
    getSystemService(NotificationManager::class.java)?.notify(id, notif)
  }

  override fun onDestroy() {
    serviceScope.cancel()
    super.onDestroy()
  }

  companion object {
    const val NOTIFICATION_ID = 4102
    const val ACTION_PAUSE_ALL = "com.example.udm.PAUSE_ALL"
    const val ACTION_STOP_SERVICE = "com.example.udm.STOP_SERVICE"

    fun ensureStarted(context: Context) {
      val intent = Intent(context, DownloadForegroundService::class.java)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.startForegroundService(intent)
      } else {
        context.startService(intent)
      }
    }
  }
}
