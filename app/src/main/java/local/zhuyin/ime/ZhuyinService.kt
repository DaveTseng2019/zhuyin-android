package local.zhuyin.ime

import android.content.res.Configuration
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.LinearLayout

class ZhuyinService : InputMethodService(), KeyboardView.Listener, CandidateBar.Listener {
    private var type = KeyboardType.DACHEN
    private lateinit var engine: Engine

    private var keyboard: KeyboardView? = null
    private var bar: CandidateBar? = null
    private var page: CandidatePage? = null

    // State of the current input field.
    private var symbolMode = false
    private var zhuyinEnabled = true
    private var enterLabel = "換行"
    private var enterActionId = 0 // 0: send an Enter key event

    // The Zhuyin that this service put in the editor as composing text.
    private var composingShown = false
    private var composingText = ""

    // End of our composing text in the editor, as reported by the editor. -1 = not known yet.
    // notes: only set from an editor event whose region has the length of our composing text,
    //        and cleared on every commit. Late events from an older state cannot match it.
    private var knownComposingEnd = -1

    override fun onCreate() {
        super.onCreate()
        loadType()
    }

    private fun loadType() {
        type = Prefs.keyboard(this)
        engine = Engine(DictStore.table(this, type))
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onCreateInputView(): View {
        val palette = Palette(this)
        val kb = KeyboardView(this)
        kb.listener = this
        val cb = CandidateBar(this)
        cb.listener = this
        val pg = CandidatePage(this)
        pg.onPick = { index -> pick(index) }
        pg.visibility = View.INVISIBLE
        keyboard = kb
        bar = cb
        page = pg

        val stack = FrameLayout(this)
        stack.addView(kb, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        // The page gets the height of the keys when it opens (see onToggleExpand).
        stack.addView(pg, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(palette.background)
        root.addView(cb, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(stack, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        // Keep the keys out of the system navigation bar (targetSdk 36 draws edge to edge).
        root.setOnApplyWindowInsetsListener { v, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val i = insets.getInsets(WindowInsets.Type.navigationBars() or WindowInsets.Type.displayCutout())
                v.setPadding(i.left, 0, i.right, i.bottom)
            }
            insets
        }
        applyModeToViews()
        refreshUi()
        return root
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // Rotation and dark mode change sizes and colors: build the views again.
        if (keyboard != null) setInputView(onCreateInputView())
    }

    // ---- Input field life cycle ----

    override fun onStartInput(info: EditorInfo?, restarting: Boolean) {
        super.onStartInput(info, restarting)
        engine.reset()
        composingShown = false
        knownComposingEnd = -1
        val inputType = info?.inputType ?: 0
        val cls = inputType and EditorInfo.TYPE_MASK_CLASS
        val variation = inputType and EditorInfo.TYPE_MASK_VARIATION
        val password = (cls == EditorInfo.TYPE_CLASS_TEXT && (
            variation == EditorInfo.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == EditorInfo.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == EditorInfo.TYPE_TEXT_VARIATION_WEB_PASSWORD)) ||
            (cls == EditorInfo.TYPE_CLASS_NUMBER && variation == EditorInfo.TYPE_NUMBER_VARIATION_PASSWORD)
        val numeric = cls == EditorInfo.TYPE_CLASS_NUMBER || cls == EditorInfo.TYPE_CLASS_PHONE ||
            cls == EditorInfo.TYPE_CLASS_DATETIME
        zhuyinEnabled = !password
        symbolMode = password || numeric
        computeEnter(info)
    }

    private fun computeEnter(info: EditorInfo?) {
        enterLabel = "換行"
        enterActionId = 0
        if (info == null) return
        val opts = info.imeOptions
        val action = opts and EditorInfo.IME_MASK_ACTION
        val multiLine = (info.inputType and EditorInfo.TYPE_MASK_CLASS) == EditorInfo.TYPE_CLASS_TEXT &&
            (info.inputType and EditorInfo.TYPE_TEXT_FLAG_MULTI_LINE) != 0
        val label = info.actionLabel
        if (label != null && label.isNotEmpty() && info.actionId != 0) {
            enterLabel = label.toString()
            enterActionId = info.actionId
            return
        }
        if (multiLine || (opts and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0) return
        when (action) {
            EditorInfo.IME_ACTION_GO -> enterLabel = "前往"
            EditorInfo.IME_ACTION_SEARCH -> enterLabel = "搜尋"
            EditorInfo.IME_ACTION_SEND -> enterLabel = "傳送"
            EditorInfo.IME_ACTION_NEXT -> enterLabel = "下一個"
            EditorInfo.IME_ACTION_DONE -> enterLabel = "完成"
            EditorInfo.IME_ACTION_PREVIOUS -> enterLabel = "上一個"
            else -> return
        }
        enterActionId = action
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        val chosen = Prefs.keyboard(this)
        if (chosen != type) loadType()
        applyModeToViews()
        refreshUi()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        // The keyboard is hidden (Back key, or the field lost focus): drop an unfinished Zhuyin.
        discardComposition()
        page?.visibility = View.INVISIBLE
        keyboard?.visibility = View.VISIBLE
        bar?.expanded = false
        super.onFinishInputView(finishingInput)
    }

    override fun onFinishInput() {
        discardComposition()
        super.onFinishInput()
    }

    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int, candidatesEnd: Int,
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        if (!composingShown || !engine.hasComposition) return
        val len = composingText.length
        if (candidatesStart >= 0 && candidatesEnd >= 0) {
            if (candidatesEnd - candidatesStart == len) knownComposingEnd = candidatesEnd
            // Our own edits leave the cursor at the end of the composing text.
            if (newSelStart == candidatesEnd && newSelEnd == candidatesEnd) return
            // The user moved the cursor or made a selection: drop the unfinished Zhuyin.
            val ic = currentInputConnection ?: return
            val removed = candidatesEnd - candidatesStart
            val target = when {
                newSelStart >= candidatesEnd -> newSelStart - removed
                newSelStart <= candidatesStart -> newSelStart
                else -> candidatesStart
            }
            val targetEnd = when {
                newSelEnd >= candidatesEnd -> newSelEnd - removed
                newSelEnd <= candidatesStart -> newSelEnd
                else -> candidatesStart
            }
            clearState()
            ic.beginBatchEdit()
            ic.setComposingText("", 1)
            ic.finishComposingText()
            ic.setSelection(target, targetEnd)
            ic.endBatchEdit()
            refreshUi()
        } else if (knownComposingEnd >= 0 && newSelStart != knownComposingEnd) {
            // The editor dropped the composing region (some web views do this when the cursor moves).
            // Our text is now plain text before knownComposingEnd. Remove it, but only if it is still there.
            val ic = currentInputConnection ?: return
            val end = knownComposingEnd
            clearState()
            ic.beginBatchEdit()
            ic.setSelection(end, end)
            val before = ic.getTextBeforeCursor(len, 0)?.toString()
            var removed = 0
            if (before == composingText) {
                ic.deleteSurroundingText(len, 0)
                removed = len
            }
            val t0 = if (newSelStart >= end) newSelStart - removed else newSelStart
            val t1 = if (newSelEnd >= end) newSelEnd - removed else newSelEnd
            ic.setSelection(t0, t1)
            ic.endBatchEdit()
            refreshUi()
        }
    }

    private fun clearState() {
        engine.reset()
        composingShown = false
        composingText = ""
        knownComposingEnd = -1
    }

    /** Remove the Zhuyin that was typed but not chosen. Nothing is left in the editor. */
    private fun discardComposition() {
        val ic: InputConnection? = currentInputConnection
        if (composingShown && ic != null) {
            try {
                ic.beginBatchEdit()
                ic.setComposingText("", 1)
                ic.finishComposingText()
                ic.endBatchEdit()
            } catch (e: Exception) {
                // The editor is already gone. Nothing more to remove.
            }
        }
        clearState()
        refreshUi()
    }

    // ---- UI state ----

    private fun applyModeToViews() {
        val kb = keyboard ?: return
        kb.zhuyinEnabled = zhuyinEnabled
        kb.enterLabel = enterLabel
        kb.layout = if (symbolMode) Layouts.symbols else Layouts.forType(type)
    }

    private fun refreshUi() {
        val cands = engine.candidates
        bar?.setState(engine.composingText, cands)
        page?.setCandidates(cands)
        if (cands.isEmpty() && page?.visibility == View.VISIBLE) {
            page?.visibility = View.INVISIBLE
            keyboard?.visibility = View.VISIBLE
        }
    }

    // ---- Writing to the editor ----

    /** Send [r].commit and show the new composing Zhuyin. */
    private fun apply(r: EngineResult) {
        val ic = currentInputConnection
        if (ic == null) {
            clearState()
            refreshUi()
            return
        }
        ic.beginBatchEdit()
        if (r.commit.isNotEmpty()) {
            ic.commitText(r.commit, 1)
            composingShown = false
            composingText = ""
            knownComposingEnd = -1
        }
        if (engine.hasComposition) {
            composingText = engine.composingText
            ic.setComposingText(composingText, 1)
            composingShown = true
        } else if (composingShown) {
            ic.setComposingText("", 1)
            ic.finishComposingText()
            composingShown = false
            composingText = ""
            knownComposingEnd = -1
        }
        ic.endBatchEdit()
        refreshUi()
    }

    /** Send the first candidate (if any), then [text]. For punctuation, symbols and Enter. */
    private fun commitAfterConfirm(text: String) {
        val ic = currentInputConnection
        val first = engine.confirm()
        if (first.isEmpty() && text.isEmpty() && !composingShown) return
        if (ic != null) {
            ic.commitText(first + text, 1)
        }
        composingShown = false
        composingText = ""
        knownComposingEnd = -1
        refreshUi()
    }

    // ---- Keyboard events ----

    override fun onKey(key: Key) {
        when (key.kind) {
            KeyKind.ZHUYIN -> if (zhuyinEnabled) apply(engine.pressKey(key.code))
            KeyKind.TEXT -> commitAfterConfirm(key.text)
            KeyKind.BACKSPACE -> {
                val r = engine.backspace()
                if (r.handled) apply(EngineResult("", true)) else sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
            }
            KeyKind.SPACE -> {
                val r = engine.space()
                if (!r.handled) commitAfterConfirm(" ") else apply(r)
            }
            KeyKind.ENTER -> onEnter()
            KeyKind.SYMBOLS -> {
                commitAfterConfirm("")
                showSymbols(true)
            }
            KeyKind.ZHUYIN_PAGE -> if (zhuyinEnabled) showSymbols(false)
            KeyKind.GLOBE -> switchKeyboard()
            KeyKind.NONE -> {}
        }
    }

    override fun onKeyLongPress(key: Key): Boolean {
        if (key.kind == KeyKind.GLOBE) {
            getSystemService(InputMethodManager::class.java).showInputMethodPicker()
            return true
        }
        val text = key.longText ?: return false
        commitAfterConfirm(text)
        return true
    }

    override fun onPick(index: Int) = pick(index)

    private fun pick(index: Int) {
        val r = engine.pick(index)
        if (r.handled) apply(r)
    }

    override fun onToggleExpand() {
        val pg = page ?: return
        val kb = keyboard ?: return
        val open = pg.visibility != View.VISIBLE
        if (open) {
            pg.layoutParams.height = kb.height
            pg.requestLayout()
        }
        pg.visibility = if (open) View.VISIBLE else View.INVISIBLE
        kb.visibility = if (open) View.INVISIBLE else View.VISIBLE
        bar?.expanded = open
    }

    private fun showSymbols(on: Boolean) {
        symbolMode = on
        keyboard?.layout = if (on) Layouts.symbols else Layouts.forType(type)
    }

    private fun onEnter() {
        if (engine.hasComposition) {
            // First press sends the chosen Zhuyin. The next press does the Enter action.
            commitAfterConfirm("")
            return
        }
        val ic = currentInputConnection ?: return
        if (enterActionId != 0) ic.performEditorAction(enterActionId)
        else sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
    }

    private fun switchKeyboard() {
        commitAfterConfirm("")
        val imm = getSystemService(InputMethodManager::class.java)
        val switched = if (Build.VERSION.SDK_INT >= 28) {
            switchToPreviousInputMethod()
        } else {
            @Suppress("DEPRECATION")
            imm.switchToLastInputMethod(window.window?.attributes?.token)
        }
        if (!switched) imm.showInputMethodPicker()
    }
}
