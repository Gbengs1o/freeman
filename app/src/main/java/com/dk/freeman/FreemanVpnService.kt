package com.dk.freeman

import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class FreemanVpnService : VpnService() {

    private val serviceScope = CoroutineScope(Dispatchers.IO + Job())
    private var vpnInterface: ParcelFileDescriptor? = null
    private var monitorJob: Job? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(
            FreemanNotifications.VPN_NOTIFICATION_ID,
            FreemanNotifications.vpnForegroundNotification(this)
        )

        if (intent?.action == ACTION_STOP) {
            monitorJob?.cancel()
            stopVpnAndSelf()
            return START_NOT_STICKY
        }

        monitorJob?.cancel()
        monitorJob = serviceScope.launch {
            monitorProtection()
        }
        return START_STICKY
    }

    private suspend fun monitorProtection() {
        while (shouldBlockNetwork()) {
            ensureVpn()
            delay(CHECK_INTERVAL_MILLIS)
        }
        stopVpnAndSelf()
    }

    private suspend fun shouldBlockNetwork(): Boolean {
        val appContext = applicationContext
        val locked = BootLockState.isLocked(appContext) || try {
            LockManager(appContext).isLocked.first()
        } catch (_: Exception) {
            false
        }

        if (!locked) return false

        val status = ProtectionStatus.snapshot(appContext)
        return !status.serviceHeartbeatFresh
    }

    private fun ensureVpn() {
        if (vpnInterface != null) return

        vpnInterface = try {
            Builder()
                .setSession("Freeman emergency shield")
                .setMtu(1500)
                .addAddress("10.88.0.2", 32)
                .addRoute("0.0.0.0", 0)
                .apply {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        setMetered(false)
                    }
                }
                .establish()
        } catch (exception: Exception) {
            Log.w("Freeman", "Unable to establish emergency VPN", exception)
            null
        }
    }

    private fun stopVpnAndSelf() {
        vpnInterface?.close()
        vpnInterface = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onRevoke() {
        stopVpnAndSelf()
        super.onRevoke()
    }

    override fun onDestroy() {
        serviceScope.cancel()
        vpnInterface?.close()
        vpnInterface = null
        super.onDestroy()
    }

    companion object {
        private const val ACTION_REFRESH = "com.dk.freeman.action.REFRESH_VPN"
        private const val ACTION_STOP = "com.dk.freeman.action.STOP_VPN"
        private const val CHECK_INTERVAL_MILLIS = 5_000L

        fun refresh(context: Context) {
            if (prepare(context) != null) return

            val intent = Intent(context, FreemanVpnService::class.java).apply {
                action = ACTION_REFRESH
            }
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (exception: Exception) {
                Log.w("Freeman", "Unable to start emergency VPN", exception)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, FreemanVpnService::class.java).apply {
                action = ACTION_STOP
            }
            context.stopService(intent)
        }
    }
}
