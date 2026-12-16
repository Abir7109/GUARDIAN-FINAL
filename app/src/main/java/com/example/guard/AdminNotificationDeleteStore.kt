package com.example.guard

import android.content.Context

class AdminNotificationDeleteStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun pendingIds(): Set<String> = readIds(KEY_PENDING)

    fun deletedIds(): Set<String> = readIds(KEY_DELETED)

    fun hiddenIds(): Set<String> = pendingIds() + deletedIds()

    @Synchronized
    fun add(notificationId: String) {
        if (notificationId.isBlank()) return
        val merged = LinkedHashSet(pendingIds())
        merged.add(notificationId)
        writeIds(KEY_PENDING, merged, MAX_PENDING)
    }

    @Synchronized
    fun remove(notificationId: String) {
        if (notificationId.isBlank()) return
        val remaining = pendingIds().filterNot { it == notificationId }
        prefs.edit().putString(KEY_PENDING, remaining.joinToString("\n")).apply()
    }

    @Synchronized
    fun markDeleted(notificationId: String) {
        if (notificationId.isBlank()) return
        val pending = pendingIds().filterNot { it == notificationId }
        val deleted = LinkedHashSet(deletedIds()).apply { add(notificationId) }
        prefs.edit()
            .putString(KEY_PENDING, trim(pending, MAX_PENDING).joinToString("\n"))
            .putString(KEY_DELETED, trim(deleted, MAX_DELETED).joinToString("\n"))
            .apply()
    }

    @Synchronized
    fun clear() {
        prefs.edit().remove(KEY_PENDING).remove(KEY_DELETED).apply()
    }

    private fun readIds(key: String): Set<String> =
        prefs.getString(key, "")
            .orEmpty()
            .split('\n')
            .filter { it.isNotBlank() }
            .toSet()

    private fun writeIds(key: String, ids: Collection<String>, max: Int) {
        prefs.edit().putString(key, trim(ids, max).joinToString("\n")).apply()
    }

    private fun trim(ids: Collection<String>, max: Int): List<String> {
        val ordered = LinkedHashSet(ids)
        while (ordered.size > max) {
            ordered.remove(ordered.first())
        }
        return ordered.toList()
    }

    private companion object {
        const val PREFS = "guard_admin_notification_deletes"
        const val KEY_PENDING = "pending_ids"
        const val KEY_DELETED = "deleted_ids"
        const val MAX_PENDING = 200
        const val MAX_DELETED = 200
    }
}
