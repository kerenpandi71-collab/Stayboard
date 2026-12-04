package com.stayboard.keyboard.ime

import android.content.SharedPreferences

class ClipboardStore(private val prefs: SharedPreferences) {

    fun items(): List<String> {
        val raw = prefs.getString(KEY_HISTORY, null) ?: return emptyList()
        return raw.split(SEP).filter { it.isNotEmpty() }
    }

    fun add(text: String): Boolean {
        val clean = text.replace("\n", "\\n").trim()
        if (clean.isEmpty() || clean.length > MAX_LENGTH) return false
        val current = items().filter { it != clean }
        val updated = (listOf(clean) + current).take(MAX_ITEMS)
        if (updated == current) return false
        prefs.edit().putString(KEY_HISTORY, updated.joinToString(SEP)).apply()
        return true
    }

    private companion object {
        const val SEP = "\u0001"
        const val KEY_HISTORY = "clipboard_history"
        const val MAX_ITEMS = 5
        const val MAX_LENGTH = 300
    }
}
