package com.stayboard.keyboard.ime

import android.content.Context
import android.graphics.Color
import android.text.TextUtils
import android.util.TypedValue
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView

class ClipboardPanel(
    context: Context,
    private val onPaste: (String) -> Unit,
) : LinearLayout(context) {

    init {
        orientation = VERTICAL
        setBackgroundColor(Color.parseColor("#1A1E25"))
    }

    fun setItems(items: List<String>) {
        removeAllViews()
        if (items.isEmpty()) {
            val empty = TextView(context).apply {
                text = "Belum ada teks tersalin"
                setTextColor(Color.parseColor("#6B7280"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setPadding(dp(14), dp(10), dp(14), dp(10))
            }
            addView(empty)
            return
        }
        for (item in items.take(3)) {
            val row = TextView(context).apply {
                text = item
                setTextColor(Color.parseColor("#E6EAF0"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding(dp(14), dp(10), dp(14), dp(10))
                setBackgroundColor(Color.parseColor("#232830"))
                setOnClickListener { onPaste(item) }
            }
            val params = LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            params.topMargin = dp(2)
            addView(row, params)
        }
        val hint = TextView(context).apply {
            text = "Tap item untuk menempel"
            setTextColor(Color.parseColor("#6B7280"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setPadding(dp(14), dp(4), dp(14), dp(8))
        }
        addView(hint)
    }

    private fun dp(value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()
}
