package com.aistudio.guardianai.admin.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.aistudio.guardianai.admin.security.AdminKeyStore
import com.squareup.moshi.Moshi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

private val Context.adminSecureDataStore by preferencesDataStore(name = "admin_secure_session")

class AdminSessionStore(
    context: Context,
    private val keyStore: AdminKeyStore,
    private val moshi: Moshi,
) {
    private val appContext = context.applicationContext
    private val deviceIdMutex = Mutex()
    private val sessionAdapter = moshi.adapter(AdminSession::class.java)

    suspend fun getOrCreateDeviceId(): String {
        val existing = appContext.adminSecureDataStore.data.first()[DEVICE_ID_KEY]
        if (!existing.isNullOrBlank()) return existing
        return deviceIdMutex.withLock {
            val latest = appContext.adminSecureDataStore.data.first()[DEVICE_ID_KEY]
            if (!latest.isNullOrBlank()) return@withLock latest
            val generated = "and-${UUID.randomUUID()}"
            appContext.adminSecureDataStore.edit { prefs ->
                prefs[DEVICE_ID_KEY] = generated
            }
            generated
        }
    }

    suspend fun readSession(): AdminSession? {
        val sealed = appContext.adminSecureDataStore.data.first()[SESSION_KEY] ?: return null
        val plaintext = keyStore.open(sealed) ?: return null
        val session = runCatching { sessionAdapter.fromJson(plaintext) }.getOrNull()
        if (session == null) {
            clearSession()
        }
        return session
    }

    suspend fun saveSession(session: AdminSession) {
        val json = sessionAdapter.toJson(session)
        val sealed = keyStore.seal(json)
        appContext.adminSecureDataStore.edit { prefs ->
            prefs[SESSION_KEY] = sealed
        }
    }

    suspend fun clearSession() {
        appContext.adminSecureDataStore.edit { prefs ->
            prefs.remove(SESSION_KEY)
        }
    }

    companion object {
        private val SESSION_KEY = stringPreferencesKey("session_cipher")
        private val DEVICE_ID_KEY = stringPreferencesKey("device_id")
    }
}
