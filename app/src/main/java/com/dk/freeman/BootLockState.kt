package com.dk.freeman

import android.content.Context

object BootLockState {
    private const val PREFS_NAME = "boot_lock_state"
    private const val KEY_LOCKED = "locked"
    private const val KEY_LOCK_START_TIME = "lock_start_time"

    fun set(context: Context, locked: Boolean, lockStartTime: Long) {
        storage(context)
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_LOCKED, locked)
            .putLong(KEY_LOCK_START_TIME, if (locked) lockStartTime else 0L)
            .apply()
    }

    fun isLocked(context: Context): Boolean {
        return storage(context)
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_LOCKED, false)
    }

    private fun storage(context: Context): Context {
        return context.applicationContext.createDeviceProtectedStorageContext()
    }
}
