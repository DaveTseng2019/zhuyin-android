package local.zhuyin.ime

import android.content.Intent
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
    private var mode = Page.ZHUYIN
    private var lang = Lang.ZH // language of this field: where the symbol and number pages go back to
    private var chosenLang = Lang.ZH // the language chosen last with the 中/英 key (a setting)
    private var shift = Shift.OFF // shift of the English page
    private var zhuyinEnabled = true
    private var numericField = false
    private var hsuLetters = false // Hsu keys with letters only (setting)
    private var enterLabel = "換行"
    private var enterActionId = 0 // 0: send an Enter key event

    // Where the cursor is, to see when the user moves it during a composition.
    private val cursor = CursorTracker()

    // Associated words: what may come after the characters that were chosen last.
    private val assoc = AssocState { AssocStore.table }
    private var assocPref = true // the setting; read again when the keyboard opens

    // Learning: characters that were chosen often come first. Read again when the keyboard opens.
    private var learnPref = true
    private var learnRecord = true // false in fields that ask for no personalized learning

    override fun onCreate() {
        super.onCreate()
        loadType()
        chosenLang = Prefs.lang(this)
        learnPref = Prefs.learnEnabled(this)
        assocPref = Prefs.assocEnabled(this)
        if (assocPref) AssocStore.preload(this)
    }

    private fun loadType() {
        type = Prefs.keyboard(this)
        hsuLetters = Prefs.hsuLetters(this)
        engine = Engine(DictStore.table(this, type), UserFreqStore.get(this))
        engine.learning = learnPref
        engine.record = learnRecord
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
        // The sorting stays on. Only the counting stops when the field asks for no personalized learning.
        learnRecord = ((info?.imeOptions ?: 0) and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) == 0
        engine.record = learnRecord
        val field = FieldKind.of(info?.inputType ?: 0)
        val numeric = field.numeric
        if (restarting && field.zhuyinEnabled == zhuyinEnabled && numeric == numericField) {
            // Same field: the editor only restarted the connection (apps and web views do this after
            // a text change). Keep the composition and the page (Zhuyin, symbols or numbers).
            // Update the Enter action only.
            computeEnter(info)
            keyboard?.enterLabel = enterLabel
            val initial = info?.initialSelStart ?: -1
            if (!engine.hasComposition && initial == 0) {
                // The field is empty now (for example a chat app cleared it after Send): the context is gone.
                assoc.clear()
                refreshUi()
            }
            if (engine.hasComposition || assoc.active) {
                // The editor reports the cursor of this moment, while our own commits may still be on
                // their way. Take the position from the next selection event.
                cursor.unknown()
            } else {
                cursor.reset(initial)
            }
            return
        }
        // A new field (or a field of another kind): start over.
        engine.reset()
        assoc.clear()
        cursor.reset(info?.initialSelStart ?: -1)
        zhuyinEnabled = field.zhuyinEnabled
        assoc.enabled = assocPref && zhuyinEnabled // no associated words in a password field
        numericField = numeric
        lang = field.startLang(chosenLang)
        shift = Shift.OFF
        // ZHUYIN means "the language page": the English page when English was chosen last.
        mode = if (field.startPage == Page.ZHUYIN && lang == Lang.EN) Page.ENGLISH else field.startPage
        computeEnter(info)
        syncLangBar()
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
        hsuLetters = Prefs.hsuLetters(this) // a changed setting takes effect when the keyboard opens
        assocPref = Prefs.assocEnabled(this)
        assoc.enabled = assocPref && zhuyinEnabled
        if (assocPref) AssocStore.preload(this)
        learnPref = Prefs.learnEnabled(this)
        engine.learning = learnPref
        applyModeToViews()
        refreshUi()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        // The keyboard is hidden: drop an unfinished Zhuyin. Nothing is in the editor to remove.
        dropComposition()
        UserFreqStore.save(this)
        page?.visibility = View.INVISIBLE
        keyboard?.visibility = View.VISIBLE
        bar?.expanded = false
        super.onFinishInputView(finishingInput)
    }

    override fun onFinishInput() {
        dropComposition()
        UserFreqStore.save(this)
        super.onFinishInput()
    }

    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int, candidatesEnd: Int,
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        // True when the user moved the cursor or selected text in the middle of a composition
        // (or while associated words show): the Zhuyin and the context do not belong there any more.
        // Associated words count as a composition here: they can be tapped one after the other, and a
        // late selection event must still be inside base..expected.
        if (cursor.onSelection(engine.hasComposition || assoc.active, newSelStart, newSelEnd)) dropComposition()
    }

    /** Forget the unfinished Zhuyin and the associated words (with their context). */
    private fun dropComposition() {
        engine.reset()
        assoc.clear()
        refreshUi()
    }

    // ---- UI state ----

    private fun applyModeToViews() {
        val kb = keyboard ?: return
        kb.zhuyinEnabled = zhuyinEnabled
        kb.enterLabel = enterLabel
        kb.layout = currentLayout()
        syncLangBar()
    }

    /** The 中/英 key of the candidate bar: the language of the page, and whether it can be used. */
    private fun syncLangBar() {
        bar?.lang = lang
        bar?.langEnabled = zhuyinEnabled
    }

    private fun currentLayout(): Layout = Layouts.forPage(mode, type, hsuLetters, lang, shift)

    // The candidate bar shows the characters of the Zhuyin that is being typed. With no Zhuyin it shows
    // the associated words (if there are any). The words have no background on the first item,
    // because Space does not send them.
    private fun refreshUi() {
        val composing = engine.hasComposition
        val cands = if (composing) engine.candidates else assoc.list
        bar?.setState(engine.composingText, cands, composing)
        page?.setCandidates(cands, composing)
        if (cands.isEmpty() && page?.visibility == View.VISIBLE) collapsePage()
    }

    /** Close the full page and show the keys again. */
    private fun collapsePage() {
        debugLog("page open=0")
        page?.visibility = View.INVISIBLE
        keyboard?.visibility = View.VISIBLE
        bar?.expanded = false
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
        UserFreqStore.autoSave(this) // every 20th choice is written to the file
    }

    /** Called before a key press when nothing is being composed: the cursor range is known again. */
    private fun syncCursor() {
        cursor.sync(engine.hasComposition || assoc.active)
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
        if (r.commit.isNotEmpty()) {
            assoc.committed(r.commit)
            logAssoc()
        }
        refreshUi()
    }

    // Debug build only. Time of the last lookup and the number of words; never the text.
    private fun logAssoc() {
        debugLog("assoc lookup ms=${String.format(java.util.Locale.US, "%.3f", assoc.lastLookupNanos / 1_000_000.0)} words=${assoc.list.size}")
    }

    /**
     * Send the first candidate (if any), then [text]. For punctuation, symbols and Enter.
     * These end the associated words and their context.
     */
    private fun commitAfterConfirm(text: String) {
        commit(engine.confirm() + text)
        assoc.clear()
        refreshUi()
    }

    // ---- Keyboard events ----

    override fun onKey(key: Key) {
        syncCursor()
        when (key.kind) {
            KeyKind.ZHUYIN -> if (zhuyinEnabled) apply(engine.pressKey(key.code))
            KeyKind.TEXT -> {
                commitAfterConfirm(key.text)
                // A one-time shift ends after a letter (not after a comma or a period).
                if (key.name.startsWith("en-")) setShift(shift.afterLetter())
            }
            KeyKind.BACKSPACE -> {
                val r = engine.backspace()
                if (r.handled) {
                    // The Zhuyin is deleted. When it is empty now, the associated words show again.
                    apply(EngineResult("", true))
                } else {
                    sendKey(KeyEvent.KEYCODE_DEL)
                    assoc.clear()
                    refreshUi()
                }
            }
            KeyKind.SPACE -> {
                val r = engine.space()
                if (!r.handled) commitAfterConfirm(" ") else apply(r)
            }
            KeyKind.ENTER -> onEnter()
            KeyKind.SYMBOLS -> {
                commitAfterConfirm("")
                showPage(Page.SYMBOLS)
            }
            KeyKind.NUMBERS -> {
                commitAfterConfirm("")
                showPage(Page.NUMBERS)
            }
            KeyKind.ZHUYIN_PAGE -> if (zhuyinEnabled) showPage(Page.ZHUYIN)
            KeyKind.ENGLISH_PAGE -> showPage(Page.ENGLISH)
            KeyKind.SHIFT -> setShift(shift.next())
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

    override fun onLang() = toggleLang()

    private fun pick(index: Int) {
        if (engine.hasComposition) {
            val r = engine.pick(index)
            if (r.handled) apply(r)
        } else if (assoc.active) {
            val text = assoc.pick(index)
            if (text.isNotEmpty()) {
                commit(text)
                logAssoc()
            }
            refreshUi()
        }
        // A tap on any character or word closes the full page. With associated words the list is
        // never empty after a tap, so the page would stay open otherwise.
        collapsePage()
    }

    override fun onToggleExpand() {
        val pg = page ?: return
        val kb = keyboard ?: return
        val open = pg.visibility != View.VISIBLE
        debugLog("page open=${if (open) 1 else 0}")
        if (open) {
            pg.layoutParams.height = kb.height
            pg.requestLayout()
        }
        pg.visibility = if (open) View.VISIBLE else View.INVISIBLE
        kb.visibility = if (open) View.INVISIBLE else View.VISIBLE
        bar?.expanded = open
    }

    /**
     * The gear on the empty candidate bar: close the keyboard and open the settings page. The settings page
     * is where the keyboard (Dachen or Hsu) is chosen; onStartInputView reads the choice again.
     */
    override fun onSettings() {
        debugLog("settings open")
        requestHideSelf(0)
        startActivity(
            Intent(this, SettingsActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        )
    }

    private fun showPage(page: Page) {
        mode = page
        if (page == Page.ZHUYIN) lang = Lang.ZH
        if (page == Page.ENGLISH) lang = Lang.EN
        if (page != Page.ENGLISH) shift = Shift.OFF
        keyboard?.layout = currentLayout()
        syncLangBar()
        assoc.clear()
        refreshUi()
    }

    /**
     * The 中/英 key: Zhuyin page <-> English page. The unfinished Zhuyin is sent first (its first candidate).
     * The choice is kept for the next fields (except password, e-mail and web address fields, which start in English).
     */
    private fun toggleLang() {
        if (!zhuyinEnabled) return
        commitAfterConfirm("")
        // Decided by the language of the field, so it also works on the symbol and number pages.
        val next = if (lang == Lang.ZH) Lang.EN else Lang.ZH
        debugLog("lang ${if (next == Lang.EN) "en" else "zh"}")
        chosenLang = next
        Prefs.setLang(this, next)
        showPage(if (next == Lang.EN) Page.ENGLISH else Page.ZHUYIN)
    }

    private fun setShift(value: Shift) {
        if (shift == value) return
        shift = value
        if (mode == Page.ENGLISH) keyboard?.layout = currentLayout()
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
        assoc.clear()
        refreshUi()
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
