package com.stayboard.keyboard.ime

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.os.SystemClock
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.stayboard.keyboard.MainActivity
import com.stayboard.keyboard.R

class StayboardImeService : InputMethodService(), KeyboardView.OnKeyboardActionListener {

    private lateinit var rootLayout: FrameLayout
    private lateinit var normalLayout: LinearLayout
    private lateinit var floatingPanel: LinearLayout
    private lateinit var keyboardView: KeyboardView
    private lateinit var suggestionBar: SuggestionBar
    private lateinit var toolbar: KeyboardToolbar
    private lateinit var clipboardPanel: ClipboardPanel

    private val prefs by lazy {
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
    }

    private val clipboardStore by lazy { ClipboardStore(prefs) }

    private val composing = StringBuilder()

    private val suggestEngine: SuggestEngine by lazy {
        val words = resources.openRawResource(R.raw.wordlist_id)
            .bufferedReader().use { it.readLines() }
        SuggestEngine(words)
    }

    private var symbolMode = false
    private var heightIndex = 1
    private var numberRowEnabled = false
    private var floatingMode = false
    private var terminalMode = false

    private enum class ShiftMode { OFF, ON, LOCKED }

    private var shiftMode = ShiftMode.OFF
    private var lastShiftTapTime = 0L

    override fun onCreateInputView(): View {
        heightIndex = prefs.getInt(KEY_HEIGHT_INDEX, 1)
        numberRowEnabled = prefs.getBoolean(KEY_NUMBER_ROW, false)
        floatingMode = false

        rootLayout = FrameLayout(this)
        rootLayout.setBackgroundColor(android.graphics.Color.parseColor("#14171C"))

        toolbar = KeyboardToolbar(
            this,
            onResize = { cycleKeyboardHeight() },
            onToggleNumberRow = { toggleNumberRow() },
            onToggleClipboard = { toggleClipboard() },
            onToggleFloating = { setFloatingMode(true) },
            onOpenSettings = { openSettings() }
        )
        toolbar.setNumberRowActive(numberRowEnabled)

        clipboardPanel = ClipboardPanel(this) { pasteClipboardItem(it) }
        clipboardPanel.visibility = View.GONE

        suggestionBar = SuggestionBar(this) { onSuggestionPicked(it) }

        keyboardView = KeyboardView(this)
        keyboardView.setOnKeyboardActionListener(this)
        keyboardView.setHeightFactor(HEIGHT_FACTORS[heightIndex])
        keyboardView.setLayout(currentRows())
        keyboardView.setShifted(shiftMode != ShiftMode.OFF)

        normalLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(android.graphics.Color.parseColor("#14171C"))
        }
        normalLayout.addView(
            toolbar,
            linearParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40))
        )
        normalLayout.addView(
            clipboardPanel,
            linearParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        normalLayout.addView(
            suggestionBar,
            linearParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42))
        )
        normalLayout.addView(
            keyboardView,
            linearParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        floatingPanel = buildFloatingPanel()

        rootLayout.addView(
            normalLayout,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            )
        )
        rootLayout.addView(
            floatingPanel,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        floatingPanel.visibility = View.GONE

        return rootLayout
    }

    private fun buildFloatingPanel(): LinearLayout {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(android.graphics.Color.parseColor("#14171C"))
        }

        val dragBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(android.graphics.Color.parseColor("#3B4250"))
        }
        val handle = TextView(this).apply {
            text = "⠿ geser"
            setTextColor(android.graphics.Color.parseColor("#C7CDD8"))
            textSize = 14f
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        val dock = TextView(this).apply {
            text = "✕"
            setTextColor(android.graphics.Color.parseColor("#C7CDD8"))
            textSize = 16f
            setPadding(dp(14), dp(8), dp(14), dp(8))
            setOnClickListener { setFloatingMode(false) }
        }
        dragBar.addView(
            handle,
            linearParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        dragBar.addView(
            dock,
            linearParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        panel.addView(
            dragBar,
            linearParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        setupPanelDrag(dragBar, panel)
        return panel
    }

    private fun setupPanelDrag(handle: View, panel: View) {
        var lastX = 0f
        var lastY = 0f
        handle.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    lastX = event.rawX
                    lastY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val maxX = (rootLayout.width - panel.width).coerceAtLeast(0).toFloat()
                    val maxY = (rootLayout.height - panel.height).coerceAtLeast(0).toFloat()
                    panel.translationX = (panel.translationX + event.rawX - lastX).coerceIn(0f, maxX)
                    panel.translationY = (panel.translationY + event.rawY - lastY).coerceIn(0f, maxY)
                    lastX = event.rawX
                    lastY = event.rawY
                    true
                }
                else -> false
            }
        }
    }

    private fun setFloatingMode(enabled: Boolean) {
        if (floatingMode == enabled) return
        finishComposing()
        floatingMode = enabled
        (keyboardView.parent as? ViewGroup)?.removeView(keyboardView)
        if (enabled) {
            normalLayout.visibility = View.GONE
            floatingPanel.visibility = View.VISIBLE
            floatingPanel.addView(
                keyboardView,
                linearParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )
            rootLayout.post {
                rootLayout.layoutParams.height =
                    (resources.displayMetrics.heightPixels * 0.5f).toInt()
                floatingPanel.layoutParams.width =
                    (resources.displayMetrics.widthPixels * 0.72f).toInt()
                rootLayout.requestLayout()
                floatingPanel.post {
                    floatingPanel.translationX =
                        (rootLayout.width - floatingPanel.width).coerceAtLeast(0).toFloat()
                    floatingPanel.translationY =
                        (rootLayout.height - floatingPanel.height).coerceAtLeast(0) * 0.55f
                }
            }
        } else {
            floatingPanel.visibility = View.GONE
            floatingPanel.translationX = 0f
            floatingPanel.translationY = 0f
            rootLayout.layoutParams.height = ViewGroup.LayoutParams.WRAP_CONTENT
            normalLayout.addView(
                keyboardView,
                3,
                linearParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )
            normalLayout.visibility = View.VISIBLE
            rootLayout.requestLayout()
        }
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        symbolMode = false
        terminalMode = isTerminalLike(info)
        shiftMode =
            if (!terminalMode && info.initialCapsMode != 0 && isNormalText(info)) ShiftMode.ON else ShiftMode.OFF
        composing.clear()
        suggestionBar.setSuggestions(emptyList())
        suggestionBar.visibility = if (terminalMode) View.GONE else View.VISIBLE
        keyboardView.setLayout(currentRows())
        keyboardView.setShifted(shiftMode != ShiftMode.OFF)
        sniffClipboard()
    }

    override fun onFinishInput() {
        composing.clear()
        if (::suggestionBar.isInitialized) suggestionBar.setSuggestions(emptyList())
        super.onFinishInput()
    }

    override fun onUpdateSelection(
        oldSelStart: Int,
        oldSelEnd: Int,
        newSelStart: Int,
        newSelEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int,
    ) {
        super.onUpdateSelection(
            oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd
        )
        if (candidatesStart < 0 && composing.isNotEmpty()) {
            composing.clear()
            suggestionBar.setSuggestions(emptyList())
        }
    }

    override fun onKey(code: Int, text: String) {
        when (code) {
            Codes.SHIFT -> toggleShift()
            Codes.MODE_CHANGE -> switchMode()
            Codes.BACKSPACE -> handleBackspace()
            Codes.ENTER -> handleEnter()
            Codes.SPACE -> handleSpace()
            else -> handleCharacter(code, text)
        }
    }

    private fun currentRows(): List<List<Key>> {
        val base = if (symbolMode) KeyboardLayouts.symbols() else KeyboardLayouts.letters()
        return if (numberRowEnabled && !symbolMode) {
            listOf(KeyboardLayouts.digitRow()) + base
        } else {
            base
        }
    }

    private fun toggleShift() {
        val now = SystemClock.uptimeMillis()
        shiftMode = when {
            shiftMode == ShiftMode.LOCKED -> ShiftMode.OFF
            shiftMode == ShiftMode.ON && now - lastShiftTapTime < DOUBLE_TAP_MS -> ShiftMode.LOCKED
            shiftMode == ShiftMode.ON -> ShiftMode.OFF
            else -> ShiftMode.ON
        }
        lastShiftTapTime = now
        keyboardView.setShifted(shiftMode != ShiftMode.OFF)
    }

    private fun switchMode() {
        finishComposing()
        symbolMode = !symbolMode
        keyboardView.setLayout(currentRows())
    }

    private fun handleBackspace() {
        if (terminalMode) {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
            return
        }
        val ic = currentInputConnection ?: return
        if (composing.isNotEmpty()) {
            composing.deleteCharAt(composing.length - 1)
            if (composing.isEmpty()) {
                ic.setComposingText("", 1)
                ic.finishComposingText()
                suggestionBar.setSuggestions(emptyList())
            } else {
                ic.setComposingText(composing, 1)
                updateSuggestions()
            }
        } else {
            ic.deleteSurroundingText(1, 0)
        }
    }

    private fun handleEnter() {
        if (terminalMode) {
            finishComposing()
            sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
            return
        }
        val info = currentInputEditorInfo
        val action = (info?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION
        when (action) {
            EditorInfo.IME_ACTION_GO,
            EditorInfo.IME_ACTION_SEARCH,
            EditorInfo.IME_ACTION_SEND,
            EditorInfo.IME_ACTION_NEXT,
            EditorInfo.IME_ACTION_DONE -> {
                finishComposing()
                currentInputConnection?.performEditorAction(action)
            }
            else -> {
                finishComposing()
                sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
            }
        }
    }

    private fun handleSpace() {
        val ic = currentInputConnection ?: return
        if (terminalMode) {
            ic.commitText(" ", 1)
            return
        }
        applyAutoCorrection()
        finishComposing()
        ic.commitText(" ", 1)
        val before = ic.getTextBeforeCursor(2, 0)
        if (before == ". " || before == "! " || before == "? ") {
            shiftMode = ShiftMode.ON
            keyboardView.setShifted(true)
        }
    }

    private fun handleCharacter(code: Int, text: String) {
        val ic = currentInputConnection ?: return
        val ch = if (text.isNotEmpty()) text[0] else code.toChar()
        if (!terminalMode && ch.isLetter()) {
            composing.append(ch)
            ic.setComposingText(composing, 1)
            updateSuggestions()
        } else {
            if (!terminalMode) applyAutoCorrection()
            finishComposing()
            ic.commitText(ch.toString(), 1)
        }
        if (!symbolMode && shiftMode != ShiftMode.LOCKED) {
            shiftMode = ShiftMode.OFF
            keyboardView.setShifted(false)
        }
    }

    private fun onSuggestionPicked(word: String) {
        val ic = currentInputConnection ?: return
        composing.clear()
        composing.append(word)
        ic.setComposingText(composing, 1)
        finishComposing()
    }

    private fun applyAutoCorrection() {
        if (composing.isEmpty()) return
        val correction = suggestEngine.bestCorrection(composing.toString()) ?: return
        currentInputConnection?.setComposingText(correction, 1)
        composing.clear()
        composing.append(correction)
    }

    private fun finishComposing() {
        composing.clear()
        currentInputConnection?.finishComposingText()
        if (::suggestionBar.isInitialized) suggestionBar.setSuggestions(emptyList())
    }

    private fun updateSuggestions() {
        if (composing.isEmpty()) {
            suggestionBar.setSuggestions(emptyList())
        } else {
            suggestionBar.setSuggestions(suggestEngine.suggest(composing.toString(), 3))
        }
    }

    private fun cycleKeyboardHeight() {
        heightIndex = (heightIndex + 1) % HEIGHT_FACTORS.size
        prefs.edit().putInt(KEY_HEIGHT_INDEX, heightIndex).apply()
        keyboardView.setHeightFactor(HEIGHT_FACTORS[heightIndex])
    }

    private fun toggleNumberRow() {
        numberRowEnabled = !numberRowEnabled
        prefs.edit().putBoolean(KEY_NUMBER_ROW, numberRowEnabled).apply()
        toolbar.setNumberRowActive(numberRowEnabled)
        keyboardView.setLayout(currentRows())
    }

    private fun toggleClipboard() {
        if (clipboardPanel.visibility == View.VISIBLE) {
            clipboardPanel.visibility = View.GONE
        } else {
            clipboardPanel.setItems(clipboardStore.items())
            clipboardPanel.visibility = View.VISIBLE
        }
    }

    private fun sniffClipboard() {
        try {
            val clipboardManager = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = clipboardManager.primaryClip ?: return
            if (clip.itemCount == 0) return
            val text = clip.getItemAt(0).coerceToText(this)?.toString() ?: return
            if (clipboardStore.add(text)) {
                clipboardPanel.setItems(clipboardStore.items())
            }
        } catch (_: Exception) {
        }
    }

    private fun pasteClipboardItem(raw: String) {
        finishComposing()
        currentInputConnection?.commitText(raw.replace("\\n", "\n"), 1)
        clipboardPanel.visibility = View.GONE
    }

    private fun openSettings() {
        val intent = Intent(this, MainActivity::class.java)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(intent)
    }

    private fun isTerminalLike(info: EditorInfo): Boolean {
        val inputType = info.inputType
        val cls = inputType and InputType.TYPE_MASK_CLASS
        if (cls == 0) return true
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        return cls == InputType.TYPE_CLASS_TEXT &&
            variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
    }

    private fun isNormalText(info: EditorInfo): Boolean {
        val inputType = info.inputType
        return when (inputType and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_TEXT -> {
                val variation = inputType and InputType.TYPE_MASK_VARIATION
                variation != InputType.TYPE_TEXT_VARIATION_PASSWORD &&
                    variation != InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD &&
                    variation != InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            }
            else -> false
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun linearParams(width: Int, height: Int): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(width, height)

    private fun linearParams(width: Int, height: Int, weight: Float): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(width, height, weight)

    private companion object {
        const val DOUBLE_TAP_MS = 350L
        const val PREFS_NAME = "stayboard_prefs"
        const val KEY_HEIGHT_INDEX = "height_index"
        const val KEY_NUMBER_ROW = "number_row"
        val HEIGHT_FACTORS = floatArrayOf(0.85f, 1.0f, 1.15f)
    }
}
