package com.dk.freeman

import android.accessibilityservice.AccessibilityService
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.cancel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class BlockerAccessibilityService : AccessibilityService() {

    private val serviceScope = CoroutineScope(Dispatchers.Default + Job())
    private lateinit var lockManager: LockManager
    private val blockedKeywords = listOf(
        "porn", "xxx", "adult", "sex", "nude", "naked", "erotic", "nsfw",
        "onlyfans", "cam girl", "camgirl", "escort", "hookup", "explicit",
        "incognito", "private browsing"
    )
    private val sensitiveSettingsKeywords = listOf(
        "freeman", "uninstall", "force stop", "remove app", "app info",
        "device admin", "device administrator", "accessibility",
        "battery optimization", "unrestricted battery", "restricted battery",
        "usage access", "special app access", "install unknown apps",
        "default apps", "default browser", "private dns", "vpn"
    )
    private val sensitivePackages = setOf(
        "com.android.settings",
        "com.google.android.packageinstaller",
        "com.android.packageinstaller",
        "com.google.android.permissioncontroller"
    )

    override fun onServiceConnected() {
        super.onServiceConnected()
        lockManager = LockManager(applicationContext)
        Log.d("Freeman", "Accessibility Service Connected")
        startServiceHeartbeat()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (!::lockManager.isInitialized) return
        
        serviceScope.launch {
            lockManager.markServiceHeartbeat()
            val isLocked = lockManager.isLocked.first()
            if (!isLocked) return@launch

            if (eventContainsBlockedContent(event)) {
                blockCurrentScreen()
                return@launch
            }

            val rootNode = rootInActiveWindow ?: return@launch
            checkForBlockedContent(rootNode, event.packageName?.toString())
        }
    }

    private fun eventContainsBlockedContent(event: AccessibilityEvent): Boolean {
        return event.text.any { text ->
            containsBlockedKeyword(text?.toString(), event.packageName?.toString())
        } || containsBlockedKeyword(event.contentDescription?.toString(), event.packageName?.toString())
    }

    private fun checkForBlockedContent(node: AccessibilityNodeInfo, eventPackageName: String?) {
        val nodePackageName = node.packageName?.toString() ?: eventPackageName

        if (
            containsBlockedKeyword(node.text?.toString(), nodePackageName) ||
            containsBlockedKeyword(node.contentDescription?.toString(), nodePackageName)
        ) {
            blockCurrentScreen()
            return
        }

        for (i in 0 until node.childCount) {
             val child = node.getChild(i)
             if (child != null) {
                 checkForBlockedContent(child, eventPackageName)
                 child.recycle()
             }
        }
    }

    private fun containsBlockedKeyword(value: String?, packageName: String?): Boolean {
        val text = value?.lowercase() ?: return false
        val isSensitivePackage = packageName in sensitivePackages

        for (keyword in blockedKeywords) {
            if (text.contains(keyword)) {
                return true
            }
        }

        if (isSensitivePackage) {
            for (keyword in sensitiveSettingsKeywords) {
                if (text.contains(keyword)) {
                    return true
                }
            }
        }

        return false
    }

    private fun blockCurrentScreen() {
        performGlobalAction(GLOBAL_ACTION_HOME)
    }

    private fun startServiceHeartbeat() {
        serviceScope.launch {
            while (true) {
                lockManager.markServiceHeartbeat()

                val isLocked = lockManager.isLocked.first()
                if (isLocked) {
                    val remainingTime = lockManager.getRemainingTime()
                    if (remainingTime <= 0) {
                        lockManager.checkAndUnlockIfExpired()
                        FreemanNotifications.clearLockNotification(applicationContext)
                    } else {
                        FreemanNotifications.showLockNotification(applicationContext)
                    }
                }

                delay(60_000)
            }
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onInterrupt() {
        Log.d("Freeman", "Accessibility Service Interrupted")
    }
}
