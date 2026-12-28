package com.example.data.local

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.security.KeystoreCryptoManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(
    name = "guardian_prefs",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

data class UserSessionPrefs(
    val onboardingDone: Boolean = false,
    val isLoggedIn: Boolean = false,
    val offlineModeOnly: Boolean = false,
    val dbMigrationReloginRequired: Boolean = false,
    val language: String = "en", // en | bn
    val fullName: String = "Guardian User",
    val email: String = "",
    val accessToken: String = "",
    val refreshToken: String = "",
    val deviceBrand: String = "",
    val deviceModel: String = "",
    val deviceImeiEncrypted: String = "",
    val deviceImeiLast4: String = "",
    val consentLocation: Boolean = false,
    val consentLocationOwner: String = "",
    val consentLocationSynced: Boolean = true,
    val consentAi: Boolean = true,
    val notifySync: Boolean = true,
    val lastSyncMillis: Long = 0L,
) {
    val hasGuardLocationConsent: Boolean
        get() = isLoggedIn &&
            consentLocation &&
            consentLocationOwner.isNotBlank() &&
            consentLocationOwner.equals(email.trim(), ignoreCase = true)
}

internal fun shouldInvalidateLocationConsentSync(
    isLoggedIn: Boolean,
    consentLocation: Boolean,
    consentLocationOwner: String,
    email: String,
    consentLocationSynced: Boolean,
): Boolean {
    val normalizedEmail = email.trim()
    return isLoggedIn &&
        consentLocation &&
        consentLocationSynced &&
        normalizedEmail.isNotBlank() &&
        consentLocationOwner.trim().equals(normalizedEmail, ignoreCase = true)
}

class UserPreferencesRepository(private val context: Context) {
    private object Keys {
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val IS_LOGGED_IN = booleanPreferencesKey("is_logged_in")
        val OFFLINE_ONLY = booleanPreferencesKey("offline_mode_only")
        val DB_MIGRATION_RELOGIN_HANDLED = booleanPreferencesKey("db_migration_relogin_handled")
        val DB_MIGRATION_RELOGIN_REQUIRED = booleanPreferencesKey("db_migration_relogin_required")
        val CONSENT_SYNC_REPAIR_V1 = booleanPreferencesKey("consent_sync_repair_v1")
        val LANGUAGE = stringPreferencesKey("language")
        val FULL_NAME = stringPreferencesKey("full_name")
        val EMAIL = stringPreferencesKey("email")
        val ACCESS_TOKEN = stringPreferencesKey("access_token")
        val REFRESH_TOKEN = stringPreferencesKey("refresh_token")
        val DEVICE_BRAND = stringPreferencesKey("device_brand")
        val DEVICE_MODEL = stringPreferencesKey("device_model")
        val DEVICE_IMEI_ENC = stringPreferencesKey("device_imei_enc")
        val DEVICE_IMEI_LAST4 = stringPreferencesKey("device_imei_last4")
        val CONSENT_LOCATION = booleanPreferencesKey("consent_location")
        val CONSENT_LOCATION_OWNER = stringPreferencesKey("consent_location_owner")
        val CONSENT_LOCATION_SYNCED = booleanPreferencesKey("consent_location_synced")
        val CONSENT_AI = booleanPreferencesKey("consent_ai")
        val NOTIFY_SYNC = booleanPreferencesKey("notify_sync")
        val LAST_SYNC_MILLIS = longPreferencesKey("last_sync_millis")
    }

    val prefsFlow: Flow<UserSessionPrefs> = context.dataStore.data.map { p ->
        UserSessionPrefs(
            onboardingDone = p[Keys.ONBOARDING_DONE] ?: false,
            isLoggedIn = p[Keys.IS_LOGGED_IN] ?: false,
            offlineModeOnly = p[Keys.OFFLINE_ONLY] ?: false,
            dbMigrationReloginRequired = p[Keys.DB_MIGRATION_RELOGIN_REQUIRED] ?: false,
            language = p[Keys.LANGUAGE] ?: "en",
            fullName = p[Keys.FULL_NAME] ?: "Guardian User",
            email = p[Keys.EMAIL] ?: "",
            accessToken = KeystoreCryptoManager.decrypt(p[Keys.ACCESS_TOKEN] ?: ""),
            refreshToken = KeystoreCryptoManager.decrypt(p[Keys.REFRESH_TOKEN] ?: ""),
            deviceBrand = p[Keys.DEVICE_BRAND] ?: "",
            deviceModel = p[Keys.DEVICE_MODEL] ?: "",
            deviceImeiEncrypted = p[Keys.DEVICE_IMEI_ENC] ?: "",
            deviceImeiLast4 = p[Keys.DEVICE_IMEI_LAST4] ?: "",
            consentLocation = p[Keys.CONSENT_LOCATION] ?: false,
            consentLocationOwner = p[Keys.CONSENT_LOCATION_OWNER] ?: "",
            consentLocationSynced = p[Keys.CONSENT_LOCATION_SYNCED] ?: true,
            consentAi = p[Keys.CONSENT_AI] ?: true,
            notifySync = p[Keys.NOTIFY_SYNC] ?: true,
            lastSyncMillis = p[Keys.LAST_SYNC_MILLIS] ?: 0L,
        )
    }.catch { error ->
        Log.w("UserPreferences", "Unable to read preferences; using defaults", error)
        emit(UserSessionPrefs())
    }

    suspend fun completeOnboarding() {
        context.dataStore.edit { it[Keys.ONBOARDING_DONE] = true }
    }

    suspend fun setSession(
        fullName: String,
        email: String,
        accessToken: String,
        refreshToken: String,
        offlineOnly: Boolean,
    ) {
        val encryptedAccess = if (accessToken.isBlank()) "" else KeystoreCryptoManager.encrypt(accessToken)
        val encryptedRefresh = if (refreshToken.isBlank()) "" else KeystoreCryptoManager.encrypt(refreshToken)
        context.dataStore.edit {
            it[Keys.ONBOARDING_DONE] = true
            it[Keys.IS_LOGGED_IN] = true
            it[Keys.OFFLINE_ONLY] = offlineOnly
            if (!offlineOnly) it[Keys.DB_MIGRATION_RELOGIN_REQUIRED] = false
            it[Keys.FULL_NAME] = fullName
            it[Keys.EMAIL] = email
            it[Keys.ACCESS_TOKEN] = encryptedAccess
            it[Keys.REFRESH_TOKEN] = encryptedRefresh
        }
    }

    suspend fun updateTokens(accessToken: String, refreshToken: String) {
        val encryptedAccess = if (accessToken.isBlank()) "" else KeystoreCryptoManager.encrypt(accessToken)
        val encryptedRefresh = if (refreshToken.isBlank()) "" else KeystoreCryptoManager.encrypt(refreshToken)
        context.dataStore.edit {
            it[Keys.ACCESS_TOKEN] = encryptedAccess
            it[Keys.REFRESH_TOKEN] = encryptedRefresh
        }
    }

    suspend fun clearTokens() {
        context.dataStore.edit {
            it[Keys.ACCESS_TOKEN] = ""
            it[Keys.REFRESH_TOKEN] = ""
        }
    }

    suspend fun migrateLegacySecrets() {
        context.dataStore.edit { p ->
            for (key in listOf(Keys.ACCESS_TOKEN, Keys.REFRESH_TOKEN, Keys.DEVICE_IMEI_ENC)) {
                val stored = p[key].orEmpty()
                if (stored.isBlank() || stored.startsWith("KS:")) continue
                val plain = KeystoreCryptoManager.decrypt(stored)
                if (plain.isBlank()) continue
                val encrypted = runCatching { KeystoreCryptoManager.encrypt(plain) }.getOrNull() ?: continue
                p[key] = encrypted
            }
        }
    }

    suspend fun applyDatabaseMigrationReset(): Boolean {
        val snapshot = context.dataStore.data.first()
        if (snapshot[Keys.DB_MIGRATION_RELOGIN_HANDLED] == true) return false
        return clearSessionForMigration(markHandled = true)
    }

    suspend fun resetSessionForDatabaseMigration(): Boolean =
        clearSessionForMigration(markHandled = false)

    suspend fun repairLegacyLocationConsentSync(): Boolean {
        var invalidated = false
        context.dataStore.edit { p ->
            if (p[Keys.CONSENT_SYNC_REPAIR_V1] == true) return@edit
            p[Keys.CONSENT_SYNC_REPAIR_V1] = true
            if (shouldInvalidateLocationConsentSync(
                    isLoggedIn = p[Keys.IS_LOGGED_IN] == true,
                    consentLocation = p[Keys.CONSENT_LOCATION] == true,
                    consentLocationOwner = p[Keys.CONSENT_LOCATION_OWNER].orEmpty(),
                    email = p[Keys.EMAIL].orEmpty(),
                    consentLocationSynced = p[Keys.CONSENT_LOCATION_SYNCED] ?: true,
                )
            ) {
                p[Keys.CONSENT_LOCATION_SYNCED] = false
                invalidated = true
            }
        }
        return invalidated
    }

    private suspend fun clearSessionForMigration(markHandled: Boolean): Boolean {
        var hadSession = false
        context.dataStore.edit { p ->
            hadSession = p[Keys.IS_LOGGED_IN] == true ||
                p[Keys.OFFLINE_ONLY] == true ||
                !p[Keys.ACCESS_TOKEN].isNullOrBlank() ||
                !p[Keys.REFRESH_TOKEN].isNullOrBlank() ||
                !p[Keys.EMAIL].isNullOrBlank()
            if (markHandled) p[Keys.DB_MIGRATION_RELOGIN_HANDLED] = true
            if (hadSession) {
                p[Keys.IS_LOGGED_IN] = false
                p[Keys.OFFLINE_ONLY] = false
                p[Keys.ACCESS_TOKEN] = ""
                p[Keys.REFRESH_TOKEN] = ""
                p[Keys.DB_MIGRATION_RELOGIN_REQUIRED] = true
                p[Keys.CONSENT_LOCATION] = false
                p[Keys.CONSENT_LOCATION_OWNER] = ""
                p[Keys.CONSENT_LOCATION_SYNCED] = false
            }
        }
        return hadSession
    }

    suspend fun setLanguage(lang: String) {
        context.dataStore.edit { it[Keys.LANGUAGE] = lang }
    }

    suspend fun saveDeviceInfo(
        brand: String,
        model: String,
        imeiEncrypted: String,
        imeiLast4: String,
    ) {
        context.dataStore.edit {
            it[Keys.DEVICE_BRAND] = brand
            it[Keys.DEVICE_MODEL] = model
            it[Keys.DEVICE_IMEI_ENC] = imeiEncrypted
            it[Keys.DEVICE_IMEI_LAST4] = imeiLast4
        }
    }

    suspend fun updatePrivacy(locationConsent: Boolean, aiConsent: Boolean, notifySync: Boolean) {
        context.dataStore.edit {
            it[Keys.CONSENT_LOCATION] = locationConsent
            it[Keys.CONSENT_AI] = aiConsent
            it[Keys.NOTIFY_SYNC] = notifySync
        }
    }

    suspend fun setLocationConsentOwner(owner: String, synced: Boolean) {
        context.dataStore.edit {
            it[Keys.CONSENT_LOCATION_OWNER] = owner.trim()
            it[Keys.CONSENT_LOCATION_SYNCED] = synced
        }
    }

    suspend fun markLocationConsentSynced(synced: Boolean) {
        context.dataStore.edit { it[Keys.CONSENT_LOCATION_SYNCED] = synced }
    }

    suspend fun setLastSync(millis: Long) {
        context.dataStore.edit { it[Keys.LAST_SYNC_MILLIS] = millis }
    }

    suspend fun signOut() {
        context.dataStore.edit {
            it[Keys.IS_LOGGED_IN] = false
            it[Keys.OFFLINE_ONLY] = false
            it[Keys.ACCESS_TOKEN] = ""
            it[Keys.REFRESH_TOKEN] = ""
            it[Keys.DB_MIGRATION_RELOGIN_REQUIRED] = false
        }
    }
}
