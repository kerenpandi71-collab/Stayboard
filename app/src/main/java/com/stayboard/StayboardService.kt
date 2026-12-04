package com.stayboard

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.LinearLayout

class StayboardService : InputMethodService(),
    KeyboardView.Listener,
    SuggestionStripView.Listener,
    EmojiPanel.Listener,
    ClipboardPanel.Listener {

    private lateinit var prefs: Prefs
    private lateinit var suggest: Suggest
    private lateinit var clipHistory: ClipboardHistory
    private var theme: KeyboardTheme = KeyboardTheme.light()

    private var container: FrameLayout? = null
    private var keyboardArea: LinearLayout? = null
    private var strip: SuggestionStripView? = null
    private var kb: KeyboardView? = null
    private var panel: View? = null
    private var popupLayer: View? = null
    private var vibrator: Vibrator? = null

    private val composing = StringBuilder()
    private var composingEnabled = false
    private var learningEnabled = true
    private var enterAction = EditorInfo.IME_ACTION_NONE
    private var lastSpaceTime = 0L

    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener { captureClip() }

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        suggest = Suggest(this)
        clipHistory = ClipboardHistory(this)
        try {
            (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).addPrimaryClipChangedListener(clipListener)
        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        try {
            (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).removePrimaryClipChangedListener(clipListener)
        } catch (_: Exception) {
        }
        super.onDestroy()
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onCreateInputView(): View {
        theme = KeyboardTheme.resolve(this, prefs)
        val root = FrameLayout(this)
        val area = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val s = SuggestionStripView(this).also { it.listener = this }
        val k = KeyboardView(this, prefs).also {
            it.listener = this
            it.spaceLabel = "Indonesia"
        }
        area.addView(s, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, s.preferredHeight()))
        area.addView(k, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(area, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val layer = PopupLayer(this, k)
        k.popupLayer = layer
        root.addView(layer, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        popupLayer = layer
        container = root
        keyboardArea = area
        strip = s
        kb = k
        applyTheme()
        return root
    }

    private fun applyTheme() {
        container?.setBackgroundColor(theme.bg)
        strip?.theme = theme
        kb?.theme = theme
        @Suppress("DEPRECATION")
        window?.window?.let { w ->
            w.navigationBarColor = theme.bg
            if (Build.VERSION.SDK_INT >= 26) {
                val flag = View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
                val dv = w.decorView
                dv.systemUiVisibility = if (theme.dark) dv.systemUiVisibility and flag.inv() else dv.systemUiVisibility or flag
            }
        }
    }

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        theme = KeyboardTheme.resolve(this, prefs)
        applyTheme()
        showKeyboardArea()
        composing.clear()
        lastSpaceTime = 0L

        val cls = info.inputType and InputType.TYPE_MASK_CLASS
        val variation = info.inputType and InputType.TYPE_MASK_VARIATION
        val password = (cls == InputType.TYPE_CLASS_TEXT && variation in setOf(
            InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
        )) || (cls == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD)
        val noSuggest = (info.inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0 ||
            variation in setOf(
                InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
                InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
                InputType.TYPE_TEXT_VARIATION_URI,
                InputType.TYPE_TEXT_VARIATION_FILTER,
            )
        learningEnabled = !password
        composingEnabled = cls == InputType.TYPE_CLASS_TEXT && !password && !noSuggest && prefs.suggestions

        val k = kb ?: return
        k.setLayout(
            when (cls) {
                InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_PHONE, InputType.TYPE_CLASS_DATETIME -> LayoutId.NUMPAD
                else -> LayoutId.ALPHA
            }
        )
        k.resetShift()
        computeEnter(info)
        updateSuggestions()
        updateShift()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        commitComposing(false)
        showKeyboardArea()
    }

    private fun computeEnter(info: EditorInfo) {
        val action = info.imeOptions and EditorInfo.IME_MASK_ACTION
        val noAction = (info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0
        enterAction = if (noAction) EditorInfo.IME_ACTION_NONE else action
        kb?.enterIcon = when (enterAction) {
            EditorInfo.IME_ACTION_GO -> EnterIcon.GO
            EditorInfo.IME_ACTION_SEARCH -> EnterIcon.SEARCH
            EditorInfo.IME_ACTION_SEND -> EnterIcon.SEND
            EditorInfo.IME_ACTION_NEXT -> EnterIcon.NEXT
            EditorInfo.IME_ACTION_DONE -> EnterIcon.DONE
            EditorInfo.IME_ACTION_PREVIOUS -> EnterIcon.PREV
            else -> EnterIcon.RETURN
        }
    }

    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int, candidatesEnd: Int,
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        if (composing.isNotEmpty() && (candidatesEnd < 0 || newSelStart != candidatesEnd || newSelEnd != candidatesEnd)) {
            composing.clear()
            currentInputConnection?.finishComposingText()
            updateSuggestions()
        }
        updateShift()
    }

    // ------------------------------------------------------------ helpers

    private fun updateShift() {
        val k = kb ?: return
        val ei = currentInputEditorInfo
        val ic = currentInputConnection
        val caps = prefs.autoCap && ei != null && ic != null && ei.inputType != InputType.TYPE_NULL &&
            ic.getCursorCapsMode(ei.inputType) != 0
        k.updateAutoCaps(caps)
    }

    private fun commitComposing(learn: Boolean) {
        if (composing.isEmpty()) return
        val word = composing.toString()
        composing.clear()
        currentInputConnection?.finishComposingText()
        if (learn && learningEnabled) suggest.learn(word)
    }

    private fun updateSuggestions() {
        val s = strip ?: return
        if (!composingEnabled || composing.isEmpty()) {
            s.showToolbar()
            return
        }
        val word = composing.toString()
        val preds = suggest.suggest(word, 2)
        if (preds.isEmpty()) s.setSuggestions(listOf("", word, ""))
        else s.setSuggestions(listOf(word, preds[0], preds.getOrNull(1) ?: ""))
    }

    private fun isWordChar(text: String) =
        text.isNotEmpty() && text.codePointCount(0, text.length) == 1 && Character.isLetterOrDigit(text.codePointAt(0))

    private fun handleDelete() {
        val ic = currentInputConnection ?: return
        if (composing.isNotEmpty()) {
            composing.deleteCharAt(composing.length - 1)
            if (composing.isEmpty()) ic.commitText("", 1) else ic.setComposingText(composing, 1)
            updateSuggestions()
        } else {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
        }
    }

    private fun showKeyboardArea() {
        panel?.let { container?.removeView(it) }
        panel = null
        keyboardArea?.visibility = View.VISIBLE
        popupLayer?.visibility = View.VISIBLE
    }

    private fun showPanel(v: View) {
        commitComposing(true)
        updateSuggestions()
        val root = container ?: return
        panel?.let { root.removeView(it) }
        panel = v
        keyboardArea?.visibility = View.INVISIBLE
        popupLayer?.visibility = View.GONE
        root.addView(v, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    private fun captureClip() {
        try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = cm.primaryClip ?: return
            if (clip.itemCount > 0) {
                val t = clip.getItemAt(0).coerceToText(this)?.toString()
                if (!t.isNullOrBlank()) clipHistory.add(t)
            }
        } catch (_: Exception) {
        }
    }

    @Suppress("DEPRECATION")
    private fun vibrate() {
        val v = vibrator ?: (getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)?.also { vibrator = it } ?: return
        if (!v.hasVibrator()) return
        if (Build.VERSION.SDK_INT >= 26) {
            v.vibrate(VibrationEffect.createOneShot(12L, if (v.hasAmplitudeControl()) 70 else VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            v.vibrate(12L)
        }
    }

    // ------------------------------------------------------------ KeyboardView.Listener

    override fun onKeyPress() {
        if (prefs.haptic) vibrate()
        if (prefs.sound) (getSystemService(Context.AUDIO_SERVICE) as AudioManager).playSoundEffect(AudioManager.FX_KEY_CLICK, -1f)
    }

    override fun onText(text: String) {
        val ic = currentInputConnection ?: return
        if (composingEnabled && (isWordChar(text) || (text == "'" && composing.isNotEmpty()))) {
            composing.append(text)
            ic.setComposingText(composing, 1)
        } else {
            ic.beginBatchEdit()
            commitComposing(true)
            ic.commitText(text, 1)
            ic.endBatchEdit()
        }
        lastSpaceTime = 0L
        updateSuggestions()
        // Kapitalisasi otomatis diperbarui di onUpdateSelection, jadi tidak perlu tanya editor di sini.
    }

    override fun onKey(type: KeyType) {
        val ic = currentInputConnection ?: return
        val k = kb
        when (type) {
            KeyType.DELETE -> handleDelete()
            KeyType.SPACE -> {
                val now = SystemClock.uptimeMillis()
                val maybeDouble = prefs.doubleSpacePeriod && composing.isEmpty() && now - lastSpaceTime < 450
                val before = if (maybeDouble) ic.getTextBeforeCursor(2, 0)?.toString() ?: "" else ""
                if (maybeDouble &&
                    before.length == 2 && before[1] == ' ' && before[0].isLetterOrDigit()
                ) {
                    ic.deleteSurroundingText(1, 0)
                    ic.commitText(". ", 1)
                    lastSpaceTime = 0L
                } else {
                    ic.beginBatchEdit()
                    commitComposing(true)
                    ic.commitText(" ", 1)
                    ic.endBatchEdit()
                    lastSpaceTime = now
                }
            }
            KeyType.ENTER -> {
                commitComposing(true)
                when {
                    enterAction in setOf(
                        EditorInfo.IME_ACTION_GO, EditorInfo.IME_ACTION_SEARCH, EditorInfo.IME_ACTION_SEND,
                        EditorInfo.IME_ACTION_NEXT, EditorInfo.IME_ACTION_DONE, EditorInfo.IME_ACTION_PREVIOUS,
                    ) -> ic.performEditorAction(enterAction)
                    currentInputEditorInfo?.inputType == InputType.TYPE_NULL -> sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
                    else -> ic.commitText("\n", 1)
                }
            }
            KeyType.SYMBOLS -> k?.setLayout(LayoutId.SYMBOLS)
            KeyType.SYMBOLS2 -> k?.setLayout(LayoutId.SYMBOLS2)
            KeyType.ALPHA -> k?.setLayout(LayoutId.ALPHA)
            KeyType.EMOJI -> showPanel(EmojiPanel(this, theme, prefs, this))
            else -> {}
        }
        if (type != KeyType.SPACE) lastSpaceTime = 0L
        updateSuggestions()
        if (type == KeyType.ALPHA) updateShift()
    }

    override fun onDeleteWord() {
        val ic = currentInputConnection ?: return
        if (composing.isNotEmpty()) {
            composing.clear()
            ic.commitText("", 1)
        } else {
            val before = ic.getTextBeforeCursor(64, 0)?.toString() ?: return
            if (before.isEmpty()) return
            var i = before.length
            while (i > 0 && before[i - 1].isWhitespace()) i--
            while (i > 0 && !before[i - 1].isWhitespace()) i--
            ic.deleteSurroundingText(before.length - i, 0)
        }
        updateSuggestions()
    }

    override fun onCursorMove(steps: Int) {
        commitComposing(false)
        updateSuggestions()
        val code = if (steps > 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT
        repeat(kotlin.math.abs(steps)) { sendDownUpKeyEvents(code) }
    }

    override fun onSpaceLongPress() {
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
    }

    // ------------------------------------------------------------ SuggestionStripView.Listener

    override fun onSuggestionPicked(word: String) {
        val ic = currentInputConnection ?: return
        ic.commitText("$word ", 1)
        composing.clear()
        if (learningEnabled) suggest.learn(word)
        updateSuggestions()
    }

    override fun onToolbarAction(action: ToolbarAction) {
        onKeyPress()
        when (action) {
            ToolbarAction.EMOJI -> showPanel(EmojiPanel(this, theme, prefs, this))
            ToolbarAction.CLIPBOARD -> {
                captureClip()
                showPanel(ClipboardPanel(this, theme, clipHistory, this))
            }
            ToolbarAction.THEME -> {
                prefs.theme = if (theme.dark) 1 else 2
                theme = KeyboardTheme.resolve(this, prefs)
                applyTheme()
            }
            ToolbarAction.SETTINGS -> {
                requestHideSelf(0)
                startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            ToolbarAction.HIDE -> requestHideSelf(0)
        }
    }

    // ------------------------------------------------------------ Panels

    override fun onEmoji(emoji: String) {
        currentInputConnection?.commitText(emoji, 1)
    }

    override fun onPanelBackspace() = handleDelete()

    override fun onPanelClose() {
        showKeyboardArea()
        updateShift()
    }

    override fun onPanelKeyPress() = onKeyPress()

    override fun onClipPaste(text: String) {
        currentInputConnection?.commitText(text, 1)
        showKeyboardArea()
        updateShift()
    }
}
