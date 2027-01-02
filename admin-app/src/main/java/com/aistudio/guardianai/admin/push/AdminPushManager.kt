package com.aistudio.guardianai.admin.push

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.google.android.gms.tasks.Task
import com.aistudio.guardianai.admin.data.AdminApiException
import com.aistudio.guardianai.admin.data.AdminAuthRepository
import com.aistudio.guardianai.admin.data.AdminSessionStore
import com.aistudio.guardianai.admin.data.SessionExpiredException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

sealed interface PushSyncResult {
    data object Registered : PushSyncResult
    data object NotConfigured : PushSyncResult
    data object NotEnrolled : PushSyncResult
    data class Failed(val message: String) : PushSyncResult
}

class AdminPushManager(
    context: Context,
    private val repository: AdminAuthRepository,
    private val sessionStore: AdminSessionStore,
) {
    private val appContext = context.applicationContext

    fun firebaseConfigured(): Boolean =
        runCatching { FirebaseApp.getApps(appContext).isNotEmpty() }.getOrDefault(false)

    suspend fun syncRegistration(): PushSyncResult {
        val session = sessionStore.readSession() ?: return PushSyncResult.NotEnrolled
        val recordId = session.deviceRecordId ?: return PushSyncResult.NotEnrolled
        if (!firebaseConfigured()) return PushSyncResult.NotConfigured
        val token = try {
            FirebaseMessaging.getInstance().token.awaitString()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            return PushSyncResult.Failed("Firebase push is unavailable on this device.")
        }
        return register(recordId, token)
    }

    suspend fun handleNewToken(token: String) {
        val session = sessionStore.readSession() ?: return
        val recordId = session.deviceRecordId ?: return
        if (!firebaseConfigured()) return
        runCatching { register(recordId, token) }
    }

    private suspend fun register(recordId: String, token: String): PushSyncResult {
        return try {
            repository.registerPushToken(recordId, token)
            repository.markPushRegistered(recordId)
            PushSyncResult.Registered
        } catch (error: CancellationException) {
            throw error
        } catch (error: SessionExpiredException) {
            PushSyncResult.Failed(error.message ?: "Session expired.")
        } catch (error: AdminApiException) {
            PushSyncResult.Failed(error.message)
        } catch (_: Exception) {
            PushSyncResult.Failed("Push registration failed. Try again.")
        }
    }
}

private suspend fun Task<String>.awaitString(): String = suspendCancellableCoroutine { continuation ->
    addOnSuccessListener { value -> continuation.resume(value) }
    addOnFailureListener { error -> continuation.resumeWithException(error) }
    addOnCanceledListener { continuation.cancel() }
}
