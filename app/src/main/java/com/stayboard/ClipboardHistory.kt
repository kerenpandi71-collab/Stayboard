package com.stayboard

import android.content.Context
import org.json.JSONArray

class ClipboardHistory(ctx: Context) {
    private val sp = ctx.getSharedPreferences("stayboard_clips", Context.MODE_PRIVATE)

    fun items(): MutableList<String> {
        val arr = try {
            JSONArray(sp.getString("items", "[]"))
        } catch (e: Exception) {
            JSONArray()
        }
        return MutableList(arr.length()) { arr.getString(it) }
    }

    fun add(text: String) {
        if (text.isBlank()) return
        val list = items()
        list.remove(text)
        list.add(0, text)
        while (list.size > 30) list.removeAt(list.size - 1)
        save(list)
    }

    fun remove(text: String) {
        val list = items()
        list.remove(text)
        save(list)
    }

    fun clear() = save(mutableListOf())

    private fun save(list: List<String>) {
        sp.edit().putString("items", JSONArray(list).toString()).apply()
    }
}
