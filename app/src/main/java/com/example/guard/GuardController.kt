package com.example.guard

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

object GuardController {
    data class RuntimeState(
        val armed: Boolean = false,
        val protectionRunning: Boolean = false,
        val sirenActive: Boolean = false,
        val alarmActive: Boolean = false,
        val lockdownActive: Boolean = false,
    )

    private val _state = MutableStateFlow(RuntimeState())
    val state: StateFlow<RuntimeState> = _state.asStateFlow()

    val value: RuntimeState
        get() = _state.value

    fun setArmed(armed: Boolean) {
        _state.update { it.copy(armed = armed) }
    }

    fun setProtectionRunning(running: Boolean) {
        _state.update { it.copy(protectionRunning = running) }
    }

    fun setSirenActive(active: Boolean) {
        _state.update { it.copy(sirenActive = active) }
    }

    fun setAlarmActive(active: Boolean) {
        _state.update { it.copy(alarmActive = active) }
    }

    fun setLockdownActive(active: Boolean) {
        _state.update { it.copy(lockdownActive = active) }
    }

    fun resetAlarm() {
        _state.update { it.copy(sirenActive = false, alarmActive = false, lockdownActive = false) }
    }
}
