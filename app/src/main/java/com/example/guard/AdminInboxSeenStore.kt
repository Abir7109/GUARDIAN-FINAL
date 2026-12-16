package com.example.guard

import android.content.Context

class AdminInboxSeenStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun seenIds(): Set<String> =
        prefs.getString(KEY_SEEN, "")
            .orEmpty()
            .split('\n')
            .filter { it.isNotBlank() }
            .toSet()

    fun markSeen(ids: Collection<String>) {
        val validIds = ids.filter { it.isNotBlank() }
        if (validIds.isEmpty()) return
        val merged = LinkedHashSet(seenIds())
        validIds.forEach { merged.add(it) }
        while (merged.size > MAX_SEEN_IDS) {
            merged.remove(merged.first())
        }
        prefs.edit().putString(KEY_SEEN, merged.joinToString("\n")).apply()
    }

    fun forget(ids: Collection<String>) {
        val removeIds = ids.filter { it.isNotBlank() }.toSet()
        if (removeIds.isEmpty()) return
        val remaining = seenIds().filterNot { it in removeIds }
        prefs.edit().putString(KEY_SEEN, remaining.joinToString("\n")).apply()
    }

    fun clear() {
        prefs.edit().remove(KEY_SEEN).apply()
    }

    private companion object {
        const val PREFS = "guard_admin_inbox"
        const val KEY_SEEN = "seen_ids"
        const val MAX_SEEN_IDS = 200
    }
}
