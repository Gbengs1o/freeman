package com.dk.freeman

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

class BlockerDeviceAdminReceiver : DeviceAdminReceiver() {

    override fun onDisableRequested(context: Context, intent: Intent): CharSequence? {
        // In a real-world scenario, we'd check the LockManager here.
        // However, Receivers run on the main thread and DataStore is suspendable.
        // We will do a quick runBlocking check or just return a generic warning.
        // Android may show this message to the user when they try to deactivate.
        
        return "You are currently in a 60-day locked period. Deactivating this administrator is not allowed until the timer expires."
    }

    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
        Toast.makeText(context, "Freeman Administrator Enabled", Toast.LENGTH_SHORT).show()
    }

    override fun onDisabled(context: Context, intent: Intent) {
        super.onDisabled(context, intent)
        Toast.makeText(context, "Freeman Administrator Disabled", Toast.LENGTH_SHORT).show()
    }
}
