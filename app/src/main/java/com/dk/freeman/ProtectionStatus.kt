package com.dk.freeman

import android.Manifest
import android.app.NotificationManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.PowerManager
import android.provider.Settings

data class ProtectionStatusState(
    val accessibilityEnabled: Boolean,
    val serviceHeartbeatFresh: Boolean,
    val deviceAdminActive: Boolean,
    val notificationsEnabled: Boolean,
    val batteryOptimizationIgnored: Boolean,
    val vpnPrepared: Boolean
) {
    val screenFilteringActive: Boolean
        get() = accessibilityEnabled || serviceHeartbeatFresh

    val readyForLock: Boolean
        get() = screenFilteringActive && deviceAdminActive && batteryOptimizationIgnored && vpnPrepared
}

object ProtectionStatus {

    fun snapshot(context: Context): ProtectionStatusState {
        return ProtectionStatusState(
            accessibilityEnabled = isAccessibilityEnabled(context),
            serviceHeartbeatFresh = isServiceHeartbeatFresh(context),
            deviceAdminActive = isDeviceAdminActive(context),
            notificationsEnabled = areNotificationsEnabled(context),
            batteryOptimizationIgnored = isBatteryOptimizationIgnored(context),
            vpnPrepared = isVpnPrepared(context)
        )
    }

    fun isAccessibilityEnabled(context: Context): Boolean {
        val enabledServices = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false

        val expectedService = ComponentName(
            context,
            BlockerAccessibilityService::class.java
        )

        return enabledServices.split(":").any { rawServiceName ->
            val serviceName = rawServiceName.trim()
            val componentName = ComponentName.unflattenFromString(serviceName)

            serviceName.equals(expectedService.flattenToString(), ignoreCase = true) ||
                serviceName.equals(expectedService.flattenToShortString(), ignoreCase = true) ||
                (
                    componentName?.packageName.equals(expectedService.packageName, ignoreCase = true) &&
                        componentName?.className.equals(expectedService.className, ignoreCase = true)
                )
        }
    }

    fun isDeviceAdminActive(context: Context): Boolean {
        val devicePolicyManager =
            context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val componentName = ComponentName(context, BlockerDeviceAdminReceiver::class.java)
        return devicePolicyManager.isAdminActive(componentName)
    }

    fun areNotificationsEnabled(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return true
        }

        return context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun isBatteryOptimizationIgnored(context: Context): Boolean {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        return powerManager.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun isVpnPrepared(context: Context): Boolean {
        return VpnService.prepare(context) == null
    }

    private fun isServiceHeartbeatFresh(context: Context): Boolean {
        return LockManager(context).isServiceHeartbeatFreshSync()
    }
}
