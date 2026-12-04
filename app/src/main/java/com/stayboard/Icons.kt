package com.stayboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View

enum class EnterIcon { RETURN, SEARCH, SEND, GO, NEXT, DONE, PREV }

/** Ikon digambar langsung dengan Canvas supaya tajam di semua ukuran. */
object Icons {
    private val path = Path()
    private val oval = RectF()

    private fun stroke(p: Paint, color: Int, s: Float) {
        p.style = Paint.Style.STROKE
        p.color = color
        p.strokeWidth = s * 0.085f
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
    }

    private fun fill(p: Paint, color: Int) {
        p.style = Paint.Style.FILL
        p.color = color
    }

    fun shift(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint, color: Int, state: Int) {
        path.reset()
        path.moveTo(cx, cy - s * 0.45f)
        path.lineTo(cx + s * 0.45f, cy + s * 0.02f)
        path.lineTo(cx + s * 0.2f, cy + s * 0.02f)
        path.lineTo(cx + s * 0.2f, cy + s * 0.32f)
        path.lineTo(cx - s * 0.2f, cy + s * 0.32f)
        path.lineTo(cx - s * 0.2f, cy + s * 0.02f)
        path.lineTo(cx - s * 0.45f, cy + s * 0.02f)
        path.close()
        if (state > 0) {
            fill(p, color)
            c.drawPath(path, p)
        }
        stroke(p, color, s)
        c.drawPath(path, p)
        if (state == 2) c.drawLine(cx - s * 0.2f, cy + s * 0.5f, cx + s * 0.2f, cy + s * 0.5f, p)
    }

    fun backspace(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint, color: Int) {
        stroke(p, color, s)
        path.reset()
        path.moveTo(cx - s * 0.5f, cy)
        path.lineTo(cx - s * 0.22f, cy - s * 0.34f)
        path.lineTo(cx + s * 0.5f, cy - s * 0.34f)
        path.lineTo(cx + s * 0.5f, cy + s * 0.34f)
        path.lineTo(cx - s * 0.22f, cy + s * 0.34f)
        path.close()
        c.drawPath(path, p)
        val xc = cx + s * 0.12f
        val d = s * 0.13f
        c.drawLine(xc - d, cy - d, xc + d, cy + d, p)
        c.drawLine(xc - d, cy + d, xc + d, cy - d, p)
    }

    fun enter(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint, color: Int, icon: EnterIcon) {
        stroke(p, color, s)
        when (icon) {
            EnterIcon.SEARCH -> {
                c.drawCircle(cx - s * 0.08f, cy - s * 0.08f, s * 0.26f, p)
                c.drawLine(cx + s * 0.12f, cy + s * 0.12f, cx + s * 0.38f, cy + s * 0.38f, p)
            }
            EnterIcon.SEND -> {
                path.reset()
                path.moveTo(cx - s * 0.38f, cy - s * 0.38f)
                path.lineTo(cx + s * 0.42f, cy)
                path.lineTo(cx - s * 0.38f, cy + s * 0.38f)
                path.lineTo(cx - s * 0.24f, cy)
                path.close()
                fill(p, color)
                c.drawPath(path, p)
            }
            EnterIcon.DONE -> {
                path.reset()
                path.moveTo(cx - s * 0.36f, cy)
                path.lineTo(cx - s * 0.1f, cy + s * 0.26f)
                path.lineTo(cx + s * 0.38f, cy - s * 0.28f)
                c.drawPath(path, p)
            }
            EnterIcon.GO, EnterIcon.NEXT -> arrow(c, cx, cy, s, p, true)
            EnterIcon.PREV -> arrow(c, cx, cy, s, p, false)
            EnterIcon.RETURN -> {
                path.reset()
                path.moveTo(cx + s * 0.36f, cy - s * 0.34f)
                path.lineTo(cx + s * 0.36f, cy + s * 0.08f)
                path.lineTo(cx - s * 0.36f, cy + s * 0.08f)
                c.drawPath(path, p)
                path.reset()
                path.moveTo(cx - s * 0.16f, cy - s * 0.12f)
                path.lineTo(cx - s * 0.36f, cy + s * 0.08f)
                path.lineTo(cx - s * 0.16f, cy + s * 0.28f)
                c.drawPath(path, p)
            }
        }
    }

