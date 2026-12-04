package com.stayboard.keyboard.ime

import android.inputmethodservice.InputMethodService
import android.os.SystemClock
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import com.stayboard.keyboard.R

class StayboardImeService : InputMethodService(), KeyboardView.OnKeyboardActionListener {

    private lateinit var keyboardView: KeyboardView
    private lateinit var suggestionBar: SuggestionBar

    private val composing = StringBuilder()

    private val suggestEngine: SuggestEngine by lazy {
        val words = resources.openRawResource(R.raw.wordlist_id)
            .bufferedReader().use { it.readLines() }
        SuggestEngine(words)
    }

    private var symbolMode = false

    private enum class ShiftMode { OFF, ON, LOCKED }

    private var shiftMode = ShiftMode.OFF
    private var lastShiftTapTime = 0L

    override fun onCreateInputView(): View {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(android.graphics.Color.parseColor("#14171C"))
        }
        suggestionBar = SuggestionBar(this) { onSuggestionPicked(it) }
        keyboardView = KeyboardView(this)
        keyboardView.setOnKeyboardActionListener(this)
        keyboardView.setLayout(currentRows())
        keyboardView.setShifted(shiftMode != ShiftMode.OFF)
        container.addView(
            suggestionBar,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42))
        )
        container.addView(
            keyboardView,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        return container
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        symbolMode = false
        shiftMode = if (info.initialCapsMode != 0 && isNormalText(info)) ShiftMode.ON else ShiftMode.OFF
        composing.clear()
        suggestionBar.setSuggestions(emptyList())
        keyboardView.setLayout(currentRows())
        keyboardView.setShifted(shiftMode != ShiftMode.OFF)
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

    private fun currentRows(): List<List<Key>> =
        if (symbolMode) KeyboardLayouts.symbols() else KeyboardLayouts.letters()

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
        if (ch.isLetter()) {
            composing.append(ch)
            ic.setComposingText(composing, 1)
            updateSuggestions()
        } else {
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
        suggestionBar.setSuggestions(emptyList())
    }

    private fun updateSuggestions() {
        if (composing.isEmpty()) {
            suggestionBar.setSuggestions(emptyList())
        } else {
            suggestionBar.setSuggestions(suggestEngine.suggest(composing.toString(), 3))
        }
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

    private companion object {
        const val DOUBLE_TAP_MS = 350L
    }
}
