package com.dk.freeman

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat

object FreemanNotifications {

    private const val CHANNEL_ID = "freeman_protection"
    private const val LOCK_NOTIFICATION_ID = 1001
    private const val ALERT_NOTIFICATION_ID = 1002
    const val VPN_NOTIFICATION_ID = 1003

    fun showLockNotification(context: Context) {
        showNotification(
            context = context,
            id = LOCK_NOTIFICATION_ID,
            title = "Freeman protection active",
            text = "Screen filtering and lock protection are running.",
            ongoing = true,
            priority = NotificationCompat.PRIORITY_LOW
        )
    }

    fun showProtectionAlert(context: Context, title: String, text: String) {
        showNotification(
            context = context,
            id = ALERT_NOTIFICATION_ID,
            title = title,
            text = text,
            ongoing = false,
            priority = NotificationCompat.PRIORITY_HIGH
        )
    }

    fun clearLockNotification(context: Context) {
        val notificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.cancel(LOCK_NOTIFICATION_ID)
    }

    fun vpnForegroundNotification(context: Context): Notification {
        val notificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        ensureChannel(notificationManager)

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            VPN_NOTIFICATION_ID,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Freeman emergency shield active")
            .setContentText("Internet is blocked until screen filtering is healthy.")
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
    }

    private fun showNotification(
        context: Context,
        id: Int,
        title: String,
        text: String,
        ongoing: Boolean,
        priority: Int
    ) {
        if (!canPostNotifications(context)) {
            return
        }

        val notificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        ensureChannel(notificationManager)

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            id,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(pendingIntent)
            .setOngoing(ongoing)
            .setAutoCancel(!ongoing)
            .setPriority(priority)
            .build()

        try {
            notificationManager.notify(id, notification)
        } catch (_: SecurityException) {
            // Permission can be revoked while the app is running.
        }
    }

    private fun ensureChannel(notificationManager: NotificationManager) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return
        }

        val channel = NotificationChannel(
            CHANNEL_ID,
            "Freeman protection",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Shows lock status and protection warnings"
        }
        notificationManager.createNotificationChannel(channel)
    }

    private fun canPostNotifications(context: Context): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }
}
