package local.zhuyin.ime

import android.content.Context

/** Settings and the dictionary, shared by the service and the settings page. */
object Prefs {
    private const val FILE = "settings"
    private const val KEYBOARD = "keyboard"
    private const val HSU_VIEW = "hsu_view"
    private const val ASSOC = "assoc"
    private const val LANG = "lang"

    fun keyboard(context: Context): KeyboardType {
        val v = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEYBOARD, "dachen")
        return if (v == "hsu") KeyboardType.HSU else KeyboardType.DACHEN
    }

    /** Hsu keys show only the letter (no Zhuyin on the keys). Default: false. */
    fun hsuLetters(context: Context): Boolean =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(HSU_VIEW, "zhuyin") == "letters"

    fun setHsuLetters(context: Context, letters: Boolean) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putString(HSU_VIEW, if (letters) "letters" else "zhuyin").apply()
    }

    /** Show associated words after a character is chosen. Default: true. */
    fun assocEnabled(context: Context): Boolean =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getBoolean(ASSOC, true)

    fun setAssocEnabled(context: Context, on: Boolean) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putBoolean(ASSOC, on).apply()
    }

    /** The language chosen last with the 中/英 key (kept across fields and restarts). Default: Chinese. */
    fun lang(context: Context): Lang =
        if (context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(LANG, "zh") == "en") Lang.EN else Lang.ZH

    fun setLang(context: Context, lang: Lang) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putString(LANG, if (lang == Lang.EN) "en" else "zh").apply()
    }

    fun setKeyboard(context: Context, type: KeyboardType) {
        val v = if (type == KeyboardType.HSU) "hsu" else "dachen"
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(KEYBOARD, v).apply()
    }
}

/** Loads assets/dict.txt once and builds the code table of each keyboard type on first use. */
object DictStore {
    private var dict: Dictionary? = null
    private val tables = HashMap<KeyboardType, CodeTable>()

    @Synchronized
    fun table(context: Context, type: KeyboardType): CodeTable = tables.getOrPut(type) {
        val d = dict ?: context.applicationContext.assets.open("dict.txt").use {
            Dictionary.parse(it.readBytes().toString(Charsets.UTF_8))
        }.also { dict = it }
        CodeTable(d, KeyCodes.of(type))
    }
}

/**
 * Loads assets/assoc.txt once for the whole process, on a background thread.
 * Until it is loaded, [table] is null and there are no associated words (typing works as usual).
 */
object AssocStore {
    @Volatile
    var table: AssocTable? = null
        private set
    private var started = false

    @Synchronized
    fun preload(context: Context) {
        if (started) return
        started = true
        val app = context.applicationContext
        Thread({
            try {
                val start = System.nanoTime()
                val text = app.assets.open("assoc.txt").use { it.readBytes().toString(Charsets.UTF_8) }
                table = AssocTable.parse(text)
                val ms = (System.nanoTime() - start) / 1_000_000.0
                if ((app.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
                    // Debug build only. Time and size, never text.
                    android.util.Log.d(KeyboardView.TAG, "assoc load ms=${String.format(java.util.Locale.US, "%.1f", ms)} heads=${table?.size}")
                }
            } catch (e: Exception) {
                // No associated words when the file cannot be read.
                started = false
            }
        }, "assoc-load").start()
    }
}
