package com.stayboard.keyboard.ime

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

class SuggestionBar(
    context: Context,
    private val onPick: (String) -> Unit,
) : LinearLayout(context) {

    private val slots: List<TextView> = listOf(
        createSlot(),
        createSlot(),
        createSlot()
    )

    init {
        orientation = HORIZONTAL
        setBackgroundColor(Color.parseColor("#1A1E25"))
        for (slot in slots) {
            addView(
                slot,
                LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
            )
        }
    }

    fun setSuggestions(suggestions: List<String>) {
        for (index in slots.indices) {
            val slot = slots[index]
            val word = suggestions.getOrNull(index)
            slot.text = word.orEmpty()
            slot.visibility = if (word == null) INVISIBLE else VISIBLE
        }
    }

    private fun createSlot(): TextView {
        val slot = TextView(context)
        slot.setTextColor(Color.parseColor("#E6EAF0"))
        slot.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
        slot.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        slot.gravity = Gravity.CENTER
        slot.setSingleLine()
        slot.setPadding(dp(6), dp(10), dp(6), dp(10))
        slot.setOnClickListener { view ->
            (view as? TextView)?.text?.toString()?.takeIf { it.isNotEmpty() }?.let(onPick)
        }
        return slot
    }

    private fun dp(value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()
}
