package com.example

import android.app.Application
import android.util.Log
import com.example.data.local.GuardianDatabase
import com.example.data.local.UserPreferencesRepository
import com.example.data.repository.GuardianRepository
import com.example.guard.GuardController
import com.example.guard.GuardCoroutines
import com.example.guard.GuardPreferencesRepository
import com.example.guard.GuardRuntimeStore
import com.example.guard.GuardTelemetryWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

class GuardianApplication : Application() {
    private val appScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + GuardCoroutines.logHandler(TAG),
    )

    lateinit var database: GuardianDatabase
        private set
    lateinit var preferencesRepository: UserPreferencesRepository
        private set
    lateinit var repository: GuardianRepository
        private set
    lateinit var guardPreferencesRepository: GuardPreferencesRepository
        private set

    override fun onCreate() {
        super.onCreate()
        database = GuardianDatabase.getInstance(this)
        preferencesRepository = UserPreferencesRepository(this)
        repository = GuardianRepository(this, database, preferencesRepository)
        guardPreferencesRepository = GuardPreferencesRepository(this)
        runCatching { GuardRuntimeStore(this).hydrateRuntimeState() }
            .onFailure { Log.w(TAG, "Unable to hydrate guard runtime state", it) }
        appScope.launch {
            GuardTelemetryWorker.schedulePeriodic(this@GuardianApplication)
            GuardTelemetryWorker.enqueue(this@GuardianApplication)
        }
        appScope.launch {
            repository.ensureSeeded()
        }
        appScope.launch {
            preferencesRepository.migrateLegacySecrets()
        }
        appScope.launch {
            guardPreferencesRepository.settingsFlow.collect { settings ->
                GuardController.setArmed(settings.armed)
            }
        }
    }

    companion object {
        private const val TAG = "GuardianApplication"
    }
}
