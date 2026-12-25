package app.toprep.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import app.toprep.core.auth.LastSignedInUserStore
import app.toprep.domain.model.RepStyle
import app.toprep.domain.sync.AggregateKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.util.UUID

data class AppSettings(
    val defaultRepStyle: RepStyle = RepStyle.HYPERTROPHY,
    val watermarks: Map<AggregateKind, Instant> = emptyMap(),
    val onboardingCompleted: Boolean = false,
)

class SettingsRepository(
    private val dataStore: DataStore<Preferences>,
    private val newDeviceId: () -> String = { UUID.randomUUID().toString() },
) : LastSignedInUserStore {
    val settings: Flow<AppSettings> =
        dataStore.data.map { preferences ->
            AppSettings(
                defaultRepStyle = parseRepStyle(preferences[Keys.DEFAULT_REP_STYLE]),
                watermarks = parseWatermarks(preferences),
                onboardingCompleted = preferences[Keys.ONBOARDING_COMPLETED] ?: false,
            )
        }

    suspend fun deviceId(): String {
        val preferences =
            dataStore.edit { current ->
                if (current[Keys.DEVICE_ID] == null) {
                    current[Keys.DEVICE_ID] = newDeviceId()
                }
            }
        return requireNotNull(preferences[Keys.DEVICE_ID]) {
            "deviceId missing after writing settings"
        }
    }

    suspend fun defaultRepStyle(): RepStyle = settings.first().defaultRepStyle

    suspend fun setDefaultRepStyle(style: RepStyle) {
        dataStore.edit { preferences ->
            preferences[Keys.DEFAULT_REP_STYLE] = style.name
        }
    }

    suspend fun onboardingCompleted(): Boolean = settings.first().onboardingCompleted

    suspend fun setOnboardingCompleted(completed: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.ONBOARDING_COMPLETED] = completed
        }
    }

    suspend fun completeOnboarding(style: RepStyle) {
        dataStore.edit { preferences ->
            preferences[Keys.DEFAULT_REP_STYLE] = style.name
            preferences[Keys.ONBOARDING_COMPLETED] = true
        }
    }

    suspend fun watermark(kind: AggregateKind): Instant? = watermarks()[kind]

    suspend fun setWatermark(
        kind: AggregateKind,
        watermark: Instant,
    ) {
        dataStore.edit { preferences ->
            preferences[Keys.watermark(kind)] = watermark.toEpochMilli()
        }
    }

    suspend fun clearWatermark(kind: AggregateKind) {
        dataStore.edit { preferences ->
            preferences.remove(Keys.watermark(kind))
        }
    }

    suspend fun watermarks(): Map<AggregateKind, Instant> = settings.first().watermarks

    override suspend fun lastSignedInUserId(): String? = dataStore.data
        .map { preferences -> preferences[Keys.LAST_SIGNED_IN_USER_ID] }
        .first()

    override suspend fun setLastSignedInUserId(userId: String) {
        dataStore.edit { preferences ->
            preferences[Keys.LAST_SIGNED_IN_USER_ID] = userId
        }
    }

    /** Clears user-scoped settings while preserving device-scoped values (device id, last user). */
    suspend fun resetUserSettings() {
        dataStore.edit { preferences ->
            preferences.remove(Keys.DEFAULT_REP_STYLE)
            preferences.remove(Keys.ONBOARDING_COMPLETED)
            preferences.remove(Keys.USER_SETTINGS_RESET_PENDING)
            AggregateKind.entries.forEach { kind ->
                preferences.remove(Keys.watermark(kind))
            }
        }
    }

    suspend fun userSettingsResetPending(): Boolean = dataStore.data
        .map { preferences -> preferences[Keys.USER_SETTINGS_RESET_PENDING] ?: false }
        .first()

    suspend fun markUserSettingsResetPending() {
        dataStore.edit { preferences ->
            preferences[Keys.USER_SETTINGS_RESET_PENDING] = true
        }
    }

    suspend fun clearUserSettingsResetPending() {
        dataStore.edit { preferences ->
            preferences.remove(Keys.USER_SETTINGS_RESET_PENDING)
        }
    }

    private fun parseRepStyle(stored: String?): RepStyle =
        RepStyle.entries.firstOrNull { style -> style.name == stored } ?: RepStyle.HYPERTROPHY

    private fun parseWatermarks(preferences: Preferences): Map<AggregateKind, Instant> = AggregateKind.entries
        .mapNotNull { kind ->
            preferences[Keys.watermark(kind)]?.let { millis -> kind to Instant.ofEpochMilli(millis) }
        }.toMap()

    private object Keys {
        val DEVICE_ID = stringPreferencesKey("device_id")
        val LAST_SIGNED_IN_USER_ID = stringPreferencesKey("last_signed_in_user_id")
        val DEFAULT_REP_STYLE = stringPreferencesKey("default_rep_style")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val USER_SETTINGS_RESET_PENDING = booleanPreferencesKey("user_settings_reset_pending")

        fun watermark(kind: AggregateKind) = longPreferencesKey("sync_watermark_${kind.wireName}")
    }
}
