package com.aistudio.guardianai.admin.ui

import com.aistudio.guardianai.admin.data.remote.AdminGuardDeviceDto
import com.aistudio.guardianai.admin.data.remote.AdminIncidentDto
import com.aistudio.guardianai.admin.data.remote.AdminUserDetailDto
import com.aistudio.guardianai.admin.data.remote.AdminUserDto
import com.aistudio.guardianai.admin.data.remote.AdminUserUsageDto
import com.aistudio.guardianai.admin.data.remote.DashboardResponseDto
import com.aistudio.guardianai.admin.data.remote.GuardCommandDto
import com.aistudio.guardianai.admin.data.remote.GuardCommandReceiptDto
import com.aistudio.guardianai.admin.data.remote.GuardEventDto
import com.aistudio.guardianai.admin.data.remote.IncidentDetailDto
import com.aistudio.guardianai.admin.data.remote.LiveMapResponseDto
import com.aistudio.guardianai.admin.data.remote.SessionInfo
import com.aistudio.guardianai.admin.data.remote.UserLoginHistoryDto

data class OperationsUiState(
    val dashboard: DashboardResponseDto? = null,
    val dashboardLoading: Boolean = false,
    val dashboardError: String? = null,
    val guardDevices: List<AdminGuardDeviceDto> = emptyList(),
    val guardLoading: Boolean = false,
    val guardError: String? = null,
    val guardLoaded: Boolean = false,
    val liveMap: LiveMapResponseDto? = null,
    val liveMapLoading: Boolean = false,
    val liveMapError: String? = null,
    val deviceEvents: List<GuardEventDto> = emptyList(),
    val deviceCommands: List<GuardCommandDto> = emptyList(),
    val deviceDetailDeviceId: String? = null,
    val deviceDetailLoading: Boolean = false,
    val deviceDetailError: String? = null,
    val commandSubmitting: Boolean = false,
    val commandError: String? = null,
    val commandReceipt: GuardCommandReceiptDto? = null,
    val commandReceiptDeviceLabel: String? = null,
    val cancellingCommandId: String? = null,
    val users: List<AdminUserDto> = emptyList(),
    val usersLoading: Boolean = false,
    val usersError: String? = null,
    val usersLoaded: Boolean = false,
    val usersIncludeDeleted: Boolean = false,
    val userDetail: AdminUserDetailDto? = null,
    val userUsage: AdminUserUsageDto? = null,
    val userSessions: List<SessionInfo> = emptyList(),
    val userLoginHistory: List<UserLoginHistoryDto> = emptyList(),
    val userDetailUserId: String? = null,
    val userDetailLoading: Boolean = false,
    val userDetailError: String? = null,
    val userActionBusy: Boolean = false,
    val userActionError: String? = null,
    val userActionMessage: String? = null,
    val incidents: List<AdminIncidentDto> = emptyList(),
    val incidentsLoading: Boolean = false,
    val incidentsError: String? = null,
    val incidentsLoaded: Boolean = false,
    val incidentsStatusFilter: String? = null,
    val incidentDetail: IncidentDetailDto? = null,
    val incidentDetailId: String? = null,
    val incidentDetailLoading: Boolean = false,
    val incidentDetailError: String? = null,
    val incidentReviewBusy: Boolean = false,
    val incidentReviewError: String? = null,
    val incidentReviewMessage: String? = null,
)
