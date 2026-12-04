package com.stayboard.keyboard.ime

import android.inputmethodservice.InputMethodService
import android.os.SystemClock
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo

class StayboardImeService : InputMethodService(), KeyboardView.OnKeyboardActionListener {

    private lateinit var keyboardView: KeyboardView

    private var symbolMode = false

    private enum class ShiftMode { OFF, ON, LOCKED }

    private var shiftMode = ShiftMode.OFF
    private var lastShiftTapTime = 0L

    override fun onCreateInputView(): View {
        keyboardView = KeyboardView(this)
        keyboardView.setOnKeyboardActionListener(this)
        keyboardView.setLayout(currentRows())
        keyboardView.setShifted(shiftMode != ShiftMode.OFF)
        return keyboardView
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        symbolMode = false
        shiftMode = if (info.initialCapsMode != 0 && isNormalText(info)) ShiftMode.ON else ShiftMode.OFF
        keyboardView.setLayout(currentRows())
        keyboardView.setShifted(shiftMode != ShiftMode.OFF)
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
        symbolMode = !symbolMode
        keyboardView.setLayout(currentRows())
    }

    private fun handleBackspace() {
        currentInputConnection?.deleteSurroundingText(1, 0)
    }

    private fun handleEnter() {
        val info = currentInputEditorInfo
        val action = (info?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION
        when (action) {
            EditorInfo.IME_ACTION_GO,
            EditorInfo.IME_ACTION_SEARCH,
            EditorInfo.IME_ACTION_SEND,
            EditorInfo.IME_ACTION_NEXT,
            EditorInfo.IME_ACTION_DONE -> currentInputConnection?.performEditorAction(action)
            else -> sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        }
    }

    private fun handleSpace() {
        val ic = currentInputConnection ?: return
        ic.commitText(" ", 1)
        val before = ic.getTextBeforeCursor(2, 0)
        if (before == ". " || before == "! " || before == "? ") {
            shiftMode = ShiftMode.ON
            keyboardView.setShifted(true)
        }
    }

    private fun handleCharacter(code: Int, text: String) {
        val ic = currentInputConnection ?: return
        val committed = if (text.isNotEmpty()) text else String(Character.toChars(code))
        ic.commitText(committed, 1)
        if (!symbolMode && shiftMode != ShiftMode.LOCKED) {
            shiftMode = ShiftMode.OFF
            keyboardView.setShifted(false)
        }
    }

    private fun isNormalText(info: EditorInfo): Boolean {
        val inputType = info.inputType
        val flags = inputType and InputType.TYPE_MASK_FLAGS
        if (flags and InputType.TYPE_TEXT_FLAG_NO_AUTO_CAPS != 0) return false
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

    private companion object {
        const val DOUBLE_TAP_MS = 350L
    }
}
