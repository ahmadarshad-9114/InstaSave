package com.example.instasave

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class DownloadService : Service() {
    @Inject lateinit var downloads: Downloads
    @Inject lateinit var downloader: VideoDownloader
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val request = downloads.state.value as? Transfer.Active
        if (request == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action == Downloads.CANCEL) {
            if (job != null) {
                downloads.update(request.copy(progress = Progress(Phase.CANCELLING)))
                job?.cancel()
            } else {
                downloads.update(Transfer.Idle)
                stopSelf()
            }
            return START_NOT_STICKY
        }
        if (job?.isActive == true) return START_NOT_STICKY
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                notifications.createNotificationChannel(
                    NotificationChannel(CHANNEL, getString(R.string.channel), NotificationManager.IMPORTANCE_LOW)
                )
            }
            ServiceCompat.startForeground(
                this, ONGOING, notification(request.progress),
                if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
            )
        } catch (_: RuntimeException) {
            downloads.update(Transfer.Failed(R.string.cannot_start))
            stopSelf()
            return START_NOT_STICKY
        }

        job = scope.launch {
            var lastUpdate = 0L
            val result = try {
                val uri = downloader.download(request.link, request.quality) { progress ->
                    scope.launch {
                        if (job?.isActive != true) return@launch
                        downloads.update(request.copy(progress = progress))
                        val now = SystemClock.elapsedRealtime()
                        if (now - lastUpdate >= 900) {
                            lastUpdate = now
                            notifyIfAllowed(ONGOING, notification(progress))
                        }
                    }
                }
                Transfer.Saved(uri)
            } catch (_: CancellationException) {
                Transfer.Idle
            } catch (error: Exception) {
                Transfer.Failed(failureMessage(error))
            }
            downloads.update(result)
            stopForeground(STOP_FOREGROUND_REMOVE)
            if (result is Transfer.Saved || result is Transfer.Failed) {
                val text = if (result is Transfer.Failed) result.message else R.string.saved
                notifyIfAllowed(FINISHED, builder().setContentText(getString(text)).setAutoCancel(true).build())
            }
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun notifyIfAllowed(id: Int, notification: Notification) {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) return
        notifications.notify(id, notification)
    }

    private fun builder(): NotificationCompat.Builder {
        val open = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle(getString(R.string.app_name))
            .setOnlyAlertOnce(true)
            .setContentIntent(PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE))
    }

    private fun notification(progress: Progress): Notification {
        val cancel = PendingIntent.getService(this, 1, downloads.cancelIntent(), PendingIntent.FLAG_IMMUTABLE)
        return builder().setContentText(getString(progress.phase.label))
            .setOngoing(true)
            .setProgress(100, progress.percent ?: 0, progress.percent == null)
            .addAction(0, getString(android.R.string.cancel), cancel)
            .build()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        job?.cancel()
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private companion object {
        const val CHANNEL = "video_downloads"
        const val ONGOING = 101
        const val FINISHED = 102
    }
}
