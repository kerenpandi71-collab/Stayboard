package com.stayboard.keyboard.ime

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.util.SparseArray
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View

class KeyboardView(context: Context) : View(context) {

    interface OnKeyboardActionListener {
        fun onKey(code: Int, text: String)
    }

    private var listener: OnKeyboardActionListener? = null
    private var rows: List<List<Key>> = emptyList()
    private val keyRects = ArrayList<Pair<Key, RectF>>()
    private val pressedPointers = SparseArray<Key>()
    private val longPressConsumed = HashSet<Int>()
    private val longPressRunnables = HashMap<Int, Runnable>()

    private val handler = Handler(Looper.getMainLooper())
    private var repeatRunnable: Runnable? = null

    private var shifted = false
    private var rowHeightDp = ROW_HEIGHT_DP

    private val keyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bubblePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val keyRadius = dp(8f).toFloat()

    fun setOnKeyboardActionListener(listener: OnKeyboardActionListener) {
        this.listener = listener
    }

    fun setLayout(newRows: List<List<Key>>) {
        rows = newRows
        if (width > 0 && height > 0) computeLayout(width, height)
        requestLayout()
        invalidate()
    }

    fun setShifted(value: Boolean) {
        if (shifted != value) {
            shifted = value
            invalidate()
        }
    }

