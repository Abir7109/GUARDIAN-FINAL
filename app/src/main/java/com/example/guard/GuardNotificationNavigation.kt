package com.example.guard

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

object GuardNotificationNavigation {
    private val _openSignal = MutableStateFlow(0L)
    val openSignal: StateFlow<Long> = _openSignal.asStateFlow()

    fun requestOpenAdminInbox() {
        _openSignal.update { it + 1L }
    }

    fun consume() {
        _openSignal.value = 0L
    }
}
