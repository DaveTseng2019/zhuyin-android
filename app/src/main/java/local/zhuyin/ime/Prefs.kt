package local.zhuyin.ime

import android.content.Context

/** Settings and the dictionary, shared by the service and the settings page. */
object Prefs {
    private const val FILE = "settings"
    private const val KEYBOARD = "keyboard"
    private const val HSU_VIEW = "hsu_view"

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
