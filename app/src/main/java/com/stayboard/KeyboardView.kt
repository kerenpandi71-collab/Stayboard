package com.stayboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Keyboard yang digambar sendiri dengan Canvas: multi-touch, slide antar tombol,
 * preview tombol, long-press karakter alternatif, geser spasi untuk memindah kursor,
 * dan backspace auto-repeat (lama ditahan = hapus per kata), mirip Gboard.
 */
class KeyboardView(context: Context, private val prefs: Prefs) : View(context) {

    interface Listener {
        fun onText(text: String)
        fun onKey(type: KeyType)
        fun onDeleteWord()
        fun onCursorMove(steps: Int)
        fun onKeyPress()
        fun onSpaceLongPress()
        fun onDeleteSwipeStart()
        fun onDeleteSwipe(words: Int)
        fun onDeleteSwipeEnd(words: Int)
        fun onGesture(trail: List<PointF>)
    }

    private class Key(val def: KeyDef, val rect: RectF)

    private class Pointer(var key: Key, val downX: Float, val downY: Float) {
        var mode = MODE_NORMAL
        val trail = ArrayList<PointF>()
        var lastX = downX
        var curX = downX
        var altIndex = 0
        var altRect: RectF? = null
        var repeats = 0
    }

    companion object {
        private const val MODE_NORMAL = 0
        private const val MODE_ALTS = 1
        private const val MODE_CURSOR = 2
        private const val MODE_CONSUMED = 3
        private const val MODE_GESTURE = 4
        private const val MODE_DEL_SWIPE = 5
        private const val LONG_PRESS_MS = 450L
        private const val REPEAT_START_MS = 400L
        private val FUNC_TYPES = setOf(
            KeyType.SHIFT, KeyType.DELETE, KeyType.SYMBOLS, KeyType.SYMBOLS2, KeyType.ALPHA, KeyType.EMOJI,
        )
    }

    var listener: Listener? = null

    /** Lapisan terpisah untuk pop-up, supaya tidak meninggalkan bekas gambar di luar area keyboard. */
    var popupLayer: View? = null

    private fun redraw() {
        super.invalidate()
        popupLayer?.invalidate()
    }
    var theme: KeyboardTheme = KeyboardTheme.light()
        set(value) {
            field = value
            redraw()
        }
    var spaceLabel: String = ""
        set(value) {
            field = value
            redraw()
        }
    var enterIcon: EnterIcon = EnterIcon.RETURN
        set(value) {
            field = value
            redraw()
        }

    var layoutId: LayoutId = LayoutId.ALPHA
        private set
    var shiftState = 0
        private set
    private var lastShiftDown = 0L
    private var shiftChorded = false

    private var rows: List<List<KeyDef>> = emptyList()
    private var keys: List<Key> = emptyList()
    private val pointers = HashMap<Int, Pointer>()
    private val timers = HashMap<Int, Runnable>()
    private val handler = Handler(Looper.getMainLooper())

    private val density = resources.displayMetrics.density
    private val fontScale = min(resources.configuration.fontScale, 1.3f)
    private fun dp(v: Float) = v * density
    private fun sp(v: Float) = v * density * fontScale

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val regular = Typeface.create("sans-serif", Typeface.NORMAL)
    private val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val keyRect = RectF()
    private val popRect = RectF()
    private val cellRect = RectF()

    private val padH = dp(4f)
    private val padTop = dp(6f)
    private val padBottom = dp(6f)
    private val gapX = dp(3f)
    private val gapY = dp(4.5f)
    private val radius = dp(8f)
    private var keyBorders = prefs.keyBorders
    private var gestureEnabled = prefs.gesture
    private val trailPath = Path()
    private var heightScale = prefs.keyHeight.coerceIn(80, 130) / 100f
    private fun rowHeight() = dp(54f) * heightScale

    init {
        rows = Layouts.get(layoutId, prefs.numberRow)
    }

    fun reload() {
        keyBorders = prefs.keyBorders
        gestureEnabled = prefs.gesture
        heightScale = prefs.keyHeight.coerceIn(80, 130) / 100f
        rows = Layouts.get(layoutId, prefs.numberRow)
        requestLayout()
        layoutKeys()
        redraw()
    }

