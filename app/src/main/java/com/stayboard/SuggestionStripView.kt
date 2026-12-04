package com.stayboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import android.view.MotionEvent
import android.view.View

enum class ToolbarAction { EMOJI, CLIPBOARD, THEME, SETTINGS, HIDE }

/** Satu saran: [word] yang dimasukkan, [display] yang ditampilkan (mis. kata asli dalam tanda kutip). */
data class Suggestion(val word: String, val display: String = word)

/** Baris atas ala Gboard: toolbar ikon saat diam, 3 saran kata saat mengetik. */
class SuggestionStripView(context: Context) : View(context) {

    interface Listener {
        fun onSuggestionPicked(word: String)
        fun onToolbarAction(action: ToolbarAction)
    }

    var listener: Listener? = null
    var theme: KeyboardTheme = KeyboardTheme.light()
        set(value) {
            field = value
            invalidate()
        }

    private var suggestions: List<Suggestion> = emptyList()
    private var pressed = -1
    private val tools = listOf(ToolbarAction.EMOJI, ToolbarAction.CLIPBOARD, ToolbarAction.THEME, ToolbarAction.SETTINGS)

    private val density = resources.displayMetrics.density
    private fun dp(v: Float) = v * density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val regular = Typeface.create("sans-serif", Typeface.NORMAL)
    private val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val slot = RectF()

    fun preferredHeight() = dp(46f).toInt()

    fun setSuggestions(list: List<Suggestion>) {
        suggestions = list
        pressed = -1
        invalidate()
    }

    fun showToolbar() {
        if (suggestions.isEmpty()) return
        suggestions = emptyList()
        pressed = -1
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), preferredHeight())
    }

    private fun toolMode() = suggestions.isEmpty()
    private fun slotCount() = if (toolMode()) tools.size + 1 else 3

    private fun slotRect(i: Int, out: RectF) {
        if (toolMode()) {
            val w = dp(52f)
            if (i < tools.size) {
                val left = dp(4f) + i * w
                out.set(left, 0f, left + w, height.toFloat())
            } else {
                out.set(width - dp(4f) - w, 0f, width - dp(4f), height.toFloat())
            }
        } else {
            val w = width / 3f
            out.set(i * w, 0f, (i + 1) * w, height.toFloat())
        }
    }

    private fun slotAt(x: Float, y: Float): Int {
        for (i in 0 until slotCount()) {
            slotRect(i, slot)
            if (slot.contains(x, y)) return i
        }
        return -1
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> pressed = slotAt(e.x, e.y)
            MotionEvent.ACTION_MOVE -> if (slotAt(e.x, e.y) != pressed) pressed = -1
            MotionEvent.ACTION_UP -> {
                val i = slotAt(e.x, e.y)
                if (i >= 0 && i == pressed) fire(i)
                pressed = -1
            }
            MotionEvent.ACTION_CANCEL -> pressed = -1
        }
        invalidate()
        return true
    }

    private fun fire(i: Int) {
        if (toolMode()) {
            listener?.onToolbarAction(if (i < tools.size) tools[i] else ToolbarAction.HIDE)
        } else {
            val w = suggestions.getOrNull(i) ?: return
            if (w.word.isNotBlank()) listener?.onSuggestionPicked(w.word)
        }
    }

    override fun onDraw(canvas: Canvas) {
        val t = theme
        if (pressed >= 0) {
            slotRect(pressed, slot)
            paint.style = Paint.Style.FILL
            paint.color = t.func
            if (toolMode()) {
                canvas.drawCircle(slot.centerX(), slot.centerY(), dp(20f), paint)
            } else {
                slot.inset(dp(4f), dp(5f))
                canvas.drawRoundRect(slot, dp(10f), dp(10f), paint)
            }
        }
        if (toolMode()) {
            val s = dp(22f)
            for (i in 0 until slotCount()) {
                slotRect(i, slot)
                val cx = slot.centerX()
                val cy = slot.centerY()
                when (if (i < tools.size) tools[i] else ToolbarAction.HIDE) {
                    ToolbarAction.EMOJI -> Icons.emoji(canvas, cx, cy, s, paint, t.hint)
                    ToolbarAction.CLIPBOARD -> Icons.clipboard(canvas, cx, cy, s, paint, t.hint)
                    ToolbarAction.THEME -> Icons.palette(canvas, cx, cy, s, paint, t.hint)
                    ToolbarAction.SETTINGS -> Icons.gear(canvas, cx, cy, s, paint, t.hint)
                    ToolbarAction.HIDE -> Icons.chevronDown(canvas, cx, cy, s, paint, t.hint)
                }
            }
            return
        }
        paint.style = Paint.Style.FILL
        paint.color = t.divider
        val third = width / 3f
        val dh = height * 0.22f
        canvas.drawRect(third - dp(0.5f), dh, third + dp(0.5f), height - dh, paint)
        canvas.drawRect(third * 2 - dp(0.5f), dh, third * 2 + dp(0.5f), height - dh, paint)
        textPaint.textSize = dp(16f)
        for (i in 0 until 3) {
            val word = suggestions.getOrNull(i)?.display ?: continue
            if (word.isEmpty()) continue
            slotRect(i, slot)
            textPaint.typeface = if (i == 1) medium else regular
            textPaint.color = t.text
            val shown = TextUtils.ellipsize(word, textPaint, slot.width() - dp(16f), TextUtils.TruncateAt.END).toString()
            canvas.drawText(shown, slot.centerX(), slot.centerY() - (textPaint.descent() + textPaint.ascent()) / 2f, textPaint)
        }
    }
}
