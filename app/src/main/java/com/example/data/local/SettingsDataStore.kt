package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.bodyOsDataStore: DataStore<Preferences> by preferencesDataStore(name = "bodyos_prefs")

class SettingsDataStore(private val context: Context) {

    private object Keys {
        val ACTIVE_WORKOUT_SESSION_ID = stringPreferencesKey("active_workout_session_id")
        val SEED_INITIALIZED = booleanPreferencesKey("seed_initialized")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val REST_TIMER_END_EPOCH_MS = stringPreferencesKey("rest_timer_end_epoch_ms")
    }

    val activeWorkoutSessionId: Flow<String?> = context.bodyOsDataStore.data.map { prefs ->
        prefs[Keys.ACTIVE_WORKOUT_SESSION_ID]?.takeIf { it.isNotBlank() }
    }

    val onboardingCompleted: Flow<Boolean> = context.bodyOsDataStore.data.map { prefs ->
        prefs[Keys.ONBOARDING_COMPLETED] ?: false
    }

    val isSeedInitialized: Flow<Boolean> = context.bodyOsDataStore.data.map { prefs ->
        prefs[Keys.SEED_INITIALIZED] ?: false
    }

    val restTimerEndEpochMs: Flow<Long?> = context.bodyOsDataStore.data.map { prefs ->
        prefs[Keys.REST_TIMER_END_EPOCH_MS]?.toLongOrNull()
    }

    suspend fun setActiveWorkoutSessionId(sessionId: String?) {
        context.bodyOsDataStore.edit { prefs ->
            if (sessionId.isNullOrBlank()) {
                prefs.remove(Keys.ACTIVE_WORKOUT_SESSION_ID)
            } else {
                prefs[Keys.ACTIVE_WORKOUT_SESSION_ID] = sessionId
            }
        }
    }

    suspend fun setRestTimerEndEpochMs(epochMs: Long?) {
        context.bodyOsDataStore.edit { prefs ->
            if (epochMs == null || epochMs <= 0L) {
                prefs.remove(Keys.REST_TIMER_END_EPOCH_MS)
            } else {
                prefs[Keys.REST_TIMER_END_EPOCH_MS] = epochMs.toString()
            }
        }
    }

    suspend fun markSeedInitialized() {
        context.bodyOsDataStore.edit { prefs ->
            prefs[Keys.SEED_INITIALIZED] = true
        }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.bodyOsDataStore.edit { prefs ->
            prefs[Keys.ONBOARDING_COMPLETED] = completed
        }
    }
}
