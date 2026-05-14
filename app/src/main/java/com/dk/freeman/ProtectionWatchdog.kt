package com.dk.freeman

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.flow.first

object ProtectionWatchdog {

    private const val WATCHDOG_REQUEST_CODE = 2001
    private const val CHECK_INTERVAL_MILLIS = 15 * 60 * 1000L

    fun runLockedBootCheck(context: Context) {
        val appContext = context.applicationContext
        if (!BootLockState.isLocked(appContext)) {
            return
        }

        FreemanNotifications.showProtectionAlert(
            context = appContext,
            title = "Freeman needs screen filtering",
            text = "After restart, unlock the phone and re-enable Freeman Content Blocker."
        )
        FreemanVpnService.refresh(appContext)
        schedule(appContext)
    }

    suspend fun runCheck(context: Context) {
        val appContext = context.applicationContext
        val lockManager = LockManager(appContext)
        val isLocked = lockManager.isLocked.first()

        if (!isLocked) {
            FreemanVpnService.stop(appContext)
            FreemanNotifications.clearLockNotification(appContext)
            return
        }

        val remainingTime = lockManager.getRemainingTime()
        if (remainingTime <= 0) {
            lockManager.checkAndUnlockIfExpired()
            FreemanVpnService.stop(appContext)
            FreemanNotifications.clearLockNotification(appContext)
            return
        }

        lockManager.syncBootLockState()
        FreemanNotifications.showLockNotification(appContext)

        val status = ProtectionStatus.snapshot(appContext)
        if (!status.serviceHeartbeatFresh) {
            FreemanVpnService.refresh(appContext)
            FreemanNotifications.showProtectionAlert(
                context = appContext,
                title = "Freeman may be asleep",
                text = "Open Freeman if filtering does not resume immediately."
            )
        } else {
            FreemanVpnService.stop(appContext)
        }
    }

    fun schedule(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            System.currentTimeMillis() + CHECK_INTERVAL_MILLIS,
            pendingIntent(context)
        )
    }

    private fun pendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, WatchdogReceiver::class.java)
        return PendingIntent.getBroadcast(
            context,
            WATCHDOG_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
