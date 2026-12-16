package com.example.guard

import android.content.Context

class AdminNotificationDeleteStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun pendingIds(): Set<String> =
        prefs.getString(KEY_PENDING, "")
            .orEmpty()
            .split('\n')
            .filter { it.isNotBlank() }
            .toSet()

    fun add(notificationId: String) {
        if (notificationId.isBlank()) return
        val merged = LinkedHashSet(pendingIds())
        merged.add(notificationId)
        while (merged.size > MAX_PENDING) {
            merged.remove(merged.first())
        }
        prefs.edit().putString(KEY_PENDING, merged.joinToString("\n")).apply()
    }

    fun remove(notificationId: String) {
        if (notificationId.isBlank()) return
        val remaining = pendingIds().filterNot { it == notificationId }
        prefs.edit().putString(KEY_PENDING, remaining.joinToString("\n")).apply()
    }

    private companion object {
        const val PREFS = "guard_admin_notification_deletes"
        const val KEY_PENDING = "pending_ids"
        const val MAX_PENDING = 200
    }
}
