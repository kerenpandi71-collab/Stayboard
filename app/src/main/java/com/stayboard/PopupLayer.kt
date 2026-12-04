package com.stayboard

import android.content.Context
import android.graphics.Canvas
import android.view.View

/**
 * View transparan yang menutupi toolbar + keyboard dan hanya menggambar pop-up
 * (preview huruf & karakter alternatif). Tidak menerima sentuhan.
 */
class PopupLayer(context: Context, private val keyboard: KeyboardView) : View(context) {
    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onDraw(canvas: Canvas) {
        if (keyboard.visibility != VISIBLE) return
        var dx = keyboard.left.toFloat()
        var dy = keyboard.top.toFloat()
        var parent = keyboard.parent as? View
        while (parent != null && parent !== this.parent) {
            dx += parent.left
            dy += parent.top
            parent = parent.parent as? View
        }
        canvas.save()
        canvas.translate(dx, dy)
        keyboard.drawPopups(canvas)
        canvas.restore()
    }
}
