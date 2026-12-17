package local.zhuyin.ime

import android.content.res.Configuration
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.LinearLayout

// Design note: the Zhuyin that is being typed is shown in the candidate bar only. The editor gets
// text only when a character is chosen. Reason: when a field loses focus, the editor ends its
// composing region by itself and the Zhuyin becomes plain text that the keyboard can no longer
// remove (tested on an Android 14 emulator). With nothing in the editor, nothing can be left behind.
class ZhuyinService : InputMethodService(), KeyboardView.Listener, CandidateBar.Listener {
    private var type = KeyboardType.DACHEN
    private lateinit var engine: Engine

    private var keyboard: KeyboardView? = null
    private var bar: CandidateBar? = null
    private var page: CandidatePage? = null

    // State of the current input field.
    private var symbolMode = false
    private var zhuyinEnabled = true
    private var numericField = false
    private var enterLabel = "換行"
    private var enterActionId = 0 // 0: send an Enter key event

    // Where the cursor is, to see when the user moves it during a composition.
    private val cursor = CursorTracker()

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
        debugLog("startInput restarting=$restarting")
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
        if (restarting && !password == zhuyinEnabled && numeric == numericField) {
            // Same field: the editor only restarted the connection (apps and web views do this after
            // a text change). Keep the composition and the page. Update the Enter action only.
            computeEnter(info)
            keyboard?.enterLabel = enterLabel
            if (engine.hasComposition) {
                // The editor reports the cursor of this moment, while our own commits may still be on
                // their way. Take the position from the next selection event.
                cursor.unknown()
            } else {
                cursor.reset(info?.initialSelStart ?: -1)
            }
            return
        }
        // A new field (or a field of another kind): start over.
        engine.reset()
        cursor.reset(info?.initialSelStart ?: -1)
        zhuyinEnabled = !password
        numericField = numeric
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
        // The keyboard is hidden: drop an unfinished Zhuyin. Nothing is in the editor to remove.
        dropComposition()
        page?.visibility = View.INVISIBLE
        keyboard?.visibility = View.VISIBLE
        bar?.expanded = false
        super.onFinishInputView(finishingInput)
    }

    override fun onFinishInput() {
        dropComposition()
        super.onFinishInput()
    }

    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int, candidatesEnd: Int,
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        // True when the user moved the cursor or selected text in the middle of a composition:
        // the Zhuyin does not belong there any more.
        if (cursor.onSelection(engine.hasComposition, newSelStart, newSelEnd)) dropComposition()
    }

    /** Forget the unfinished Zhuyin. */
    private fun dropComposition() {
        engine.reset()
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

    // Debug build only. Flags and numbers, never the typed text.
    private fun debugLog(msg: String) {
        if ((applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            android.util.Log.d(KeyboardView.TAG, msg)
        }
    }

    // ---- Writing to the editor ----

    private fun commit(text: String) {
        if (text.isEmpty()) return
        val ic = currentInputConnection ?: return
        ic.commitText(text, 1)
        cursor.committed(text.length)
    }

    /** Called before a key press when nothing is being composed: the cursor range is known again. */
    private fun syncCursor() {
        cursor.sync(engine.hasComposition)
    }

    /**
     * Send a key event (Backspace, Enter). The editor moves the cursor by itself, and the selection event
     * comes later. So the position is unknown until that event arrives.
     */
    private fun sendKey(keyCode: Int) {
        sendDownUpKeyEvents(keyCode)
        cursor.unknown()
    }

    private fun apply(r: EngineResult) {
        commit(r.commit)
        refreshUi()
    }

    /** Send the first candidate (if any), then [text]. For punctuation, symbols and Enter. */
    private fun commitAfterConfirm(text: String) {
        commit(engine.confirm() + text)
        refreshUi()
    }

    // ---- Keyboard events ----

    override fun onKey(key: Key) {
        syncCursor()
        when (key.kind) {
            KeyKind.ZHUYIN -> if (zhuyinEnabled) apply(engine.pressKey(key.code))
            KeyKind.TEXT -> commitAfterConfirm(key.text)
            KeyKind.BACKSPACE -> {
                val r = engine.backspace()
                if (r.handled) apply(EngineResult("", true)) else sendKey(KeyEvent.KEYCODE_DEL)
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
        syncCursor()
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
        if (enterActionId != 0) {
            ic.performEditorAction(enterActionId)
            cursor.unknown() // an action can change the text; the position is unknown now
        } else {
            sendKey(KeyEvent.KEYCODE_ENTER)
        }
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
