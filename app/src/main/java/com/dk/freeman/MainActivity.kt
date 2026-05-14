package com.dk.freeman

import android.Manifest
import android.app.admin.DevicePolicyManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dk.freeman.ui.theme.FreemanTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

class MainActivity : ComponentActivity() {
    private lateinit var lockManager: LockManager
    private lateinit var devicePolicyManager: DevicePolicyManager
    private lateinit var componentName: ComponentName

    private val activateDeviceAdminLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        // Status is refreshed continuously while this screen is open.
    }

    private val requestNotificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        // Filtering still works if notifications are denied, but reboot warnings are weaker.
    }

    private val prepareVpnLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        ProtectionWatchdog.schedule(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lockManager = LockManager(this)
        devicePolicyManager = getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        componentName = ComponentName(this, BlockerDeviceAdminReceiver::class.java)
        requestNotificationPermissionIfNeeded()
        ProtectionWatchdog.schedule(this)

        setContent {
            FreemanTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    MainScreen()
                }
            }
        }
    }

    @Composable
    fun MainScreen() {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val isLocked by lockManager.isLocked.collectAsState(initial = false)
        val lockStartTime by lockManager.lockStartTime.collectAsState(initial = 0L)

        var statusRefresh by remember { mutableIntStateOf(0) }
        val protectionStatus = remember(statusRefresh) { ProtectionStatus.snapshot(context) }
        var timeRemainingString by remember { mutableStateOf("Calculating...") }

        LaunchedEffect(Unit) {
            while (true) {
                statusRefresh += 1
                delay(1500)
            }
        }

        LaunchedEffect(isLocked) {
            lockManager.syncBootLockState()
            if (isLocked) {
                FreemanNotifications.showLockNotification(context)
            } else {
                FreemanNotifications.clearLockNotification(context)
            }
        }

        LaunchedEffect(isLocked, lockStartTime) {
            while (isLocked) {
                val remaining = lockManager.getRemainingTime()
                if (remaining <= 0) {
                    lockManager.checkAndUnlockIfExpired()
                    FreemanNotifications.clearLockNotification(context)
                    timeRemainingString = "Expired"
                } else {
                    timeRemainingString = formatRemainingTime(remaining)
                }
                delay(60_000)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (isLocked) {
                LockedView(timeRemainingString)
            } else {
                SetupHeader()
            }

            ProtectionStatusDashboard(
                status = protectionStatus,
                onAccessibilityClick = { openAccessibilitySettings(context) },
                onDeviceAdminClick = { requestDeviceAdmin() },
                onNotificationsClick = { openNotificationSettings(context) },
                onBatteryClick = { requestBatteryOptimizationExemption(context) },
                onVpnClick = { requestVpnPermission(context) }
            )

            val shouldBlockNetwork = isLocked && !protectionStatus.serviceHeartbeatFresh
            LaunchedEffect(isLocked, shouldBlockNetwork) {
                if (shouldBlockNetwork) {
                    FreemanVpnService.refresh(context)
                } else {
                    FreemanVpnService.stop(context)
                }
            }

            if (!isLocked) {
                StartLockButton(
                    readyForLock = protectionStatus.readyForLock,
                    onEnableClicked = {
                        scope.launch {
                            if (checkAndRequestPermissions(context)) {
                                lockManager.setLocked(true)
                                FreemanNotifications.showLockNotification(context)
                                Toast.makeText(
                                    context,
                                    "Freeman locked for 60 days",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    }
                )
            }
        }
    }

    @Composable
    fun LockedView(timeRemaining: String) {
        Spacer(modifier = Modifier.height(8.dp))
        Icon(
            imageVector = Icons.Filled.Lock,
            contentDescription = "Locked",
            modifier = Modifier.size(72.dp),
            tint = MaterialTheme.colorScheme.primary
        )
        Text(
            text = "Device Protected",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Time remaining: $timeRemaining",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.secondary,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Text(
            text = "Stay strong. Protection is active while the required Android settings remain enabled.",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center
        )
    }

    @Composable
    fun SetupHeader() {
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Freeman",
            style = MaterialTheme.typography.displayMedium,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Block adult content and lock protection for 60 days.",
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyLarge
        )

        Card(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.errorContainer
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Self-protection mode",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Freeman needs Accessibility, Device Admin, and battery protection to keep filtering after restarts.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
        }
    }

    @Composable
    fun ProtectionStatusDashboard(
        status: ProtectionStatusState,
        onAccessibilityClick: () -> Unit,
        onDeviceAdminClick: () -> Unit,
        onNotificationsClick: () -> Unit,
        onBatteryClick: () -> Unit,
        onVpnClick: () -> Unit
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Protection status",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            StatusRow(
                title = "Screen filtering",
                description = "Accessibility service",
                enabled = status.screenFilteringActive,
                actionText = "Open",
                onAction = onAccessibilityClick
            )
            StatusRow(
                title = "Filter awake",
                description = "Service heartbeat",
                enabled = status.serviceHeartbeatFresh,
                actionText = "Open",
                onAction = onAccessibilityClick
            )
            StatusRow(
                title = "Uninstall protection",
                description = "Device administrator",
                enabled = status.deviceAdminActive,
                actionText = "Enable",
                onAction = onDeviceAdminClick
            )
            StatusRow(
                title = "Restart alerts",
                description = "Notification permission",
                enabled = status.notificationsEnabled,
                actionText = "Open",
                onAction = onNotificationsClick
            )
            StatusRow(
                title = "Battery survival",
                description = "Ignore battery optimization",
                enabled = status.batteryOptimizationIgnored,
                actionText = "Allow",
                onAction = onBatteryClick
            )
            StatusRow(
                title = "Boot internet shield",
                description = "Emergency VPN permission",
                enabled = status.vpnPrepared,
                actionText = "Enable",
                onAction = onVpnClick
            )
        }
    }

    @Composable
    fun StatusRow(
        title: String,
        description: String,
        enabled: Boolean,
        actionText: String,
        onAction: () -> Unit
    ) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Text(
                    text = if (enabled) "ON" else "OFF",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (enabled) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                    fontWeight = FontWeight.Bold
                )
                OutlinedButton(onClick = onAction) {
                    Text(actionText)
                }
            }
        }
    }

    @Composable
    fun StartLockButton(readyForLock: Boolean, onEnableClicked: () -> Unit) {
        Button(
            onClick = onEnableClicked,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
        ) {
            Text(
                text = if (readyForLock) "Start 60 Day Lock" else "Complete Setup",
                fontSize = 18.sp
            )
        }
    }

    private fun checkAndRequestPermissions(context: Context): Boolean {
        if (!ProtectionStatus.snapshot(context).screenFilteringActive) {
            Toast.makeText(
                context,
                "Enable Freeman Content Blocker in Accessibility",
                Toast.LENGTH_LONG
            ).show()
            openAccessibilitySettings(context)
            return false
        }

        if (!ProtectionStatus.isDeviceAdminActive(context)) {
            Toast.makeText(
                context,
                "Activate Freeman Administrator",
                Toast.LENGTH_LONG
            ).show()
            requestDeviceAdmin()
            return false
        }

        if (!ProtectionStatus.isBatteryOptimizationIgnored(context)) {
            Toast.makeText(
                context,
                "Allow Freeman to ignore battery optimization",
                Toast.LENGTH_LONG
            ).show()
            requestBatteryOptimizationExemption(context)
            return false
        }

        if (!ProtectionStatus.isVpnPrepared(context)) {
            Toast.makeText(
                context,
                "Allow Freeman VPN to block internet when filtering is not awake",
                Toast.LENGTH_LONG
            ).show()
            requestVpnPermission(context)
            return false
        }

        return true
    }

    private fun requestDeviceAdmin() {
        val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
            putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, componentName)
            putExtra(
                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                "Required to discourage uninstalling Freeman during the lock period."
            )
        }
        activateDeviceAdminLauncher.launch(intent)
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestNotificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun requestBatteryOptimizationExemption(context: Context) {
        val packageUri = Uri.parse("package:${context.packageName}")
        val requestIntent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = packageUri
        }

        try {
            context.startActivity(requestIntent)
        } catch (_: ActivityNotFoundException) {
            context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }

    private fun requestVpnPermission(context: Context) {
        val intent = VpnService.prepare(context)
        if (intent != null) {
            prepareVpnLauncher.launch(intent)
        } else {
            Toast.makeText(context, "Freeman VPN permission already enabled", Toast.LENGTH_SHORT)
                .show()
        }
    }

    private fun openAccessibilitySettings(context: Context) {
        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    private fun openNotificationSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
            context.startActivity(intent)
        } else {
            openAppSettings(context)
        }
    }

    private fun openAppSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
        }
        context.startActivity(intent)
    }

    private fun formatRemainingTime(remainingMillis: Long): String {
        val days = TimeUnit.MILLISECONDS.toDays(remainingMillis)
        val hours = TimeUnit.MILLISECONDS.toHours(remainingMillis) % 24
        val minutes = TimeUnit.MILLISECONDS.toMinutes(remainingMillis) % 60
        return "$days days, $hours hours, $minutes min"
    }
}
