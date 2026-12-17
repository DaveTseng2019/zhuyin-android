package local.zhuyin.ime

// Associated words: after a character is chosen, the candidate bar shows what may come next.
// Pure Kotlin, no Android classes, so JVM unit tests can run it.

/**
 * assoc.txt: first character -> the tails of the words that start with it, best first.
 * Only the raw tail string of each line is kept. A line is split when it is looked up, to save memory.
 */
class AssocTable(private val lines: Map<String, String>) {
    val size: Int get() = lines.size

    /**
     * Words that may follow [context]. Looks at the last 3 characters of [context]; the longest suffix comes
     * first (3, 2, then 1 character). Result: at most [MAX] tails, no duplicates.
     */
    fun lookup(context: String): List<String> {
        val cps = codePoints(context)
        val last = if (cps.size > MAX_CONTEXT) cps.subList(cps.size - MAX_CONTEXT, cps.size) else cps
        val out = LinkedHashSet<String>()
        for (len in last.size downTo 1) {
            if (out.size >= MAX) break
            val suffix = last.subList(last.size - len, last.size)
            val line = lines[suffix[0]] ?: continue
            val rest = suffix.subList(1, suffix.size).joinToString("")
            val restUnits = rest.length
            val tails = line.split(' ')
            val kept = LinkedHashSet<String>()
            for (t in tails) {
                if (t.length > restUnits && t.startsWith(rest)) kept.add(t.substring(restUnits))
            }
            for (t in kept) {
                if (!isNoise(t, kept)) out.add(t)
                if (out.size >= MAX) break
            }
        }
        return out.toList()
    }

    companion object {
        const val MAX = 60
        const val MAX_CONTEXT = 3
        private val WEAK = setOf("的", "在", "有", "會", "了", "也", "和")

        /** A tail of 2 or more characters that ends in a weak character, and the tail without it is also listed. */
        private fun isNoise(tail: String, all: Set<String>): Boolean {
            val cps = codePoints(tail)
            if (cps.size < 2 || !WEAK.contains(cps.last())) return false
            return all.contains(cps.subList(0, cps.size - 1).joinToString(""))
        }

        /** Lines starting with '#' are comments. Other lines are "character TAB tail tail ...". */
        fun parse(text: String): AssocTable {
            val map = HashMap<String, String>(8192)
            for (line in text.lineSequence()) {
                if (line.isEmpty() || line[0] == '#') continue
                val tab = line.indexOf('\t')
                if (tab <= 0 || tab == line.length - 1) continue
                map[line.substring(0, tab)] = line.substring(tab + 1)
            }
            return AssocTable(map)
        }

        /** Split into characters by code point, so a character outside the BMP stays whole. */
        fun codePoints(s: String): List<String> {
            val out = ArrayList<String>()
            var i = 0
            while (i < s.length) {
                val n = Character.charCount(s.codePointAt(i))
                out.add(s.substring(i, i + n))
                i += n
            }
            return out
        }
    }
}

/**
 * The context (the last 3 characters that were chosen) and the list of associated words for it.
 * With the setting off or the data not loaded yet, the list is empty and nothing fails.
 */
class AssocState(private val table: () -> AssocTable?) {
    /** False: no associated words (setting off, or a password field). */
    var enabled = true
        set(value) {
            field = value
            if (!value) clear()
        }

    var context: String = ""
        private set
    var list: List<String> = emptyList()
        private set

    /** Time of the last lookup in nanoseconds (for the debug log). */
    var lastLookupNanos = 0L
        private set

    val active: Boolean get() = list.isNotEmpty()

    /** [text] was sent to the editor: it becomes the end of the context. */
    fun committed(text: String) {
        if (!enabled || text.isEmpty()) return
        val cps = AssocTable.codePoints(context + text)
        context = cps.takeLast(AssocTable.MAX_CONTEXT).joinToString("")
        requery()
    }

    /** The word at [index] was chosen. Returns the text to send ("" when the index is wrong). */
    fun pick(index: Int): String {
        if (index !in list.indices) return ""
        val text = list[index]
        committed(text)
        return text
    }

    fun clear() {
        context = ""
        list = emptyList()
    }

    private fun requery() {
        val t = table()
        if (t == null) {
            list = emptyList()
            return
        }
        val start = System.nanoTime()
        list = t.lookup(context)
        lastLookupNanos = System.nanoTime() - start
    }
}
