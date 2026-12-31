package com.vddownloader

import android.Manifest
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

// Keeps the app alive while downloading and shows the progress in a notification
class DownloadService : Service() {

    companion object {
        private const val CHANNEL = "downloads"
        private const val PROGRESS_ID = 1
        private const val DONE_ID = 2

        // Downloads run here, so they continue when the screen is closed
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

        var active = false
            private set

        // True after the user presses Cancel, until the next batch starts
        @Volatile
        var cancelled = false
            private set

        // Process ids of the downloads in this batch
        private val running = java.util.concurrent.ConcurrentHashMap<String, Boolean>()

        // Returns false when the batch is cancelled and the download must not start
        fun register(id: String): Boolean {
            running[id] = true
            return !cancelled
        }

        fun cancel() {
            cancelled = true
            for (id in running.keys) {
                YoutubeDL.getInstance().destroyProcessById(id)
            }
        }

        private var appContext: Context? = null
        private var instance: DownloadService? = null
        private var percents = IntArray(0)
        private var doneCount = 0
        private var lastOverall = -1

        fun begin(activity: Activity, total: Int) {
            appContext = activity.applicationContext
            active = true
            cancelled = false
            running.clear()
            percents = IntArray(total)
            doneCount = 0
            lastOverall = -1

            // Android 13 and newer asks the user before showing notifications
            if (Build.VERSION.SDK_INT >= 33 &&
                activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                activity.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
            }

            val intent = Intent(activity, DownloadService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                activity.startForegroundService(intent)
            } else {
                activity.startService(intent)
            }
        }

        fun progress(index: Int, percent: Int) {
            if (index >= percents.size) return
            percents[index] = percent.coerceIn(0, 100)
            refresh()
        }

        fun itemDone(index: Int) {
            doneCount++
            lastOverall = -1
            progress(index, 100)
        }

        fun finish(failed: Int) {
            val context = appContext ?: return
            active = false
            instance?.shutDown()

            val total = percents.size
            val text = if (cancelled) Lang.t("Download cancelled", "បានបោះបង់ការទាញយក")
            else if (failed == 0) Lang.t("All $total download(s) saved to Gallery", "បានរក្សាទុកទាំង $total ក្នុង Gallery")
            else Lang.t("Done: ${total - failed} ok, $failed failed", "រួចរាល់៖ ជោគជ័យ ${total - failed} បរាជ័យ $failed")
            val done = builder(context)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle("VD Downloader")
                .setContentText(text)
                .setAutoCancel(true)
                .build()
            manager(context).notify(DONE_ID, done)
        }

        private fun refresh() {
            val context = appContext ?: return
            if (!active || percents.isEmpty()) return
            val overall = percents.sum() / percents.size
            if (overall == lastOverall) return
            lastOverall = overall
            manager(context).notify(PROGRESS_ID, progressNotification(context))
        }

        private fun progressNotification(context: Context): Notification {
            val overall = if (percents.isEmpty()) 0 else percents.sum() / percents.size
            return builder(context)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(Lang.t("Downloading $overall%", "កំពុងទាញយក $overall%"))
                .setContentText(Lang.t("$doneCount of ${percents.size} finished", "រួចរាល់ $doneCount ក្នុងចំណោម ${percents.size}"))
                .setProgress(100, overall, false)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .build()
        }

        // Tapping a notification opens the app
        private fun builder(context: Context): NotificationCompat.Builder {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                manager(context).createNotificationChannel(
                    NotificationChannel(CHANNEL, Lang.t("Downloads", "ការទាញយក"), NotificationManager.IMPORTANCE_LOW)
                )
            }
            val open = context.packageManager.getLaunchIntentForPackage(context.packageName)
            val pending = PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_IMMUTABLE)
            return NotificationCompat.Builder(context, CHANNEL).setContentIntent(pending)
        }

        private fun manager(context: Context) =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    }

    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        instance = this
        val notification = progressNotification(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(PROGRESS_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(PROGRESS_ID, notification)
        }

        if (!active) {
            shutDown()
        } else if (wakeLock == null) {
            // Keeps the phone working while the screen is off (one hour at most)
            val power = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "vddownloader:download")
            wakeLock?.acquire(60 * 60 * 1000L)
        }
        return START_NOT_STICKY
    }

    private fun shutDown() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (wakeLock?.isHeld == true) wakeLock?.release()
        wakeLock = null
        instance = null
        super.onDestroy()
    }
}
