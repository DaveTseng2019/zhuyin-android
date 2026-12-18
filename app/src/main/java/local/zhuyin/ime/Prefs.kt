package local.zhuyin.ime

import android.content.Context
import android.content.pm.ApplicationInfo
import android.util.AtomicFile
import java.io.File
import java.util.concurrent.Executors

/** Settings and the dictionary, shared by the service and the settings page. */
object Prefs {
    private const val FILE = "settings"
    private const val KEYBOARD = "keyboard"
    private const val HSU_VIEW = "hsu_view"
    private const val ASSOC = "assoc"
    private const val LANG = "lang"
    private const val LEARN = "learn"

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

    /** Put the characters that were chosen often first (and count the choices). Default: true. */
    fun learnEnabled(context: Context): Boolean =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getBoolean(LEARN, true)

    fun setLearnEnabled(context: Context, on: Boolean) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putBoolean(LEARN, on).apply()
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
 * The choice counts of the whole process (one [UserFreq]), kept in filesDir/userfreq.txt.
 * Loaded on first use. Saved on the main thread as a string, written by one background thread.
 * Every read and write is wrapped: a failure never stops typing.
 */
object UserFreqStore {
    private const val FILE = "userfreq.txt"
    private const val AUTO_SAVE_EVERY = 20 // records between two saves while typing

    private var freq: UserFreq? = null
    private val writer = Executors.newSingleThreadExecutor { r -> Thread(r, "userfreq-save").apply { isDaemon = true } }

    // Set by the writer thread when a write failed: the next save writes again, even if nothing changed.
    @Volatile
    private var retry = false

    private fun file(context: Context) = File(context.applicationContext.filesDir, FILE)

    private fun debug(context: Context) =
        (context.applicationContext.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

    @Synchronized
    fun get(context: Context): UserFreq = freq ?: load(context).also { freq = it }

    private fun load(context: Context): UserFreq {
        val start = System.nanoTime()
        val f = try {
            val file = file(context)
            if (file.exists()) UserFreq.parse(AtomicFile(file).readFully().toString(Charsets.UTF_8)) else UserFreq()
        } catch (e: Exception) {
            UserFreq() // no file, or it cannot be read: start empty
        }
        if (debug(context)) {
            // Debug build only. Counts and time, never the text.
            val ms = (System.nanoTime() - start) / 1_000_000.0
            android.util.Log.d(KeyboardView.TAG, "userfreq load n=${f.size} ms=${String.format(java.util.Locale.US, "%.1f", ms)}")
        }
        return f
    }

    /** Write the counts when they changed. Call from the main thread. */
    fun save(context: Context) {
        try {
            val f = freq ?: return
            if (!f.dirty && !retry) return
            val start = System.nanoTime()
            val text = f.serialize() // on the main thread, so the writer thread never touches [f]
            f.markSaved()
            retry = false
            val target = file(context)
            val log = debug(context)
            val n = f.size
            writer.execute {
                val af = AtomicFile(target)
                var out: java.io.FileOutputStream? = null
                try {
                    out = af.startWrite()
                    out.write(text.toByteArray(Charsets.UTF_8))
                    af.finishWrite(out)
                } catch (e: Exception) {
                    retry = true
                    if (out != null) af.failWrite(out)
                }
            }
            if (log) {
                val ms = (System.nanoTime() - start) / 1_000_000.0
                android.util.Log.d(KeyboardView.TAG, "userfreq save n=$n ms=${String.format(java.util.Locale.US, "%.1f", ms)}")
            }
        } catch (e: Exception) {
            // Not saved: typing goes on.
        }
    }

    /** While typing: save after every [AUTO_SAVE_EVERY] records. Cheap when there is nothing to do. */
    fun autoSave(context: Context) {
        val f = freq ?: return
        if (f.pending >= AUTO_SAVE_EVERY) save(context)
    }

    /** Forget all counts and delete the file. */
    fun clear(context: Context) {
        try {
            val f = get(context)
            f.clear()
            f.markSaved() // the deleted file is the same as the empty counts
            retry = false
            val target = file(context)
            // The same thread as the writes, so a write that is still waiting cannot bring the file back.
            writer.execute {
                try {
                    AtomicFile(target).delete()
                } catch (e: Exception) {
                    retry = true
                }
            }
        } catch (e: Exception) {
            // The settings page shows "cleared" only after this returns.
        }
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