    fun setHeightFactor(factor: Float) {
        rowHeightDp = ROW_HEIGHT_DP * factor
        requestLayout()
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val rowCount = if (rows.isEmpty()) 4 else rows.size
        val rowTotal = dp(ROW_HEIGHT_DP * rowCount)
        val spacing = dp(PAD_DP * 2 + GAP_DP * (rowCount - 1) + 8f)
        setMeasuredDimension(width, rowTotal + spacing)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        computeLayout(w, h)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Color.parseColor("#14171C"))
        for ((key, rect) in keyRects) {
            val pressed = pressedPointers.indexOfValue(key) >= 0
            keyPaint.color = when {
                pressed -> Color.parseColor("#515A6B")
                key.code < 0 -> Color.parseColor("#3B4250")
                else -> Color.parseColor("#262C36")
            }
            canvas.drawRoundRect(rect, keyRadius, keyRadius, keyPaint)

            val label = if (shifted) key.shiftedLabel else key.label
            if (label.isNotEmpty()) {
                textPaint.textSize = if (key.code < 0) sp(15f) else sp(22f)
                textPaint.color = when {
                    key.code == Codes.SHIFT && shifted -> Color.parseColor("#7FB3FF")
                    key.code < 0 -> Color.parseColor("#C7CDD8")
                    else -> Color.parseColor("#E6EAF0")
                }
                val x = rect.centerX() - textPaint.measureText(label) / 2f
                val y = rect.centerY() - (textPaint.ascent() + textPaint.descent()) / 2f
                canvas.drawText(label, x, y, textPaint)
            }

            if (!shifted && key.alt != null) {
                hintPaint.textSize = sp(11f)
                hintPaint.color = Color.parseColor("#8892A0")
                val hintX = rect.right - dp(7f) - hintPaint.measureText(key.alt)
                val hintY = rect.top + dp(7f) - hintPaint.ascent()
                canvas.drawText(key.alt, hintX, hintY, hintPaint)
            }
        }
        drawPressPreviews(canvas)
    }

    private fun drawPressPreviews(canvas: Canvas) {
        val drawn = HashSet<Key>()
        for (index in 0 until pressedPointers.size()) {
            val key = pressedPointers.valueAt(index)
            if (key.code < 0 || key.code == Codes.SPACE || !drawn.add(key)) continue
            var rect: RectF? = null
            for ((candidate, candidateRect) in keyRects) {
                if (candidate === key) {
                    rect = candidateRect
                    break
                }
            }
            val keyRect = rect ?: continue
            val label = if (shifted) key.shiftedLabel else key.label
            if (label.isEmpty()) continue

            val bubbleWidth = keyRect.width() * 1.2f
            val bubbleHeight = keyRect.height() + dp(10f)
            var left = keyRect.centerX() - bubbleWidth / 2f
            if (left < dp(2f)) left = dp(2f).toFloat()
            if (left + bubbleWidth > width - dp(2f)) left = width - dp(2f) - bubbleWidth
            var top = keyRect.top - dp(16f)
            if (top < dp(2f)) top = dp(2f).toFloat()
            val bubble = RectF(left, top, left + bubbleWidth, top + bubbleHeight)

            bubblePaint.color = Color.parseColor("#4C566A")
            canvas.drawRoundRect(bubble, keyRadius, keyRadius, bubblePaint)

            textPaint.textSize = sp(26f)
            textPaint.color = Color.parseColor("#FFFFFF")
            val x = bubble.centerX() - textPaint.measureText(label) / 2f
            val y = bubble.centerY() - (textPaint.ascent() + textPaint.descent()) / 2f
            canvas.drawText(label, x, y, textPaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val index = event.actionIndex
                handlePointerDown(event.getPointerId(index), event.getX(index), event.getY(index))
            }
            MotionEvent.ACTION_MOVE -> {
                for (index in 0 until event.pointerCount) {
                    handlePointerMove(event.getPointerId(index), event.getX(index), event.getY(index))
                }
            }
            MotionEvent.ACTION_UP -> {
                handlePointerUp(event.getPointerId(event.actionIndex))
                clearPressed()
            }
            MotionEvent.ACTION_POINTER_UP -> {
                handlePointerUp(event.getPointerId(event.actionIndex))
            }
            MotionEvent.ACTION_CANCEL -> clearPressed()
            else -> return false
        }
        return true
    }

    override fun onDetachedFromWindow() {
        stopRepeat()
        clearLongPress()
        super.onDetachedFromWindow()
    }

    private fun handlePointerDown(pointerId: Int, x: Float, y: Float) {
        val key = keyAt(x, y) ?: return
        pressedPointers.put(pointerId, key)
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        if (key.code == Codes.BACKSPACE) startRepeat()
        scheduleLongPress(pointerId, key)
        invalidate()
    }

    private fun handlePointerMove(pointerId: Int, x: Float, y: Float) {
        val key = keyAt(x, y)
        val current = pressedPointers.get(pointerId)
        if (key == current) return
        cancelLongPress(pointerId)
        longPressConsumed.remove(pointerId)
        if (current?.code == Codes.BACKSPACE) stopRepeat()
        if (key == null) {
            pressedPointers.delete(pointerId)
        } else {
            pressedPointers.put(pointerId, key)
            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            if (key.code == Codes.BACKSPACE) startRepeat()
            scheduleLongPress(pointerId, key)
        }
        invalidate()
    }

    private fun handlePointerUp(pointerId: Int) {
        cancelLongPress(pointerId)
        val key = pressedPointers.get(pointerId) ?: return
        pressedPointers.delete(pointerId)
        if (key.code == Codes.BACKSPACE) stopRepeat()
        if (!longPressConsumed.remove(pointerId)) {
            listener?.onKey(key.code, if (shifted) key.shiftedOutput else key.output)
        }
        invalidate()
    }

    private fun clearPressed() {
        pressedPointers.clear()
        stopRepeat()
        clearLongPress()
        invalidate()
    }

    private fun scheduleLongPress(pointerId: Int, key: Key) {
        val alt = key.alt ?: return
        cancelLongPress(pointerId)
        val runnable = Runnable {
            longPressConsumed.add(pointerId)
            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            listener?.onKey(alt[0].code, alt)
        }
        longPressRunnables[pointerId] = runnable
        handler.postDelayed(runnable, LONG_PRESS_MS)
    }

    private fun cancelLongPress(pointerId: Int) {
        longPressRunnables.remove(pointerId)?.let { handler.removeCallbacks(it) }
    }

    private fun clearLongPress() {
        for (runnable in longPressRunnables.values) handler.removeCallbacks(runnable)
        longPressRunnables.clear()
        longPressConsumed.clear()
    }

    private fun keyAt(x: Float, y: Float): Key? {
        for ((key, rect) in keyRects) {
            if (rect.contains(x, y)) return key
        }
        return null
    }

    private fun startRepeat() {
        stopRepeat()
        val runnable = object : Runnable {
            override fun run() {
                listener?.onKey(Codes.BACKSPACE, "")
                handler.postDelayed(this, REPEAT_INTERVAL_MS)
            }
        }
        repeatRunnable = runnable
        handler.postDelayed(runnable, REPEAT_DELAY_MS)
    }

    private fun stopRepeat() {
        repeatRunnable?.let { handler.removeCallbacks(it) }
        repeatRunnable = null
    }

    private fun computeLayout(w: Int, h: Int) {
        keyRects.clear()
        if (rows.isEmpty() || w <= 0 || h <= 0) return
        val pad = dp(PAD_DP)
        val gap = dp(GAP_DP)
        val rowHeight = (h - pad * 2 - gap * (rows.size - 1)).toFloat() / rows.size
        var top = pad.toFloat()
        for (rowKeys in rows) {
            var totalWeight = 0f
            for (key in rowKeys) totalWeight += key.weight
            val usable = (w - pad * 2 - gap * (rowKeys.size - 1)).toFloat()
            var left = pad.toFloat()
            for (key in rowKeys) {
                val keyWidth = usable * (key.weight / totalWeight)
                if (key.code != Codes.SPACER) {
                    keyRects.add(key to RectF(left, top, left + keyWidth, top + rowHeight))
                }
                left += keyWidth + gap
            }
            top += rowHeight + gap
        }
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()

    private fun sp(value: Float): Float = value * resources.displayMetrics.density

    private companion object {
        const val ROW_HEIGHT_DP = 56f
        const val PAD_DP = 3f
        const val GAP_DP = 4f
        const val REPEAT_DELAY_MS = 250L
        const val REPEAT_INTERVAL_MS = 40L
        const val LONG_PRESS_MS = 400L
    }
}