    private fun arrow(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint, right: Boolean) {
        val dir = if (right) 1f else -1f
        c.drawLine(cx - s * 0.38f * dir, cy, cx + s * 0.38f * dir, cy, p)
        path.reset()
        path.moveTo(cx + s * 0.1f * dir, cy - s * 0.28f)
        path.lineTo(cx + s * 0.38f * dir, cy)
        path.lineTo(cx + s * 0.1f * dir, cy + s * 0.28f)
        c.drawPath(path, p)
    }

    fun back(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint, color: Int) {
        stroke(p, color, s)
        arrow(c, cx, cy, s, p, false)
    }

    fun emoji(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint, color: Int) {
        stroke(p, color, s)
        c.drawCircle(cx, cy, s * 0.42f, p)
        oval.set(cx - s * 0.22f, cy - s * 0.18f, cx + s * 0.22f, cy + s * 0.24f)
        c.drawArc(oval, 20f, 140f, false, p)
        fill(p, color)
        c.drawCircle(cx - s * 0.14f, cy - s * 0.1f, s * 0.05f, p)
        c.drawCircle(cx + s * 0.14f, cy - s * 0.1f, s * 0.05f, p)
    }

    fun clipboard(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint, color: Int) {
        stroke(p, color, s)
        oval.set(cx - s * 0.32f, cy - s * 0.36f, cx + s * 0.32f, cy + s * 0.44f)
        c.drawRoundRect(oval, s * 0.08f, s * 0.08f, p)
        oval.set(cx - s * 0.14f, cy - s * 0.46f, cx + s * 0.14f, cy - s * 0.28f)
        fill(p, color)
        c.drawRoundRect(oval, s * 0.05f, s * 0.05f, p)
        stroke(p, color, s)
        c.drawLine(cx - s * 0.16f, cy, cx + s * 0.16f, cy, p)
        c.drawLine(cx - s * 0.16f, cy + s * 0.18f, cx + s * 0.08f, cy + s * 0.18f, p)
    }

    fun gear(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint, color: Int) {
        stroke(p, color, s)
        c.drawCircle(cx, cy, s * 0.14f, p)
        c.drawCircle(cx, cy, s * 0.3f, p)
        for (i in 0 until 8) {
            val a = Math.toRadians(i * 45.0)
            val x1 = cx + (s * 0.3f * Math.cos(a)).toFloat()
            val y1 = cy + (s * 0.3f * Math.sin(a)).toFloat()
            val x2 = cx + (s * 0.43f * Math.cos(a)).toFloat()
            val y2 = cy + (s * 0.43f * Math.sin(a)).toFloat()
            c.drawLine(x1, y1, x2, y2, p)
        }
    }

    fun palette(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint, color: Int) {
        stroke(p, color, s)
        c.drawCircle(cx, cy, s * 0.4f, p)
        fill(p, color)
        oval.set(cx - s * 0.4f, cy - s * 0.4f, cx + s * 0.4f, cy + s * 0.4f)
        c.drawArc(oval, 90f, 180f, true, p)
    }

    fun chevronDown(c: Canvas, cx: Float, cy: Float, s: Float, p: Paint, color: Int) {
        stroke(p, color, s)
        path.reset()
        path.moveTo(cx - s * 0.3f, cy - s * 0.12f)
        path.lineTo(cx, cy + s * 0.18f)
        path.lineTo(cx + s * 0.3f, cy - s * 0.12f)
        c.drawPath(path, p)
    }
}

/** View kecil yang menggambar satu ikon di tengah. */
class IconView(
    context: Context,
    private val draw: (Canvas, Float, Float, Float, Paint) -> Unit,
) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        val s = minOf(width, height) * 0.5f
        draw(canvas, width / 2f, height / 2f, s, paint)
    }
}
