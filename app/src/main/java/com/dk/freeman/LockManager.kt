package com.dk.freeman

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.concurrent.TimeUnit

val Context.dataStore by preferencesDataStore(name = "settings")

class LockManager(private val context: Context) {

    companion object {
        private val IS_LOCKED = booleanPreferencesKey("is_locked")
        private val LOCK_START_TIME = longPreferencesKey("lock_start_time")
        private val SERVICE_HEARTBEAT_TIME = longPreferencesKey("service_heartbeat_time")
        private const val LOCK_DURATION_DAYS = 60L
        private const val SERVICE_STALE_AFTER_MILLIS = 2 * 60 * 1000L
        const val SERVICE_STATUS_PREFS = "service_status"
        const val SERVICE_HEARTBEAT_PREF = "service_heartbeat_time"
    }

    val isLocked: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[IS_LOCKED] ?: false
        }

    val lockStartTime: Flow<Long> = context.dataStore.data
        .map { preferences ->
            preferences[LOCK_START_TIME] ?: 0L
        }

    val serviceHeartbeatTime: Flow<Long> = context.dataStore.data
        .map { preferences ->
            preferences[SERVICE_HEARTBEAT_TIME] ?: 0L
        }

    suspend fun setLocked(locked: Boolean) {
        val lockStartTime = if (locked) System.currentTimeMillis() else 0L
        context.dataStore.edit { preferences ->
            preferences[IS_LOCKED] = locked
            if (locked) {
                preferences[LOCK_START_TIME] = lockStartTime
            } else {
                preferences[LOCK_START_TIME] = 0L
            }
        }
        BootLockState.set(context, locked, lockStartTime)
    }

    suspend fun getRemainingTime(): Long {
        val startTime = lockStartTime.first()
        
        if (startTime == 0L) return 0L

        val elapsedTime = System.currentTimeMillis() - startTime
        val totalDurationMillis = TimeUnit.DAYS.toMillis(LOCK_DURATION_DAYS)
        val remaining = totalDurationMillis - elapsedTime
        return if (remaining > 0) remaining else 0L
    }

    suspend fun markServiceHeartbeat() {
        context.getSharedPreferences(SERVICE_STATUS_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putLong(SERVICE_HEARTBEAT_PREF, System.currentTimeMillis())
            .apply()

        context.dataStore.edit { preferences ->
            preferences[SERVICE_HEARTBEAT_TIME] = System.currentTimeMillis()
        }
    }

    suspend fun isServiceHeartbeatFresh(): Boolean {
        val heartbeatTime = serviceHeartbeatTime.first()
        if (heartbeatTime == 0L) return false

        return System.currentTimeMillis() - heartbeatTime <= SERVICE_STALE_AFTER_MILLIS
    }

    fun isServiceHeartbeatFreshSync(): Boolean {
        val heartbeatTime = context
            .getSharedPreferences(SERVICE_STATUS_PREFS, Context.MODE_PRIVATE)
            .getLong(SERVICE_HEARTBEAT_PREF, 0L)
        if (heartbeatTime == 0L) return false

        return System.currentTimeMillis() - heartbeatTime <= SERVICE_STALE_AFTER_MILLIS
    }
    
    // Helper to check if the lock period has expired and auto-unlock if needed
    suspend fun checkAndUnlockIfExpired() {
        if (getRemainingTime() == 0L) {
             context.dataStore.edit { preferences ->
                if (preferences[IS_LOCKED] == true) {
                     preferences[IS_LOCKED] = false
                     preferences[LOCK_START_TIME] = 0L
                     BootLockState.set(context, locked = false, lockStartTime = 0L)
                }
            }
        }
    }

    suspend fun syncBootLockState() {
        val locked = isLocked.first()
        val startTime = lockStartTime.first()
        BootLockState.set(context, locked, startTime)
    }
}
