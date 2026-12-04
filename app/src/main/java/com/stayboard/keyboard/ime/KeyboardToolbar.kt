package com.stayboard.keyboard.ime

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

class KeyboardToolbar(
    context: Context,
    private val onResize: () -> Unit,
    private val onToggleNumberRow: () -> Unit,
    private val onToggleClipboard: () -> Unit,
    private val onToggleFloating: () -> Unit,
    private val onOpenSettings: () -> Unit,
) : LinearLayout(context) {

    private val numberRowButton: TextView

    init {
        orientation = HORIZONTAL
        setBackgroundColor(Color.parseColor("#1A1E25"))

        val resizeButton = createButton("⤢") { onResize() }
        numberRowButton = createButton("123+") { onToggleNumberRow() }
        val clipboardButton = createButton("📋") { onToggleClipboard() }
        val floatingButton = createButton("▣") { onToggleFloating() }
        val settingsButton = createButton("⚙") { onOpenSettings() }

        addView(resizeButton, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        addView(numberRowButton, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        addView(clipboardButton, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        addView(floatingButton, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        addView(settingsButton, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
    }

    fun setNumberRowActive(active: Boolean) {
        numberRowButton.setTextColor(
            if (active) Color.parseColor("#7FB3FF") else Color.parseColor("#C7CDD8")
        )
    }

    private fun createButton(label: String, onClick: () -> Unit): TextView {
        val button = TextView(context)
        button.text = label
        button.gravity = Gravity.CENTER
        button.setTextColor(Color.parseColor("#C7CDD8"))
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        button.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        button.setOnClickListener { onClick() }
        return button
    }
}
