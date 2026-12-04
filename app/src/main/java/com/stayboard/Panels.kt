package com.stayboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.GridView
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView

private fun Context.dpi(v: Float) = (v * resources.displayMetrics.density).toInt()

private fun rounded(color: Int, radius: Float) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = radius
}

private fun pillButton(ctx: Context, theme: KeyboardTheme, label: String, onClick: () -> Unit) = TextView(ctx).apply {
    text = label
    gravity = Gravity.CENTER
    textSize = 14f
    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    setTextColor(theme.text)
    background = rounded(theme.func, ctx.dpi(18f).toFloat())
    setPadding(ctx.dpi(16f), 0, ctx.dpi(16f), 0)
    setOnClickListener { onClick() }
}

/** Tombol yang mengulang aksinya selama ditahan (dipakai untuk backspace di panel). */
@SuppressLint("ClickableViewAccessibility")
private fun View.repeatWhileHeld(action: () -> Unit) {
    val handler = Handler(Looper.getMainLooper())
    val repeat = object : Runnable {
        override fun run() {
            action()
            handler.postDelayed(this, 60L)
        }
    }
    setOnTouchListener { v, e ->
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                v.isPressed = true
                action()
                handler.postDelayed(repeat, 400L)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                v.isPressed = false
                handler.removeCallbacks(repeat)
            }
        }
        true
    }
}

class EmojiPanel(
    context: Context,
    private val theme: KeyboardTheme,
    private val prefs: Prefs,
    private val listener: Listener,
) : LinearLayout(context) {

    interface Listener {
        fun onEmoji(emoji: String)
        fun onPanelBackspace()
        fun onPanelClose()
        fun onPanelKeyPress()
    }

    private val grid = GridView(context)
    private val tabs = LinearLayout(context)
    private var items: List<String> = emptyList()

    init {
        orientation = VERTICAL
        setBackgroundColor(theme.bg)

        val scroller = HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false }
        tabs.orientation = HORIZONTAL
        scroller.addView(tabs)
        addView(scroller, LayoutParams(LayoutParams.MATCH_PARENT, context.dpi(46f)))

        grid.numColumns = GridView.AUTO_FIT
        grid.columnWidth = context.dpi(46f)
        grid.stretchMode = GridView.STRETCH_COLUMN_WIDTH
        grid.isVerticalScrollBarEnabled = false
        grid.setOnItemClickListener { _, _, pos, _ ->
            val e = items.getOrNull(pos) ?: return@setOnItemClickListener
            listener.onPanelKeyPress()
            prefs.addRecentEmoji(e)
            listener.onEmoji(e)
        }
        addView(grid, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        val bottom = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(context.dpi(8f), context.dpi(4f), context.dpi(8f), context.dpi(6f))
        }
        bottom.addView(
            pillButton(context, theme, "ABC") { listener.onPanelClose() },
            LayoutParams(LayoutParams.WRAP_CONTENT, context.dpi(38f)),
        )
        bottom.addView(View(context), LayoutParams(0, 1, 1f))
        val del = IconView(context) { c, cx, cy, s, p -> Icons.backspace(c, cx, cy, s, p, theme.text) }
        del.background = rounded(theme.func, context.dpi(18f).toFloat())
        del.repeatWhileHeld {
            listener.onPanelKeyPress()
            listener.onPanelBackspace()
        }
        bottom.addView(del, LayoutParams(context.dpi(64f), context.dpi(38f)))
        addView(bottom, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        buildTabs()
        select(if (prefs.recentEmoji.isEmpty()) 1 else 0)
    }

    private fun buildTabs() {
        val icons = listOf(Emojis.RECENT_ICON) + Emojis.CATEGORIES.map { it.first }
        icons.forEachIndexed { i, icon ->
            val tv = TextView(context).apply {
                text = icon
                textSize = 20f
                gravity = Gravity.CENTER
                setOnClickListener { select(i) }
            }
            tabs.addView(tv, LayoutParams(context.dpi(48f), LayoutParams.MATCH_PARENT))
        }
    }

    private fun select(index: Int) {
        for (i in 0 until tabs.childCount) {
            val v = tabs.getChildAt(i)
            v.background = if (i == index) rounded(theme.func, context.dpi(14f).toFloat()) else null
        }
        items = if (index == 0) prefs.recentEmoji else Emojis.CATEGORIES[index - 1].second
        grid.adapter = EmojiAdapter(items)
    }

    private inner class EmojiAdapter(val data: List<String>) : BaseAdapter() {
        override fun getCount() = data.size
        override fun getItem(position: Int): Any = data[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val tv = (convertView as? TextView) ?: TextView(context).apply {
                gravity = Gravity.CENTER
                textSize = 26f
                layoutParams = AbsListView.LayoutParams(AbsListView.LayoutParams.MATCH_PARENT, context.dpi(50f))
            }
            tv.text = data[position]
            return tv
        }
    }
}

