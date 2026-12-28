package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.GuardianApplication
import com.example.data.local.ChatMessageEntity
import com.example.data.local.ChecklistItemEntity
import com.example.data.local.ContactShareLogEntity
import com.example.data.local.EmergencyResourceEntity
import com.example.data.local.IncidentEntity
import com.example.data.local.IncidentEventEntity
import com.example.data.local.IncidentEvidenceEntity
import com.example.data.local.SyncOutboxEntity
import com.example.data.local.TrustedContactEntity
import com.example.data.local.UserSessionPrefs
import com.example.data.remote.GuardianApiService
import com.example.data.remote.NotificationDto
import com.example.data.repository.EmergencyContactSaveResult
import com.example.domain.ExplainableAssessment
import com.example.domain.IncidentDossier
import com.example.domain.LocalActionPlan
import com.example.domain.PdfReportExporter
import com.example.guard.AdminInboxSeenStore
import com.example.guard.AdminNotificationDeleteStore
import com.example.guard.GuardActivityReporter
import com.example.guard.GuardCommandAckOutbox
import com.example.guard.GuardLocationConsent
import com.example.guard.GuardNotificationHelper
import com.example.guard.GuardPushTokenRegistrar
import com.example.guard.GuardTelemetryWorker
import com.example.security.KeystoreCryptoManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class GuardianMainUiState(
    val prefs: UserSessionPrefs = UserSessionPrefs(),
    val incidents: List<IncidentEntity> = emptyList(),
    val recentEvents: List<IncidentEventEntity> = emptyList(),
    val checklist: List<ChecklistItemEntity> = emptyList(),
    val contacts: List<TrustedContactEntity> = emptyList(),
    val shareLogs: List<ContactShareLogEntity> = emptyList(),
    val resources: List<EmergencyResourceEntity> = emptyList(),
    val outbox: List<SyncOutboxEntity> = emptyList(),
    val chatMessages: List<ChatMessageEntity> = emptyList(),
) {
    val activeIncident: IncidentEntity?
        get() = incidents.firstOrNull { it.status in setOf("active", "draft", "additional_info_requested", "submitted_for_review") }
            ?: incidents.firstOrNull()

    val completedChecklistCount: Int
        get() = checklist.count { it.isCompleted }

    val pendingSyncCount: Int
        get() = outbox.count { it.status != "synced" }
}

class GuardianViewModel(application: Application) : AndroidViewModel(application) {
    private val repo = (application as GuardianApplication).repository

