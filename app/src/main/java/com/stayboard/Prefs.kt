package com.stayboard

import android.content.Context

class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("stayboard_prefs", Context.MODE_PRIVATE)

    private fun b(key: String, def: Boolean) = sp.getBoolean(key, def)
    private fun setB(key: String, value: Boolean) = sp.edit().putBoolean(key, value).apply()

    /** 0 = ikuti sistem, 1 = terang, 2 = gelap */
    var theme: Int
        get() = sp.getInt("theme", 0)
        set(v) = sp.edit().putInt("theme", v).apply()

    /** Tinggi tombol dalam persen (80..130) */
    var keyHeight: Int
        get() = sp.getInt("key_height", 100)
        set(v) = sp.edit().putInt("key_height", v).apply()

    var haptic: Boolean
        get() = b("haptic", true)
        set(v) = setB("haptic", v)

    var sound: Boolean
        get() = b("sound", false)
        set(v) = setB("sound", v)

    var numberRow: Boolean
        get() = b("number_row", false)
        set(v) = setB("number_row", v)

    var keyBorders: Boolean
        get() = b("key_borders", true)
        set(v) = setB("key_borders", v)

    var dynamicColor: Boolean
        get() = b("dynamic_color", true)
        set(v) = setB("dynamic_color", v)

    var autoCap: Boolean
        get() = b("auto_cap", true)
        set(v) = setB("auto_cap", v)

    var doubleSpacePeriod: Boolean
        get() = b("double_space_period", true)
        set(v) = setB("double_space_period", v)

    var suggestions: Boolean
        get() = b("suggestions", true)
        set(v) = setB("suggestions", v)

    var autocorrect: Boolean
        get() = b("autocorrect", true)
        set(v) = setB("autocorrect", v)

    var nextWord: Boolean
        get() = b("next_word", true)
        set(v) = setB("next_word", v)

    var gesture: Boolean
        get() = b("gesture", true)
        set(v) = setB("gesture", v)

    /** Waktu terakhir kata yang dipelajari dihapus dari layar pengaturan. */
    var userDictResetAt: Long
        get() = sp.getLong("user_dict_reset_at", 0L)
        set(v) = sp.edit().putLong("user_dict_reset_at", v).apply()

    var recentEmoji: List<String>
        get() = (sp.getString("recent_emoji", "") ?: "").split(" ").filter { it.isNotEmpty() }
        set(v) = sp.edit().putString("recent_emoji", v.joinToString(" ")).apply()

    fun addRecentEmoji(e: String) {
        val list = recentEmoji.toMutableList()
        list.remove(e)
        list.add(0, e)
        recentEmoji = list.take(32)
    }
}
