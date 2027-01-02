package com.aistudio.guardianai.admin

import android.app.Application
import com.aistudio.guardianai.admin.data.AdminAuthRepository
import com.aistudio.guardianai.admin.data.AdminOperationsRepository
import com.aistudio.guardianai.admin.data.AdminSessionStore
import com.aistudio.guardianai.admin.data.remote.AdminApiService
import com.aistudio.guardianai.admin.push.AdminNotificationHelper
import com.aistudio.guardianai.admin.push.AdminPushManager
import com.aistudio.guardianai.admin.security.AdminKeyStore
import com.squareup.moshi.Moshi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.util.concurrent.TimeUnit

class AppContainer(application: Application) {
    private val app = application.applicationContext
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val moshi: Moshi = Moshi.Builder().build()

    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .apply {
            if (BuildConfig.DEBUG) {
                val logging = HttpLoggingInterceptor().apply {
                    level = HttpLoggingInterceptor.Level.BASIC
                }
                addInterceptor(logging)
            }
        }
        .build()

    private val api: AdminApiService = Retrofit.Builder()
        .baseUrl(normalizedBaseUrl())
        .client(okHttpClient)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(AdminApiService::class.java)

    val keyStore = AdminKeyStore(app)
    val sessionStore = AdminSessionStore(app, keyStore, moshi)
    val repository = AdminAuthRepository(api, sessionStore, moshi)
    val operations = AdminOperationsRepository(api, repository, sessionStore, moshi)
    val notificationHelper = AdminNotificationHelper(app)
    val pushManager = AdminPushManager(app, repository, sessionStore)

    fun onFcmTokenChanged(token: String) {
        applicationScope.launch {
            pushManager.handleNewToken(token)
        }
    }

    private fun normalizedBaseUrl(): String {
        val raw = BuildConfig.BACKEND_BASE_URL.trim()
        return if (raw.endsWith("/")) raw else "$raw/"
    }
}

class AdminApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.notificationHelper.ensureChannels()
    }
}
