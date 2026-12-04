package com.stayboard

import android.content.Context
import kotlin.math.max

/** Saran kata sederhana: kamus bawaan (ID + EN) + kata yang dipelajari dari ketikanmu. */
class Suggest(ctx: Context) {
    private val sp = ctx.getSharedPreferences("stayboard_words", Context.MODE_PRIVATE)
    private val builtin: List<String> = Words.LIST.trim().split(Regex("\\s+")).distinct()
    private val learned = HashMap<String, Int>()

    init {
        for ((k, v) in sp.all) if (v is Int) learned[k] = v
    }

    fun learn(word: String) {
        val w = word.lowercase()
        if (w.length < 2 || !w.all { it.isLetter() || it == '\'' || it == '-' }) return
        val n = (learned[w] ?: 0) + 1
        learned[w] = n
        sp.edit().putInt(w, n).apply()
    }

    fun clear() {
        learned.clear()
        sp.edit().clear().apply()
    }

    fun suggest(prefix: String, limit: Int): List<String> {
        val p = prefix.lowercase()
        if (p.isEmpty()) return emptyList()
        val scores = HashMap<String, Int>()
        val n = builtin.size
        builtin.forEachIndexed { i, w ->
            if (w.length > p.length && w.startsWith(p)) scores[w] = max(scores[w] ?: 0, n - i)
        }
        for ((w, c) in learned) {
            if (w.length > p.length && w.startsWith(p)) scores[w] = (scores[w] ?: 0) + c * 500
        }
        return scores.entries.sortedByDescending { it.value }.take(limit).map { matchCase(prefix, it.key) }
    }

    private fun matchCase(prefix: String, w: String): String = when {
        prefix.length > 1 && prefix.all { !it.isLetter() || it.isUpperCase() } -> w.uppercase()
        prefix[0].isUpperCase() -> w.replaceFirstChar { it.uppercase() }
        else -> w
    }
}