    fun setLayout(id: LayoutId) {
        cancelAllPointers()
        layoutId = id
        if (id != LayoutId.ALPHA) shiftState = 0
        reload()
    }

    /** Untuk gesture: kembalikan apakah huruf pertama perlu kapital, lalu matikan shift sekali-pakai. */
    fun consumeShift(): Boolean {
        val on = shiftState > 0
        if (shiftState == 1) {
            shiftState = 0
            redraw()
        }
        return on
    }

    fun keyWidth(): Float = (width - padH * 2) / 10f

    fun letterCenters(): Map<Char, PointF> {
        val m = HashMap<Char, PointF>()
        for (k in keys) {
            val l = k.def.label
            if (k.def.type == KeyType.CHAR && l.length == 1 && l[0] in 'a'..'z') m[l[0]] = PointF(k.rect.centerX(), k.rect.centerY())
        }
        return m
    }

    fun resetShift() {
        shiftState = 0
        redraw()
    }

    fun desiredHeight(): Int = (padTop + padBottom + rows.size * rowHeight()).toInt()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), desiredHeight())
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        layoutKeys()
    }

    private fun layoutKeys() {
        val w = width.toFloat()
        if (w <= 0f) {
            keys = emptyList()
            return
        }
        val unit = (w - padH * 2) / 10f
        val rh = rowHeight()
        val list = ArrayList<Key>()
        var y = padTop
        for (row in rows) {
            val total = row.sumOf { it.width.toDouble() }.toFloat()
            var x = padH + (10f - total) * unit / 2f
            for (def in row) {
                val kw = def.width * unit
                list.add(Key(def, RectF(x, y, x + kw, y + rh)))
                x += kw
            }
            y += rh
        }
        keys = list
    }

    /** Dipanggil service setelah setiap perubahan teks untuk kapitalisasi otomatis. */
    fun updateAutoCaps(caps: Boolean) {
        if (layoutId != LayoutId.ALPHA) return
        if (shiftState == 2 || pointers.values.any { it.key.def.type == KeyType.SHIFT }) return
        val n = if (caps) 1 else 0
        if (n != shiftState) {
            shiftState = n
            redraw()
        }
    }

    // ---------------------------------------------------------------- input

    private fun findKey(x: Float, y: Float): Key? {
        var best: Key? = null
        var bestD = Float.MAX_VALUE
        for (k in keys) {
            if (k.rect.contains(x, y)) return k
            val dx = max(0f, max(k.rect.left - x, x - k.rect.right))
            val dy = max(0f, max(k.rect.top - y, y - k.rect.bottom))
            val d = dx * dx + dy * dy
            if (d < bestD) {
                bestD = d
                best = k
            }
        }
        return best
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = e.actionIndex
                onDown(e.getPointerId(i), e.getX(i), e.getY(i))
            }
            MotionEvent.ACTION_MOVE -> for (i in 0 until e.pointerCount) {
                onMove(e.getPointerId(i), e.getX(i), e.getY(i))
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val i = e.actionIndex
                onUp(e.getPointerId(i), e.getX(i))
            }
            MotionEvent.ACTION_CANCEL -> cancelAllPointers()
        }
        redraw()
        return true
    }

    private fun onDown(id: Int, x: Float, y: Float) {
        val key = findKey(x, y) ?: return
        // Rollover: huruf yang masih ditahan langsung dikirim saat jari lain menekan.
        val flush = pointers.filter { it.value.mode == MODE_NORMAL && it.value.key.def.type == KeyType.CHAR }
        for ((pid, p) in flush) {
            cancelTimer(pid)
            pointers.remove(pid)
            commitChar(p.key.def.label)
        }
        val p = Pointer(key, x, y)
        p.trail.add(PointF(x, y))
        pointers[id] = p
        listener?.onKeyPress()
        when (key.def.type) {
            KeyType.SHIFT -> shiftDown()
            // Backspace dikirim saat dilepas, supaya bisa digeser ke kiri untuk hapus per kata.
            KeyType.DELETE -> schedule(id, REPEAT_START_MS) { repeatDelete(id) }
            KeyType.CHAR -> scheduleAlts(id, p)
            KeyType.SPACE -> schedule(id, 550L) {
                val q = pointers[id]
                if (q != null && q.mode == MODE_NORMAL) {
                    q.mode = MODE_CONSUMED
                    listener?.onSpaceLongPress()
                    redraw()
                }
            }
            else -> {}
        }
    }

    private fun onMove(id: Int, x: Float, y: Float) {
        val p = pointers[id] ?: return
        p.curX = x
        when (p.mode) {
            MODE_NORMAL -> when (p.key.def.type) {
                KeyType.SPACE -> if (abs(x - p.downX) > dp(14f)) {
                    cancelTimer(id)
                    p.mode = MODE_CURSOR
                    p.lastX = x
                }
                KeyType.DELETE -> if (p.downX - x > dp(24f)) {
                    cancelTimer(id)
                    p.mode = MODE_DEL_SWIPE
                    p.repeats = 0
                    listener?.onDeleteSwipeStart()
                    updateDeleteSwipe(p, x)
                }
                KeyType.CHAR -> {
                    p.trail.add(PointF(x, y))
                    if (canGesture(p) && hypot(x - p.downX, y - p.downY) > keyWidth() * 0.8f) {
                        cancelTimer(id)
                        p.mode = MODE_GESTURE
                    } else {
                        val k = findKey(x, y)
                        if (k != null && k !== p.key && k.def.type == KeyType.CHAR && !canGesture(p)) {
                            p.key = k
                            scheduleAlts(id, p)
                        }
                    }
                }
                else -> {}
            }
            MODE_GESTURE -> {
                val last = p.trail.last()
                if (hypot(x - last.x, y - last.y) > dp(3f)) p.trail.add(PointF(x, y))
            }
            MODE_DEL_SWIPE -> updateDeleteSwipe(p, x)
            MODE_ALTS -> p.altIndex = altIndexAt(p, x)
            MODE_CURSOR -> {
                val step = dp(11f)
                val n = ((x - p.lastX) / step).toInt()
                if (n != 0) {
                    listener?.onCursorMove(n)
                    p.lastX += n * step
                }
            }
        }
    }

    private fun onUp(id: Int, x: Float) {
        cancelTimer(id)
        val p = pointers.remove(id) ?: return
        val def = p.key.def
        when (p.mode) {
            MODE_ALTS -> commitChar(def.alts[altIndexAt(p, x)])
            MODE_GESTURE -> {
                if (pathLength(p.trail) < keyWidth() * 1.3f) {
                    // Terlalu pendek untuk gesture: anggap ketukan di tombol terakhir.
                    val last = p.trail.last()
                    val k = findKey(last.x, last.y)
                    if (k != null && k.def.type == KeyType.CHAR) commitChar(k.def.label)
                } else {
                    listener?.onGesture(ArrayList(p.trail))
                }
            }
            MODE_DEL_SWIPE -> listener?.onDeleteSwipeEnd(p.repeats)
            MODE_NORMAL -> when (def.type) {
                KeyType.CHAR -> commitChar(def.label)
                KeyType.SHIFT -> shiftUp()
                KeyType.DELETE -> listener?.onKey(KeyType.DELETE)
                else -> listener?.onKey(def.type)
            }
            else -> {}
        }
    }

    private fun canGesture(p: Pointer): Boolean =
        gestureEnabled && layoutId == LayoutId.ALPHA && pointers.size == 1 &&
            p.key.def.label.length == 1 && p.key.def.label[0] in 'a'..'z'

    private fun pathLength(t: List<PointF>): Float {
        var l = 0f
        for (i in 1 until t.size) l += hypot(t[i].x - t[i - 1].x, t[i].y - t[i - 1].y)
        return l
    }

    private fun updateDeleteSwipe(p: Pointer, x: Float) {
        val steps = (((p.downX - x) - dp(24f)) / dp(26f)).toInt().coerceAtLeast(0) + if (p.downX - x > dp(24f)) 1 else 0
        if (steps != p.repeats) {
            p.repeats = steps
            listener?.onDeleteSwipe(steps)
        }
    }

    private fun commitChar(s: String) {
        val out = if (shiftState > 0 && layoutId == LayoutId.ALPHA) s.uppercase() else s
        val shiftHeld = pointers.values.any { it.key.def.type == KeyType.SHIFT }
        if (shiftHeld) {
            shiftChorded = true
        } else if (shiftState == 1) {
            shiftState = 0
        }
        listener?.onText(out)
    }

    private fun shiftDown() {
        val now = SystemClock.uptimeMillis()
        shiftChorded = false
        shiftState = when {
            shiftState == 2 -> 0
            shiftState == 1 && now - lastShiftDown < 300 -> 2
            shiftState == 1 -> 0
            else -> 1
        }
        lastShiftDown = now
    }

    private fun shiftUp() {
        if (shiftChorded) {
            shiftState = 0
            shiftChorded = false
        }
    }

    private fun scheduleAlts(id: Int, p: Pointer) {
        cancelTimer(id)
        if (p.key.def.alts.isEmpty()) return
        schedule(id, LONG_PRESS_MS) {
            val q = pointers[id]
            if (q != null && q.mode == MODE_NORMAL) {
                q.mode = MODE_ALTS
                q.altRect = computeAltRect(q.key)
                q.altIndex = altIndexAt(q, q.curX)
                listener?.onKeyPress()
                redraw()
            }
        }
    }

    private fun repeatDelete(id: Int) {
        val p = pointers[id] ?: return
        p.mode = MODE_CONSUMED
        p.repeats++
        if (p.repeats > 20) {
            listener?.onDeleteWord()
            schedule(id, 170L) { repeatDelete(id) }
        } else {
            listener?.onKey(KeyType.DELETE)
            schedule(id, 55L) { repeatDelete(id) }
        }
    }

    private fun computeAltRect(k: Key): RectF {
        val n = max(k.def.alts.size, 1)
        val w = min(k.rect.width(), (width - padH * 2) / n)
        val h = k.rect.height() * 0.9f
        var left = k.rect.centerX() - w / 2f
        if (left + n * w > width - padH) left = width - padH - n * w
        if (left < padH) left = padH
        val bottom = k.rect.top + dp(2f)
        return RectF(left, bottom - h, left + n * w, bottom)
    }

    private fun altIndexAt(p: Pointer, x: Float): Int {
        val r = p.altRect ?: return 0
        val n = p.key.def.alts.size
        if (n == 0) return 0
        return ((x - r.left) / (r.width() / n)).toInt().coerceIn(0, n - 1)
    }

    private fun schedule(id: Int, delay: Long, block: () -> Unit) {
        cancelTimer(id)
        val r = Runnable {
            timers.remove(id)
            block()
        }
        timers[id] = r
        handler.postDelayed(r, delay)
    }

    private fun cancelTimer(id: Int) {
        timers.remove(id)?.let { handler.removeCallbacks(it) }
    }

    private fun cancelAllPointers() {
        for (r in timers.values) handler.removeCallbacks(r)
        timers.clear()
        pointers.clear()
        redraw()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        cancelAllPointers()
    }

    // ---------------------------------------------------------------- drawing

    override fun onDraw(canvas: Canvas) {
        for (k in keys) drawKey(canvas, k)
    }

    /** Digambar oleh PopupLayer, di atas toolbar dan keyboard. */
    fun drawPopups(canvas: Canvas) {
        for (p in pointers.values) {
            if (p.mode == MODE_NORMAL && p.key.def.type == KeyType.CHAR) drawPreview(canvas, p.key)
            if (p.mode == MODE_ALTS) drawAlts(canvas, p)
            if (p.mode == MODE_GESTURE) drawTrail(canvas, p.trail)
        }
    }

    private fun isPressed(k: Key) = pointers.values.any { it.key === k && it.mode != MODE_GESTURE }

    private fun labelFor(s: String) = if (shiftState > 0 && layoutId == LayoutId.ALPHA) s.uppercase() else s

    private fun drawKey(c: Canvas, k: Key) {
        val def = k.def
        val r = keyRect
        r.set(k.rect.left + gapX, k.rect.top + gapY, k.rect.right - gapX, k.rect.bottom - gapY)
        val t = theme
        val pressed = isPressed(k)
        val isAccent = def.type == KeyType.ENTER
        val isFunc = def.type in FUNC_TYPES
        val bg = when {
            isAccent -> if (pressed) t.accentPressed else t.accent
            isFunc -> if (pressed) t.funcPressed else t.func
            else -> if (pressed) t.keyPressed else t.key
        }
        if (keyBorders || isAccent || pressed) {
            paint.style = Paint.Style.FILL
            if (keyBorders && t.shadow != 0) {
                paint.color = t.shadow
                c.drawRoundRect(r.left, r.top + dp(1f), r.right, r.bottom + dp(1f), radius, radius, paint)
            }
            paint.color = bg
            c.drawRoundRect(r, radius, radius, paint)
        }

        val fg = if (isAccent) t.accentText else t.text
        val cx = r.centerX()
        val cy = r.centerY()
        val icon = r.height() * 0.48f
        when (def.type) {
            KeyType.SHIFT -> Icons.shift(c, cx, cy, icon, paint, fg, shiftState)
            KeyType.DELETE -> Icons.backspace(c, cx, cy, icon, paint, fg)
            KeyType.ENTER -> Icons.enter(c, cx, cy, icon, paint, fg, enterIcon)
            KeyType.EMOJI -> Icons.emoji(c, cx, cy, icon * 0.9f, paint, fg)
            KeyType.SPACE -> if (spaceLabel.isNotEmpty() && layoutId != LayoutId.NUMPAD) {
                drawText(c, spaceLabel, cx, cy, sp(12f), t.hint, false)
            }
            KeyType.SYMBOLS, KeyType.SYMBOLS2, KeyType.ALPHA -> drawText(c, def.label, cx, cy, sp(14f), fg, true)
            KeyType.CHAR -> {
                val label = labelFor(def.label)
                val size = if (layoutId == LayoutId.NUMPAD) sp(24f) else if (label.length > 1) sp(16f) else sp(22f)
                drawText(c, label, cx, cy, size, fg, false)
                def.hint?.let { drawText(c, it, r.right - dp(7f), r.top + dp(9f), sp(10f), t.hint, false) }
            }
        }
    }

    private fun drawText(c: Canvas, s: String, x: Float, cy: Float, size: Float, color: Int, bold: Boolean) {
        textPaint.textSize = size
        textPaint.color = color
        textPaint.typeface = if (bold) medium else regular
        c.drawText(s, x, cy - (textPaint.descent() + textPaint.ascent()) / 2f, textPaint)
    }

    private fun drawBubble(c: Canvas, r: RectF) {
        paint.style = Paint.Style.FILL
        paint.color = if (theme.dark) 0x66000000 else 0x33000000
        c.drawRoundRect(r.left, r.top + dp(2f), r.right, r.bottom + dp(2f), radius, radius, paint)
        paint.color = theme.popup
        c.drawRoundRect(r, radius, radius, paint)
    }

    private fun drawPreview(c: Canvas, k: Key) {
        val w = max(k.rect.width() - gapX * 2, dp(40f))
        val h = k.rect.height()
        val left = (k.rect.centerX() - w / 2f).coerceIn(0f, max(0f, width - w))
        val bottom = k.rect.top + gapY
        popRect.set(left, bottom - h, left + w, bottom)
        drawBubble(c, popRect)
        drawText(c, labelFor(k.def.label), popRect.centerX(), popRect.centerY(), sp(28f), theme.text, false)
    }

    private fun drawTrail(c: Canvas, t: List<PointF>) {
        if (t.size < 2) return
        trailPath.reset()
        trailPath.moveTo(t[0].x, t[0].y)
        for (i in 1 until t.size) trailPath.lineTo(t[i].x, t[i].y)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(5f)
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        paint.color = (theme.accent and 0x00FFFFFF) or (0xCC shl 24)
        c.drawPath(trailPath, paint)
    }

    private fun drawAlts(c: Canvas, p: Pointer) {
        val r = p.altRect ?: return
        val alts = p.key.def.alts
        drawBubble(c, r)
        val w = r.width() / alts.size
        for (i in alts.indices) {
            cellRect.set(r.left + i * w, r.top, r.left + (i + 1) * w, r.bottom)
            val selected = i == p.altIndex
            if (selected) {
                paint.style = Paint.Style.FILL
                paint.color = theme.accent
                cellRect.inset(dp(3f), dp(3f))
                c.drawRoundRect(cellRect, radius * 0.8f, radius * 0.8f, paint)
            }
            drawText(
                c, labelFor(alts[i]), cellRect.centerX(), cellRect.centerY(), sp(20f),
                if (selected) theme.accentText else theme.text, false,
            )
        }
    }
}