    val uiState: StateFlow<GuardianMainUiState> = combine(
        repo.prefsFlow,
        repo.incidentsFlow,
        repo.recentEventsFlow,
        repo.checklistFlow,
        repo.contactsFlow,
    ) { prefs, incidents, events, checklist, contacts ->
        GuardianMainUiState(
            prefs = prefs,
            incidents = incidents,
            recentEvents = events,
            checklist = checklist,
            contacts = contacts,
        )
    }.combine(
        combine(
            repo.shareLogsFlow,
            repo.resourcesFlow,
            repo.outboxFlow,
            repo.chatMessagesFlow,
        ) { shares, resources, outbox, chat ->
            Quadruple(shares, resources, outbox, chat)
        }
    ) { base, extra ->
        base.copy(
            shareLogs = extra.first,
            resources = extra.second,
            outbox = extra.third,
            chatMessages = extra.fourth,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = GuardianMainUiState(),
    )

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val adminInboxStore = AdminInboxSeenStore(application)
    private val adminDeleteStore = AdminNotificationDeleteStore(application)
    private val _adminNotifications = MutableStateFlow<List<NotificationDto>>(emptyList())
    val adminNotifications: StateFlow<List<NotificationDto>> = _adminNotifications.asStateFlow()
    private val _adminInboxSeen = MutableStateFlow(adminInboxStore.seenIds())
    private val _adminInboxRefreshing = MutableStateFlow(false)
    val adminInboxRefreshing: StateFlow<Boolean> = _adminInboxRefreshing.asStateFlow()
    private val _adminInboxError = MutableStateFlow<String?>(null)
    val adminInboxError: StateFlow<String?> = _adminInboxError.asStateFlow()
    val adminUnreadIds: StateFlow<Set<String>> = combine(_adminNotifications, _adminInboxSeen) { notifications, seen ->
        notifications.filter { it.id !in seen }.map { it.id }.toSet()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())
    val adminUnreadCount: StateFlow<Int> = adminUnreadIds
        .map { it.size }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    private val _actionPlan = MutableStateFlow<LocalActionPlan?>(null)
    val actionPlan: StateFlow<LocalActionPlan?> = _actionPlan.asStateFlow()

    private val _actionPlanLoading = MutableStateFlow(false)
    val actionPlanLoading: StateFlow<Boolean> = _actionPlanLoading.asStateFlow()

    private val _incidentDossier = MutableStateFlow<IncidentDossier?>(null)
    val incidentDossier: StateFlow<IncidentDossier?> = _incidentDossier.asStateFlow()

    private val _incidentDossierLoading = MutableStateFlow(false)
    val incidentDossierLoading: StateFlow<Boolean> = _incidentDossierLoading.asStateFlow()

    fun clearBanner() {
        _statusBanner.value = null
    }

    fun showMessage(msg: String) {
        _statusBanner.value = msg
    }

    fun observeIncident(id: String): Flow<IncidentEntity?> = repo.observeIncident(id)
    fun observeEvents(id: String): Flow<List<IncidentEventEntity>> = repo.observeEvents(id)
    fun observeEvidence(id: String): Flow<List<IncidentEvidenceEntity>> = repo.observeEvidence(id)

    fun completeOnboarding() {
        viewModelScope.launch { repo.prefsRepo.completeOnboarding() }
    }

    fun refreshAdminNotifications() {
        if (_adminInboxRefreshing.value) return
        viewModelScope.launch {
            val token = repo.prefsFlow.first().accessToken
            if (token.isBlank()) return@launch
            _adminInboxRefreshing.value = true
            _adminInboxError.value = null
            val api = GuardianApiService.create(getApplication())
            val bearer = "Bearer $token"
            adminDeleteStore.pendingIds().forEach { pendingId ->
                val deleteResult = runCatching { api.deleteNotification(bearer, pendingId) }
                val response = deleteResult.getOrNull()
                if (response != null && (response.isSuccessful || response.code() == 404)) {
                    adminDeleteStore.markDeleted(pendingId)
                }
            }
            val result = runCatching {
                api.getNotifications(
                    bearer = bearer,
                    unreadOnly = false,
                    limit = 50,
                )
            }
            _adminInboxRefreshing.value = false
            result.onSuccess { response ->
                if (!response.isSuccessful) {
                    _adminInboxError.value = "Couldn't load admin messages."
                    return@onSuccess
                }
                val hiddenDeletes = adminDeleteStore.hiddenIds()
                val notifications = response.body()?.notifications.orEmpty()
                    .filter { it.kind.equals("admin", ignoreCase = true) }
                    .filterNot { it.id in hiddenDeletes }
                _adminNotifications.value = notifications
            }.onFailure {
                _adminInboxError.value = "Couldn't load admin messages."
            }
        }
    }

    fun deleteAdminNotification(notificationId: String) {
        val clean = notificationId.trim()
        if (clean.isEmpty()) return
        adminDeleteStore.add(clean)
        _adminNotifications.value = _adminNotifications.value.filterNot { it.id == clean }
        GuardNotificationHelper.cancelAdminNotification(getApplication(), clean)
        adminInboxStore.forget(listOf(clean))
        _adminInboxSeen.value = adminInboxStore.seenIds()
        viewModelScope.launch {
            val token = repo.prefsFlow.first().accessToken
            if (token.isBlank()) {
                _adminInboxError.value = "Delete saved; it will retry when you're signed in."
                return@launch
            }
            val result = runCatching {
                GuardianApiService.create(getApplication())
                    .deleteNotification("Bearer $token", clean)
            }
            val response = result.getOrNull()
            if (response != null && (response.isSuccessful || response.code() == 404)) {
                adminDeleteStore.markDeleted(clean)
            } else {
                _adminInboxError.value = "Delete queued and will retry on refresh."
            }
        }
    }

    fun markAdminInboxSeen() {
        val notifications = _adminNotifications.value
        if (notifications.isEmpty()) return
        adminInboxStore.markSeen(notifications.map { it.id })
        _adminInboxSeen.value = adminInboxStore.seenIds()
        val unread = notifications.filter { !it.isRead }
        if (unread.isEmpty()) return
        viewModelScope.launch {
            val token = repo.prefsFlow.first().accessToken
            if (token.isBlank()) return@launch
            val api = GuardianApiService.create(getApplication())
            unread.forEach { notification ->
                runCatching { api.markNotificationRead("Bearer $token", notification.id) }
            }
        }
    }

    fun login(email: String, password: String) {
        viewModelScope.launch {
            _statusBanner.value = null
            _isBusy.value = true
            val language = repo.prefsFlow.first().language
            val res = repo.loginRemoteOrError(email, password, language)
            _isBusy.value = false
            res.onSuccess {
                GuardTelemetryWorker.enqueue(getApplication())
                GuardPushTokenRegistrar.register(getApplication())
                GuardActivityReporter.record(getApplication(), eventType = "login")
                refreshAdminNotifications()
            }.onFailure { _statusBanner.value = it.message }
        }
    }

    fun register(name: String, email: String, password: String, phone: String?, lang: String) {
        viewModelScope.launch {
            _statusBanner.value = null
            _isBusy.value = true
            val res = repo.registerRemote(name, email, password, phone, lang)
            _isBusy.value = false
            res.onSuccess {
                GuardTelemetryWorker.enqueue(getApplication())
                GuardPushTokenRegistrar.register(getApplication())
                GuardActivityReporter.record(getApplication(), eventType = "login")
                _statusBanner.value = it
                refreshAdminNotifications()
            }.onFailure { _statusBanner.value = it.message }
        }
    }

    fun enterOfflineMode(name: String) {
        viewModelScope.launch {
            _statusBanner.value = null
            repo.activateOfflineWorkspace(name)
        }
    }

    fun toggleLanguage(lang: String) {
        viewModelScope.launch { repo.prefsRepo.setLanguage(lang) }
    }

    fun saveDeviceVault(brand: String, model: String, rawImei: String) {
        viewModelScope.launch {
            val clean = rawImei.filter { it.isDigit() }
            if (clean.isNotBlank() && !KeystoreCryptoManager.isValidLuhnImei(clean)) {
                _statusBanner.value = "Warning: IMEI did not pass 15-digit Luhn checksum — saved anyway, please double check."
            } else {
                _statusBanner.value = "Device & encrypted IMEI saved in local Keystore vault."
            }
            val enc = if (clean.isNotBlank()) {
                runCatching { KeystoreCryptoManager.encrypt(clean) }.getOrElse {
                    _statusBanner.value = "Secure storage unavailable — IMEI was not saved."
                    ""
                }
            } else {
                ""
            }
            repo.prefsRepo.saveDeviceInfo(brand.trim(), model.trim(), enc, clean.takeLast(4))
        }
    }

    fun decryptImei(encrypted: String): String = KeystoreCryptoManager.decrypt(encrypted)

    fun loadActionPlan(incident: IncidentEntity?) {
        viewModelScope.launch {
            _actionPlanLoading.value = true
            _actionPlan.value = null
            _actionPlan.value = repo.getActionPlan(incident, uiState.value.prefs.language)
            _actionPlanLoading.value = false
        }
    }

    fun loadIncidentDossier(incident: IncidentEntity, query: String? = null) {
        viewModelScope.launch {
            _incidentDossierLoading.value = true
            _incidentDossier.value = null
            try {
                _incidentDossier.value = repo.getIncidentDossier(
                    incident = incident,
                    language = uiState.value.prefs.language,
                    query = query,
                )
            } finally {
                _incidentDossierLoading.value = false
            }
        }
    }

    fun clearIncidentDossier() {
        _incidentDossier.value = null
    }

    fun decryptContactPhone(encrypted: String): String = KeystoreCryptoManager.decrypt(encrypted)

    fun addObservation(incidentId: String, note: String) {
        if (note.isBlank()) return
        viewModelScope.launch {
            repo.addTimelineObservation(incidentId, note)
            _statusBanner.value = "Timeline observation recorded."
        }
    }

    fun transitionIncident(incidentId: String, nextStatus: String) {
        viewModelScope.launch {
            repo.transitionIncidentStatus(incidentId, nextStatus)
            _statusBanner.value = "Incident status updated to $nextStatus."
        }
    }

    fun updateIncident(
        incidentId: String,
        description: String,
        locationLabel: String,
        brand: String,
        model: String,
        imei: String?,
    ) {
        viewModelScope.launch {
            repo.updateIncidentDetails(incidentId, description, locationLabel, brand, model, imei)
            _statusBanner.value = "Incident updated and queued for sync."
        }
    }

    fun createIncident(
        category: String,
        title: String,
        description: String,
        deviceBrand: String,
        deviceModel: String,
        rawImei: String,
        locationLabel: String,
        onResult: (String?) -> Unit = {},
    ) {
        viewModelScope.launch {
            val bn = uiState.value.prefs.language == "bn"
            val id = runCatching {
                repo.createIncidentOfflineFirst(
                    category = category,
                    title = title,
                    description = description,
                    deviceBrand = deviceBrand,
                    deviceModel = deviceModel,
                    rawImei = rawImei,
                    locationLabel = locationLabel,
                    latitude = null,
                    longitude = null,
                    accuracy = null,
                    locationConsent = false,
                )
            }.getOrElse { error ->
                _statusBanner.value = if (bn) {
                    "ঘটনা সংরক্ষণ করা যায়নি: ${error.message ?: "অজানা ত্রুটি"}"
                } else {
                    "Could not save incident: ${error.message ?: "unknown error"}"
                }
                null
            }
            if (id != null) {
                _statusBanner.value = if (bn) {
                    "ঘটনা সংরক্ষিত হয়েছে এবং সিঙ্কের জন্য অপেক্ষমাণ।"
                } else {
                    "Incident saved and queued for sync."
                }
            }
            onResult(id)
        }
    }

    fun attachEvidence(incidentId: String, uriString: String, displayName: String) {
        viewModelScope.launch {
            repo.attachEvidenceUri(incidentId, uriString, displayName, "Attached via Photo Picker")
            _statusBanner.value = "Evidence attached to incident timeline."
        }
    }

    fun toggleChecklist(item: ChecklistItemEntity) {
        viewModelScope.launch { repo.toggleChecklistItem(item) }
    }

    fun updateChecklistNotes(item: ChecklistItemEntity, notes: String) {
        viewModelScope.launch { repo.updateChecklistNotes(item, notes) }
    }

    fun addTrustedContact(name: String, relation: String, phone: String, consent: Boolean = true) {
        if (name.isBlank() || phone.isBlank()) return
        viewModelScope.launch {
            try {
                _statusBanner.value = repo.addTrustedContact(name, relation, phone, consent)
            } catch (e: KeystoreCryptoManager.SecureStorageException) {
                _statusBanner.value = e.message ?: "Secure storage unavailable — contact was not saved."
            }
        }
    }

    fun savePrimaryEmergencyContact(
        name: String,
        relation: String,
        phone: String,
        preferredLanguage: String,
        consent: Boolean,
        existing: TrustedContactEntity?,
        onSaved: (EmergencyContactSaveResult) -> Unit = {},
    ) {
        viewModelScope.launch {
            val result = repo.savePrimaryEmergencyContact(
                name = name,
                relation = relation,
                rawPhone = phone,
                preferredLanguage = preferredLanguage,
                consent = consent,
                existing = existing,
            )
            _statusBanner.value = result.message
            onSaved(result)
        }
    }

    fun retryEmergencyContactSync() {
        viewModelScope.launch {
            val synced = repo.retryPendingEmergencyContactSync()
            _statusBanner.value = if (synced > 0) {
                "Emergency contact sync completed."
            } else {
                "No emergency-contact changes were ready to sync."
            }
        }
    }

    fun deleteTrustedContact(id: String) {
        viewModelScope.launch { _statusBanner.value = repo.deleteTrustedContact(id) }
    }

    fun shareIncidentWithContact(incidentId: String, contact: TrustedContactEntity, includeLoc: Boolean) {
        viewModelScope.launch {
            repo.logContactShare(incidentId, contact, includeLoc)
            _statusBanner.value = "Consent-confirmed alert logged for ${contact.name}."
        }
    }

    fun revokeShare(shareId: String) {
        viewModelScope.launch {
            repo.revokeContactShare(shareId)
            _statusBanner.value = "Contact sharing access revoked."
        }
    }

    fun askAssistant(query: String) {
        if (query.isBlank()) return
        viewModelScope.launch {
            _isBusy.value = true
            val state = uiState.value
            repo.askAssistant(query.trim(), state.prefs.language, state.activeIncident)
            _isBusy.value = false
        }
    }

    fun clearChat() {
        viewModelScope.launch { repo.clearChatHistory() }
    }

    fun computeAssessment(incident: IncidentEntity, eventCount: Int): ExplainableAssessment {
        val s = uiState.value
        return repo.localEngine.assessIncident(
            incident = incident,
            checklist = s.checklist,
            eventCount = eventCount,
            bn = s.prefs.language == "bn",
        )
    }

    fun generateReportDraft(incident: IncidentEntity) {
        viewModelScope.launch {
            _isBusy.value = true
            repo.generateReportDraft(incident, uiState.value.prefs.language)
            _isBusy.value = false
            _statusBanner.value = "Report draft updated (verify before using for Online GD)."
        }
    }

    fun exportAndSharePdf(incident: IncidentEntity) {
        val ctx = getApplication<Application>()
        val draft = incident.reportDraftText ?: repo.localEngine.buildReportDraft(
            incident,
            uiState.value.checklist,
            uiState.value.prefs.language == "bn",
        )
        val file = PdfReportExporter.exportDraftPdf(ctx, incident.id, draft)
        PdfReportExporter.sharePdf(ctx, file)
    }

    fun triggerSyncNow() {
        viewModelScope.launch {
            _statusBanner.value = repo.triggerManualSyncNow()
        }
    }

    fun updatePrivacyPrefs(locationConsent: Boolean, aiConsent: Boolean, notifySync: Boolean) {
        viewModelScope.launch {
            val ok = GuardLocationConsent.updatePrivacy(
                getApplication(),
                locationConsent,
                aiConsent,
                notifySync,
            )
            if (!ok) {
                _statusBanner.value = if (!locationConsent) {
                    "Disarm Guard before withdrawing location-sharing consent."
                } else {
                    "Sign in before granting location-sharing consent."
                }
            }
        }
    }

    fun signOut() {
        viewModelScope.launch {
            GuardActivityReporter.record(getApplication(), eventType = "logout")
            runCatching { GuardActivityReporter.flushPending(getApplication()) }
            runCatching { GuardPushTokenRegistrar.unregister(getApplication()) }
            GuardCommandAckOutbox(getApplication()).clear()
            GuardActivityReporter.clear(getApplication())
            adminInboxStore.clear()
            _adminInboxSeen.value = emptySet()
            _adminNotifications.value = emptyList()
            _adminInboxError.value = null
            repo.prefsRepo.signOut()
        }
    }
}

private data class Quadruple<A, B, C, D>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D,
)