class ClipboardPanel(
    context: Context,
    private val theme: KeyboardTheme,
    private val history: ClipboardHistory,
    private val listener: Listener,
) : LinearLayout(context) {

    interface Listener {
        fun onClipPaste(text: String)
        fun onPanelClose()
    }

    private val grid = GridView(context)
    private val empty = TextView(context)
    private var items: List<String> = emptyList()

    init {
        orientation = VERTICAL
        setBackgroundColor(theme.bg)

        val top = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(context.dpi(4f), 0, context.dpi(8f), 0)
        }
        val back = IconView(context) { c, cx, cy, s, p -> Icons.back(c, cx, cy, s * 0.9f, p, theme.text) }
        back.setOnClickListener { listener.onPanelClose() }
        top.addView(back, LayoutParams(context.dpi(48f), context.dpi(46f)))
        top.addView(TextView(context).apply {
            text = "Papan klip"
            textSize = 16f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(theme.text)
        }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        top.addView(TextView(context).apply {
            text = "Hapus semua"
            textSize = 14f
            setTextColor(theme.accent)
            setPadding(context.dpi(12f), context.dpi(10f), context.dpi(12f), context.dpi(10f))
            setOnClickListener {
                history.clear()
                refresh()
            }
        })
        addView(top, LayoutParams(LayoutParams.MATCH_PARENT, context.dpi(46f)))

        grid.numColumns = 2
        grid.horizontalSpacing = context.dpi(8f)
        grid.verticalSpacing = context.dpi(8f)
        grid.setPadding(context.dpi(10f), context.dpi(4f), context.dpi(10f), context.dpi(10f))
        grid.clipToPadding = false
        grid.setOnItemClickListener { _, _, pos, _ -> items.getOrNull(pos)?.let { listener.onClipPaste(it) } }
        grid.setOnItemLongClickListener { _, _, pos, _ ->
            items.getOrNull(pos)?.let {
                history.remove(it)
                refresh()
            }
            true
        }
        addView(grid, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        empty.text = "Teks yang kamu salin akan muncul di sini.\nTekan lama item untuk menghapusnya."
        empty.gravity = Gravity.CENTER
        empty.textSize = 14f
        empty.setTextColor(theme.hint)
        addView(empty, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        refresh()
    }

    private fun refresh() {
        items = history.items()
        grid.adapter = ClipAdapter(items)
        grid.visibility = if (items.isEmpty()) View.GONE else View.VISIBLE
        empty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
    }

    private inner class ClipAdapter(val data: List<String>) : BaseAdapter() {
        override fun getCount() = data.size
        override fun getItem(position: Int): Any = data[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val tv = (convertView as? TextView) ?: TextView(context).apply {
                textSize = 14f
                maxLines = 3
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(theme.text)
                background = rounded(theme.key, context.dpi(12f).toFloat())
                setPadding(context.dpi(12f), context.dpi(10f), context.dpi(12f), context.dpi(10f))
                minHeight = context.dpi(64f)
            }
            tv.text = data[position]
            return tv
        }
    }
}
