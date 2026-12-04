package com.stayboard

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.PointF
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
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.LinearLayout

class StayboardService : InputMethodService(),
    KeyboardView.Listener,
    SuggestionStripView.Listener,
    EmojiPanel.Listener,
    ClipboardPanel.Listener {

    private class Done(val typed: String, val final: String)
    private class Correction(val original: String, val corrected: String, val sep: String)

    private lateinit var prefs: Prefs
    private lateinit var dict: Dictionary
    private lateinit var decoder: GestureDecoder
    private lateinit var clipHistory: ClipboardHistory
    private var theme: KeyboardTheme = KeyboardTheme.light()

    private var container: FrameLayout? = null
    private var keyboardArea: LinearLayout? = null
    private var strip: SuggestionStripView? = null
    private var kb: KeyboardView? = null
    private var panel: View? = null
    private var popupLayer: View? = null
    private var vibrator: Vibrator? = null

    // Kata yang sedang diketik (digarisbawahi di editor).
    private val composing = StringBuilder()
    private var composingFromGesture = false
    private var gestureAlts: List<String> = emptyList()
    private var composingPrev: String? = null

    private var prevWord: String? = null
    private var prevDirty = true
    private var lastCorrection: Correction? = null

    private var composingEnabled = false
    private var learningEnabled = true
    private var enterAction = EditorInfo.IME_ACTION_NONE
    private var lastSpaceTime = 0L
    private var selEnd = 0
    private var seenDictReset = 0L

    private var swipeText = ""
    private var swipeAnchor = 0

    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener { captureClip() }

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        dict = Dictionary(this)
        dict.loadAsync()
        decoder = GestureDecoder(dict)
        clipHistory = ClipboardHistory(this)
        seenDictReset = prefs.userDictResetAt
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
        dict.user.flush()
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
        // Lapisan pop-up tidak boleh MATCH_PARENT di dalam root WRAP_CONTENT:
        // itu membuat view input terukur setinggi layar sehingga keyboard
        // tampak nempel di atas dengan ruang kosong di bawah.
        root.addView(layer, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        area.addOnLayoutChangeListener { _, _, top, _, bottom, _, _, _, _ ->
            val h = bottom - top
            if (layer.layoutParams.height != h) {
                layer.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, h)
            }
        }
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
        if (prefs.userDictResetAt > seenDictReset) {
            seenDictReset = prefs.userDictResetAt
            dict.user.clearMemory()
        }
        resetComposingState()
        prevDirty = true
        lastCorrection = null
        lastSpaceTime = 0L
        selEnd = info.initialSelEnd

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
        k.reload()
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
        currentInputConnection?.let { finishWord(it, false) }
        resetComposingState()
        showKeyboardArea()
        dict.user.flush()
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
        selEnd = newSelEnd
        if (composing.isNotEmpty()) {
            if (candidatesEnd < 0 || newSelStart != candidatesEnd || newSelEnd != candidatesEnd) {
                resetComposingState()
                currentInputConnection?.finishComposingText()
                prevDirty = true
                updateSuggestions()
            }
        } else {
            prevDirty = true
        }
        updateShift()
    }

    // ------------------------------------------------------------ helpers

    private fun resetComposingState() {
        composing.clear()
        composingFromGesture = false
        gestureAlts = emptyList()
        composingPrev = null
    }

    private fun updateShift() {
        val k = kb ?: return
        val ei = currentInputEditorInfo
        val ic = currentInputConnection
        val caps = prefs.autoCap && ei != null && ic != null && ei.inputType != InputType.TYPE_NULL &&
            ic.getCursorCapsMode(ei.inputType) != 0
        k.updateAutoCaps(caps)
    }

    /** Kata sebelum kursor (untuk prediksi), atau null di awal kalimat. */
    private fun readPrev(): String? {
        if (!prevDirty) return prevWord
        prevDirty = false
        val text = currentInputConnection?.getTextBeforeCursor(48, 0)?.toString()
        prevWord = null
        if (text.isNullOrEmpty() || !text.last().isWhitespace()) return null
        val trimmed = text.trimEnd()
        if (trimmed.isEmpty() || trimmed.last() in ".!?\n") return null
        val last = trimmed.substringAfterLast(' ').substringAfterLast('\n')
        if (last.isNotEmpty() && last.all { it.isLetter() || it == '\'' || it == '-' }) prevWord = last.lowercase()
        return prevWord
    }

    /** Koreksi yang akan dipakai saat spasi ditekan, atau null. */
    private fun pendingCorrection(word: String): String? {
        if (!prefs.autocorrect || composingFromGesture || word.length < 3) return null
        if (word.drop(1).any { it.isUpperCase() } || word.any { it.isDigit() }) return null
        val c = dict.corrections(word, 1).firstOrNull() ?: return null
        if (c.cost > 1.2 || dict.score(c.word) < 20) return null
        return c.word
    }

    /** Menyelesaikan kata yang sedang diketik, opsional dengan autocorrect. */
    private fun finishWord(ic: InputConnection, allowCorrect: Boolean): Done? {
        if (composing.isEmpty()) return null
        val typed = composing.toString()
        val final = (if (allowCorrect && composingEnabled) pendingCorrection(typed) else null) ?: typed
        if (final != typed) ic.commitText(final, 1) else ic.finishComposingText()
        if (learningEnabled) dict.learn(final, composingPrev)
        resetComposingState()
        prevWord = final.lowercase()
        prevDirty = false
        return Done(typed, final)
    }

    private fun rememberCorrection(done: Done?, sep: String) {
        lastCorrection = if (done != null && done.typed != done.final) Correction(done.typed, done.final, sep) else null
    }

    private fun suggestion(w: String?) = Suggestion(w ?: "")

    private fun updateSuggestions() {
        val s = strip ?: return
        if (!composingEnabled) {
            s.showToolbar()
            return
        }
        if (composing.isEmpty()) {
            if (prefs.nextWord) {
                val prev = readPrev()
                if (prev != null) {
                    val preds = dict.predictions(prev, 3)
                    if (preds.isNotEmpty()) {
                        s.setSuggestions(listOf(suggestion(preds.getOrNull(1)), suggestion(preds[0]), suggestion(preds.getOrNull(2))))
                        return
                    }
                }
            }
            s.showToolbar()
            return
        }
        val word = composing.toString()
        if (composingFromGesture) {
            s.setSuggestions(listOf(suggestion(gestureAlts.getOrNull(0)), Suggestion(word), suggestion(gestureAlts.getOrNull(1))))
            return
        }
        val corr = pendingCorrection(word)
        val comps = dict.completions(word, composingPrev, 3).filter { !it.equals(corr, ignoreCase = true) }
        if (corr != null) {
            s.setSuggestions(listOf(Suggestion(word, "\u201C$word\u201D"), Suggestion(corr), suggestion(comps.firstOrNull())))
        } else {
            s.setSuggestions(listOf(suggestion(comps.getOrNull(0)), Suggestion(word), suggestion(comps.getOrNull(1))))
        }
    }

    private fun isWordChar(text: String) =
        text.isNotEmpty() && text.codePointCount(0, text.length) == 1 && Character.isLetterOrDigit(text.codePointAt(0))

    /** Backspace tepat setelah autocorrect mengembalikan kata aslimu. */
    private fun undoCorrection(ic: InputConnection): Boolean {
        val c = lastCorrection ?: return false
        lastCorrection = null
        val expect = c.corrected + c.sep
        val before = ic.getTextBeforeCursor(expect.length, 0)?.toString() ?: return false
        if (before != expect) return false
        ic.beginBatchEdit()
        ic.deleteSurroundingText(expect.length, 0)
        composing.append(c.original)
        ic.setComposingText(composing, 1)
        ic.endBatchEdit()
        dict.learn(c.original, null, strong = true)
        return true
    }

    private fun handleDelete() {
        val ic = currentInputConnection ?: return
        when {
            composing.isNotEmpty() && composingFromGesture -> {
                resetComposingState()
                ic.commitText("", 1)
            }
            composing.isNotEmpty() -> {
                composing.deleteCharAt(composing.length - 1)
                if (composing.isEmpty()) {
                    resetComposingState()
                    ic.commitText("", 1)
                } else {
                    ic.setComposingText(composing, 1)
                }
            }
            lastCorrection != null && undoCorrection(ic) -> {}
            else -> sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
        }
        lastCorrection = null
        updateSuggestions()
    }

    private fun showKeyboardArea() {
        panel?.let { container?.removeView(it) }
        panel = null
        keyboardArea?.visibility = View.VISIBLE
        popupLayer?.visibility = View.VISIBLE
    }

    private fun showPanel(v: View) {
        currentInputConnection?.let { finishWord(it, false) }
        prevDirty = true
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
        lastCorrection = null
        val wordChar = isWordChar(text) || (text == "'" && composing.isNotEmpty() && !composingFromGesture)
        if (composingEnabled && wordChar) {
            if (composingFromGesture) {
                // Mengetik setelah kata gesture: kata itu selesai, lanjut dengan spasi.
                ic.beginBatchEdit()
                finishWord(ic, false)
                ic.commitText(" ", 1)
                ic.endBatchEdit()
            }
            if (composing.isEmpty()) composingPrev = if (prefs.nextWord) readPrev() else null
            composing.append(text)
            ic.setComposingText(composing, 1)
        } else {
            ic.beginBatchEdit()
            val done = finishWord(ic, text in CORRECTING_PUNCTUATION)
            ic.commitText(text, 1)
            ic.endBatchEdit()
            rememberCorrection(done, text)
            prevWord = null
            prevDirty = false
        }
        lastSpaceTime = 0L
        updateSuggestions()
        // Kapitalisasi otomatis diperbarui di onUpdateSelection, jadi tidak perlu tanya editor di sini.
    }

    override fun onKey(type: KeyType) {
        val ic = currentInputConnection ?: return
        val k = kb
        if (type != KeyType.DELETE) lastCorrection = null
        when (type) {
            KeyType.DELETE -> handleDelete()
            KeyType.SPACE -> {
                val now = SystemClock.uptimeMillis()
                val maybeDouble = prefs.doubleSpacePeriod && composing.isEmpty() && now - lastSpaceTime < 450
                val before = if (maybeDouble) ic.getTextBeforeCursor(2, 0)?.toString() ?: "" else ""
                if (maybeDouble && before.length == 2 && before[1] == ' ' && before[0].isLetterOrDigit()) {
                    ic.deleteSurroundingText(1, 0)
                    ic.commitText(". ", 1)
                    lastSpaceTime = 0L
                    prevWord = null
                    prevDirty = false
                } else {
                    ic.beginBatchEdit()
                    val done = finishWord(ic, true)
                    ic.commitText(" ", 1)
                    ic.endBatchEdit()
                    rememberCorrection(done, " ")
                    lastSpaceTime = now
                }
            }
            KeyType.ENTER -> {
                finishWord(ic, true)
                prevWord = null
                prevDirty = false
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
        if (type != KeyType.DELETE) updateSuggestions()
        if (type == KeyType.ALPHA) updateShift()
    }

    override fun onDeleteWord() {
        val ic = currentInputConnection ?: return
        lastCorrection = null
        if (composing.isNotEmpty()) {
            resetComposingState()
            ic.commitText("", 1)
        } else {
            val before = ic.getTextBeforeCursor(64, 0)?.toString() ?: return
            if (before.isEmpty()) return
            var i = before.length
            while (i > 0 && before[i - 1].isWhitespace()) i--
            while (i > 0 && !before[i - 1].isWhitespace()) i--
            ic.deleteSurroundingText(before.length - i, 0)
        }
        prevDirty = true
        updateSuggestions()
    }

    override fun onCursorMove(steps: Int) {
        currentInputConnection?.let { finishWord(it, false) }
        lastCorrection = null
        prevDirty = true
        updateSuggestions()
        val code = if (steps > 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT
        repeat(kotlin.math.abs(steps)) { sendDownUpKeyEvents(code) }
    }

    override fun onSpaceLongPress() {
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
    }

    override fun onDeleteSwipeStart() {
        val ic = currentInputConnection ?: return
        finishWord(ic, false)
        lastCorrection = null
        swipeText = ic.getTextBeforeCursor(400, 0)?.toString() ?: ""
        val et = ic.getExtractedText(ExtractedTextRequest(), 0)
        swipeAnchor = if (et != null && et.selectionEnd >= 0) et.startOffset + et.selectionEnd else selEnd
    }

    override fun onDeleteSwipe(words: Int) {
        val ic = currentInputConnection ?: return
        onKeyPress()
        if (words <= 0) {
            ic.setSelection(swipeAnchor, swipeAnchor)
            return
        }
        var i = swipeText.length
        repeat(words) {
            while (i > 0 && swipeText[i - 1].isWhitespace()) i--
            while (i > 0 && !swipeText[i - 1].isWhitespace()) i--
        }
        ic.setSelection(swipeAnchor - (swipeText.length - i), swipeAnchor)
    }

    override fun onDeleteSwipeEnd(words: Int) {
        val ic = currentInputConnection ?: return
        if (words > 0) ic.commitText("", 1)
        prevDirty = true
        updateSuggestions()
    }

    override fun onGesture(trail: List<PointF>) {
        val k = kb ?: return
        val ic = currentInputConnection ?: return
        val words = decoder.decode(trail, k.letterCenters(), k.keyWidth(), 4)
        if (words.isEmpty()) return
        val caps = k.consumeShift()
        lastCorrection = null
        lastSpaceTime = 0L
        val hadComposing = composing.isNotEmpty()
        val prevBeforeGesture = if (!hadComposing && prefs.nextWord) readPrev() else null
        ic.beginBatchEdit()
        if (hadComposing) {
            finishWord(ic, !composingFromGesture)
            ic.commitText(" ", 1)
        } else {
            val b = ic.getTextBeforeCursor(1, 0)
            if (!b.isNullOrEmpty() && !b[0].isWhitespace() && b[0] !in "([{\"'@#/") ic.commitText(" ", 1)
        }
        fun cap(w: String) = if (caps) w.replaceFirstChar { it.uppercase() } else w
        composingPrev = if (hadComposing) prevWord else prevBeforeGesture
        composing.append(cap(words[0]))
        composingFromGesture = true
        gestureAlts = words.drop(1).map { cap(it) }
        ic.setComposingText(composing, 1)
        ic.endBatchEdit()
        updateSuggestions()
    }

    // ------------------------------------------------------------ SuggestionStripView.Listener

    override fun onSuggestionPicked(word: String) {
        val ic = currentInputConnection ?: return
        val prev = if (composing.isNotEmpty()) composingPrev else readPrev()
        ic.commitText("$word ", 1)
        resetComposingState()
        lastCorrection = null
        if (learningEnabled) dict.learn(word, prev, strong = true)
        prevWord = word.lowercase()
        prevDirty = false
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
        prevWord = null
        prevDirty = false
    }

    override fun onPanelBackspace() = handleDelete()

    override fun onPanelClose() {
        showKeyboardArea()
        updateSuggestions()
        updateShift()
    }

    override fun onPanelKeyPress() = onKeyPress()

    override fun onClipPaste(text: String) {
        currentInputConnection?.commitText(text, 1)
        prevDirty = true
        showKeyboardArea()
        updateSuggestions()
        updateShift()
    }

    companion object {
        private val CORRECTING_PUNCTUATION = setOf(".", ",", "!", "?", ";", ":", ")", "\"")
    }
}
