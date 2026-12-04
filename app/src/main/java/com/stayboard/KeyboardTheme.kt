package com.stayboard

import android.annotation.TargetApi
import android.content.Context
import android.content.res.Configuration
import android.os.Build

class KeyboardTheme(
    val dark: Boolean,
    val bg: Int,
    val key: Int,
    val keyPressed: Int,
    val func: Int,
    val funcPressed: Int,
    val accent: Int,
    val accentPressed: Int,
    val accentText: Int,
    val text: Int,
    val hint: Int,
    val shadow: Int,
    val popup: Int,
    val divider: Int,
) {
    companion object {
        fun light() = KeyboardTheme(
            dark = false,
            bg = 0xFFEEF0F4.toInt(),
            key = 0xFFFFFFFF.toInt(),
            keyPressed = 0xFFDADDE3.toInt(),
            func = 0xFFD4D9E1.toInt(),
            funcPressed = 0xFFB9C0CB.toInt(),
            accent = 0xFF0B57D0.toInt(),
            accentPressed = 0xFF0842A0.toInt(),
            accentText = 0xFFFFFFFF.toInt(),
            text = 0xFF1F1F1F.toInt(),
            hint = 0xFF6F737A.toInt(),
            shadow = 0x26000000,
            popup = 0xFFFFFFFF.toInt(),
            divider = 0x1F000000,
        )

        fun dark() = KeyboardTheme(
            dark = true,
            bg = 0xFF1E1F22.toInt(),
            key = 0xFF3A3B3F.toInt(),
            keyPressed = 0xFF55565B.toInt(),
            func = 0xFF2C2D31.toInt(),
            funcPressed = 0xFF46474C.toInt(),
            accent = 0xFFA8C7FA.toInt(),
            accentPressed = 0xFF7FAEF5.toInt(),
            accentText = 0xFF062E6F.toInt(),
            text = 0xFFE8EAED.toInt(),
            hint = 0xFF9AA0A6.toInt(),
            shadow = 0x00000000,
            popup = 0xFF46474C.toInt(),
            divider = 0x33FFFFFF,
        )

        fun resolve(ctx: Context, prefs: Prefs): KeyboardTheme {
            val dark = when (prefs.theme) {
                1 -> false
                2 -> true
                else -> (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                    Configuration.UI_MODE_NIGHT_YES
            }
            if (prefs.dynamicColor && Build.VERSION.SDK_INT >= 31) return dynamic(ctx, dark)
            return if (dark) dark() else light()
        }

        @TargetApi(31)
        private fun dynamic(ctx: Context, dark: Boolean): KeyboardTheme {
            fun c(id: Int) = ctx.getColor(id)
            return if (!dark) KeyboardTheme(
                dark = false,
                bg = c(android.R.color.system_neutral2_50),
                key = c(android.R.color.system_neutral1_10),
                keyPressed = c(android.R.color.system_neutral2_100),
                func = c(android.R.color.system_accent2_100),
                funcPressed = c(android.R.color.system_accent2_200),
                accent = c(android.R.color.system_accent1_600),
                accentPressed = c(android.R.color.system_accent1_700),
                accentText = c(android.R.color.system_neutral1_10),
                text = c(android.R.color.system_neutral1_900),
                hint = c(android.R.color.system_neutral2_500),
                shadow = 0x1F000000,
                popup = c(android.R.color.system_neutral1_10),
                divider = 0x1F000000,
            ) else KeyboardTheme(
                dark = true,
                bg = c(android.R.color.system_neutral1_900),
                key = c(android.R.color.system_neutral2_700),
                keyPressed = c(android.R.color.system_neutral2_600),
                func = c(android.R.color.system_neutral2_800),
                funcPressed = c(android.R.color.system_neutral2_600),
                accent = c(android.R.color.system_accent1_200),
                accentPressed = c(android.R.color.system_accent1_300),
                accentText = c(android.R.color.system_accent1_800),
                text = c(android.R.color.system_neutral1_50),
                hint = c(android.R.color.system_neutral2_300),
                shadow = 0x00000000,
                popup = c(android.R.color.system_neutral2_600),
                divider = 0x33FFFFFF,
            )
        }
    }
}
