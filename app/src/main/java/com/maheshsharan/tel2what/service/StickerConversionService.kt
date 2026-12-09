package com.maheshsharan.tel2what.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.maheshsharan.tel2what.MainActivity
import com.maheshsharan.tel2what.R

/**
 * Keeps the process alive while [ConversionManager] works and shows its progress.
 * Holds no work itself. Every command, including stop, goes through onStartCommand so the
 * service always calls startForeground first: stopping a service that was started with
 * startForegroundService before it reached startForeground crashes the app.
 */
class StickerConversionService : Service() {

    companion object {
        private const val TAG = "Tel2What:Service"
        private const val CHANNEL_ID = "sticker_conversion_channel"
        private const val NOTIFICATION_ID = 1001
        private const val ACTION_STOP = "com.maheshsharan.tel2what.action.STOP_CONVERSION"
        private const val EXTRA_TITLE = "packTitle"
        private const val EXTRA_COMPLETED = "completed"
        private const val EXTRA_TOTAL = "total"

        @Volatile
        private var isRunning = false

        @Volatile
        private var lastCompleted = 0

        @Volatile
        private var lastTotal = 0

        fun start(context: Context, packTitle: String, completed: Int = 0, total: Int = 0) {
            lastCompleted = completed
            lastTotal = total
            val intent = Intent(context, StickerConversionService::class.java)
                .putExtra(EXTRA_TITLE, packTitle)
                .putExtra(EXTRA_COMPLETED, completed)
                .putExtra(EXTRA_TOTAL, total)
            try {
                ContextCompat.startForegroundService(context, intent)
                isRunning = true
            } catch (e: IllegalStateException) {
                Log.w(TAG, "Foreground service not allowed right now", e)
            }
        }

        fun updateProgress(context: Context, completed: Int, total: Int, packTitle: String) {
            if (!isRunning) return
            lastCompleted = completed
            lastTotal = total
            context.getSystemService(NotificationManager::class.java)
                ?.notify(NOTIFICATION_ID, buildNotification(context, packTitle, completed, total))
        }

        fun stop(context: Context) {
            if (!isRunning) return
            isRunning = false
            val intent = Intent(context, StickerConversionService::class.java).setAction(ACTION_STOP)
            try {
                context.startService(intent)
            } catch (e: IllegalStateException) {
                context.stopService(intent.setAction(null))
            }
        }

        private fun buildNotification(context: Context, packTitle: String, completed: Int, total: Int): Notification {
            val openApp = PendingIntent.getActivity(
                context, 0,
                Intent(context, MainActivity::class.java)
                    .setAction(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            return NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(context.getString(R.string.notification_converting_title, packTitle))
                .setContentText(
                    if (total > 0) context.resources.getQuantityString(R.plurals.notification_converting_progress, total, completed, total)
                    else context.getString(R.string.notification_converting_preparing)
                )
                .setProgress(total, completed, total <= 0)
                .setContentIntent(openApp)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .build()
        }
    }

    override fun onCreate() {
        super.onCreate()
        val channel = NotificationChannel(
            CHANNEL_ID, getString(R.string.notification_channel_conversion), NotificationManager.IMPORTANCE_LOW
        )
        getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val title = intent?.getStringExtra(EXTRA_TITLE) ?: getString(R.string.app_name)
        val completed = intent?.getIntExtra(EXTRA_COMPLETED, lastCompleted) ?: lastCompleted
        val total = intent?.getIntExtra(EXTRA_TOTAL, lastTotal) ?: lastTotal
        ServiceCompat.startForeground(
            this, NOTIFICATION_ID, buildNotification(this, title, completed, total),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        )
        if (intent?.action == ACTION_STOP || !isRunning) {
            isRunning = false
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        isRunning = false
        stopSelf()
    }

    override fun onDestroy() {
        isRunning = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
