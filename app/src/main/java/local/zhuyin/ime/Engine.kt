package local.zhuyin.ime

// Composition and lookup. Pure Kotlin, no Android classes, so JVM unit tests can run it.
// The rules follow common.lua of the Kindle version (koreader-zhuyin).

enum class KeyboardType { DACHEN, HSU }

/** Zhuyin symbol -> key code. Every code is exactly one character. */
object KeyCodes {
    // Dachen: one symbol per key.
    val DACHEN: Map<String, String> = mapOf(
        "ㄅ" to "1", "ㄆ" to "q", "ㄇ" to "a", "ㄈ" to "z",
        "ㄉ" to "2", "ㄊ" to "w", "ㄋ" to "s", "ㄌ" to "x",
        "ㄍ" to "e", "ㄎ" to "d", "ㄏ" to "c",
        "ㄐ" to "r", "ㄑ" to "f", "ㄒ" to "v",
        "ㄓ" to "5", "ㄔ" to "t", "ㄕ" to "g", "ㄖ" to "b",
        "ㄗ" to "y", "ㄘ" to "h", "ㄙ" to "n",
        "ㄧ" to "u", "ㄨ" to "j", "ㄩ" to "m",
        "ㄚ" to "8", "ㄛ" to "i", "ㄜ" to "k", "ㄝ" to ",",
        "ㄞ" to "9", "ㄟ" to "o", "ㄠ" to "l", "ㄡ" to ".",
        "ㄢ" to "0", "ㄣ" to "p", "ㄤ" to ";", "ㄥ" to "/",
        "ㄦ" to "-",
        "ˊ" to "6", "ˇ" to "3", "ˋ" to "4", "˙" to "7",
    )

    // Hsu: one letter can mean two or three symbols.
    val HSU: Map<String, String> = mapOf(
        "ㄅ" to "b", "ㄆ" to "p", "ㄇ" to "m", "ㄈ" to "f",
        "ㄉ" to "d", "ㄊ" to "t", "ㄋ" to "n", "ㄌ" to "l",
        "ㄍ" to "g", "ㄎ" to "k", "ㄏ" to "h",
        "ㄐ" to "j", "ㄑ" to "v", "ㄒ" to "c",
        "ㄓ" to "j", "ㄔ" to "v", "ㄕ" to "c", "ㄖ" to "r",
        "ㄗ" to "z", "ㄘ" to "a", "ㄙ" to "s",
        "ㄧ" to "e", "ㄨ" to "x", "ㄩ" to "u",
        "ㄚ" to "y", "ㄛ" to "h", "ㄜ" to "g", "ㄝ" to "e",
        "ㄞ" to "i", "ㄟ" to "a", "ㄠ" to "w", "ㄡ" to "o",
        "ㄢ" to "m", "ㄣ" to "n", "ㄤ" to "k", "ㄥ" to "l",
        "ㄦ" to "l",
        "ˊ" to "d", "ˇ" to "f", "ˋ" to "j", "˙" to "s",
    )

    fun of(type: KeyboardType): Map<String, String> = if (type == KeyboardType.DACHEN) DACHEN else HSU
}

/** Reading (Zhuyin string) -> candidate characters, best first. */
class Dictionary(val readings: Map<String, List<String>>) {
    companion object {
        /** Lines starting with '#' are comments. Other lines are "reading TAB cand cand ...". */
        fun parse(text: String): Dictionary {
            val map = LinkedHashMap<String, List<String>>()
            for (line in text.lineSequence()) {
                if (line.isEmpty() || line[0] == '#') continue
                val tab = line.indexOf('\t')
                if (tab <= 0) continue
                val cands = line.substring(tab + 1).split(' ').filter { it.isNotEmpty() }
                if (cands.isNotEmpty()) map[line.substring(0, tab)] = cands
            }
            return Dictionary(map)
        }
    }
}

class Collision(val code: String, val readings: List<String>)

/** Key code string -> candidates. Same algorithm as M.convert in common.lua. */
class CodeTable(dict: Dictionary, symbolToCode: Map<String, String>) {
    /** code -> candidates (real characters first, symbols last). */
    val candidates: Map<String, List<String>>
    val collisions: List<Collision>
    private val prefixSet = HashSet<String>()
    private val shown = HashMap<String, String>()
    private val dictReadings: Map<String, List<String>> = dict.readings
    private val owners = HashMap<String, MutableList<String>>() // code -> readings that have this code

    private class Owned(val code: String, val reading: String, val symbols: List<String>)

    init {
        // notes: String.compareTo orders by UTF-16 unit. Lua orders by byte. The two agree for
        //        readings, because they only hold BMP Zhuyin symbols and tone marks.
        val readings = dict.readings.keys.sorted()
        val map = LinkedHashMap<String, MutableList<String>>()
        val seen = HashMap<String, MutableSet<String>>()
        val owned = ArrayList<Owned>()
        for (reading in readings) {
            val symbols = splitCodePoints(reading)
            val sb = StringBuilder()
            var ok = true
            for (s in symbols) {
                val c = symbolToCode[s]
                if (c == null) {
                    ok = false
                    break
                }
                sb.append(c)
            }
            if (!ok) continue
            val code = sb.toString()
            val list = map.getOrPut(code) { ArrayList() }
            owners.getOrPut(code) { ArrayList() }.add(reading)
            val seenCode = seen.getOrPut(code) { HashSet() }
            for (cand in dict.readings.getValue(reading)) {
                if (seenCode.add(cand)) list.add(cand)
            }
            owned.add(Owned(code, reading, symbols))
        }

        // Candidates that are Zhuyin symbols themselves go behind the real characters.
        fun isSymbol(cand: String): Boolean = splitCodePoints(cand).all { symbolToCode.containsKey(it) }
        val result = LinkedHashMap<String, List<String>>()
        for ((code, list) in map) {
            val real = list.filter { !isSymbol(it) }
            val symbols = list.filter { isSymbol(it) }
            result[code] = real + symbols
        }
        candidates = result

        collisions = owners.filter { it.value.size > 1 }.map { Collision(it.key, it.value) }.sortedBy { it.code }

        // What to show while typing: pick one reading per code prefix.
        // Order: real syllables first, then more candidates, then not a bare tone mark, then reading order.
        val tones = setOf("ˊ", "ˇ", "ˋ", "˙")
        val rank = HashMap<String, Int>()
        for (o in owned) {
            val cands = dict.readings.getValue(o.reading)
            val real = if (cands.any { !isSymbol(it) }) 0 else 1
            val tone = if (tones.contains(o.symbols[0])) 1 else 0
            // Smaller is better. Candidate counts stay far below 10000.
            rank[o.reading] = real * 1_000_000 + (10_000 - cands.size) * 10 + tone
        }
        val better = Comparator<Owned> { a, b ->
            val d = rank.getValue(a.reading) - rank.getValue(b.reading)
            if (d != 0) d else a.reading.compareTo(b.reading)
        }
        // The best reading among all readings that start with the typed codes. So Hsu "n" shows ㄋ
        // (many readings start with ㄋ) and not ㄣ (a rare syllable that has the same code).
        val bestPrefix = HashMap<String, Owned>()
        for (o in owned) {
            for (n in 1..o.code.length) {
                val pre = o.code.substring(0, n)
                prefixSet.add(pre)
                val cur = bestPrefix[pre]
                if (cur == null || better.compare(o, cur) < 0) bestPrefix[pre] = o
            }
        }
        for (pre in prefixSet) {
            shown[pre] = bestPrefix.getValue(pre).symbols.take(pre.length).joinToString("")
        }
    }

    fun candidatesFor(code: String): List<String> = candidates[code] ?: emptyList()

    /** The readings that have key code [code] and list [cand] among their characters. */
    fun readingsOf(code: String, cand: String): List<String> =
        owners[code]?.filter { dictReadings[it]?.contains(cand) == true } ?: emptyList()

    /** True when [code] is a code or the start of a code. */
    fun isPrefix(code: String): Boolean = prefixSet.contains(code)

    /** Zhuyin symbols to show for the key codes typed so far. */
    fun display(code: String): String = shown[code] ?: code

    companion object {
        fun splitCodePoints(s: String): List<String> {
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

/** Result of one key press: text to send now and whether the engine used the key. */
data class EngineResult(val commit: String, val handled: Boolean)

class Engine(private val table: CodeTable, private val learn: UserFreq? = null) {
    var buffer: String = ""
        private set

    /** Learning on: chosen characters move to the front (the last one chosen first, then by count). */
    var learning: Boolean = true

    /** Recording on: every character that is sent is counted. Off for fields that ask for no personalized learning. */
    var record: Boolean = true

    // The sorted list of the last call, valid for one buffer and one state of [learn].
    private var cacheBuffer = ""
    private var cacheVersion = -1
    private var cacheList: List<String> = emptyList()

    val hasComposition: Boolean get() = buffer.isNotEmpty()
    val composingText: String get() = if (buffer.isEmpty()) "" else table.display(buffer)
    val candidates: List<String>
        get() {
            if (buffer.isEmpty()) return emptyList()
            val base = table.candidatesFor(buffer)
            val l = learn
            if (l == null || !learning || l.size == 0) return base
            if (cacheVersion == l.version && cacheBuffer == buffer) return cacheList
            val sorted = sortByUse(base, l)
            cacheBuffer = buffer
            cacheVersion = l.version
            cacheList = sorted
            return sorted
        }

    // 1. The learned character that was sent last for this reading (largest seq) comes first.
    // 2. The other learned characters follow: count high to low, then the later pick first.
    // 3. The characters never chosen come last, in dictionary order.
    // A character with several readings takes the count of its best entry (and its latest seq for rule 1).
    private fun sortByUse(base: List<String>, l: UserFreq): List<String> {
        class Learned(val cand: String, val count: Int, val seq: Long, val latest: Long)
        val learned = ArrayList<Learned>()
        val others = ArrayList<String>()
        for (cand in base) {
            var best: Entry? = null
            var latest = 0L
            for (reading in table.readingsOf(buffer, cand)) {
                val e = l.entry(reading, cand) ?: continue
                if (e.count <= 0) continue
                if (e.seq > latest) latest = e.seq
                val b = best
                if (b == null || e.count > b.count || (e.count == b.count && e.seq > b.seq)) best = e
            }
            if (best != null) learned.add(Learned(cand, best.count, best.seq, latest)) else others.add(cand)
        }
        if (learned.isEmpty()) return base
        val newest = learned.maxByOrNull { it.latest }!!
        val result = ArrayList<String>(base.size)
        result.add(newest.cand)
        learned.filter { it !== newest }
            .sortedWith(compareByDescending<Learned> { it.count }.thenByDescending { it.seq })
            .forEach { result.add(it.cand) }
        result.addAll(others)
        return result
    }

    /** Count [cand] for the readings of the current buffer. Call before the buffer is cleared. */
    private fun learnSent(cand: String) {
        val l = learn ?: return
        if (!learning || !record || cand.isEmpty()) return
        for (reading in table.readingsOf(buffer, cand)) l.record(reading, cand)
    }

    /** A Zhuyin key. [code] is one key code character. */
    fun pressKey(code: String): EngineResult {
        val next = buffer + code
        if (table.isPrefix(next)) {
            buffer = next
            return EngineResult("", true)
        }
        // Not the start of any reading: send the first candidate, then start again from this key.
        val cands = candidates
        if (cands.isEmpty()) {
            return EngineResult("", true) // nothing to send: ignore the new key
        }
        val sent = cands[0]
        learnSent(sent)
        buffer = if (table.isPrefix(code)) code else ""
        return EngineResult(sent, true)
    }

    /** Space: pick the first candidate. Not handled when nothing is being composed. */
    fun space(): EngineResult {
        if (buffer.isEmpty()) return EngineResult("", false)
        val cands = candidates
        if (cands.isEmpty()) return EngineResult("", true)
        learnSent(cands[0])
        buffer = ""
        return EngineResult(cands[0], true)
    }

    /** Backspace: remove the last key. Not handled when nothing is being composed. */
    fun backspace(): EngineResult {
        if (buffer.isEmpty()) return EngineResult("", false)
        buffer = buffer.dropLast(1)
        return EngineResult("", true)
    }

    /** Pick candidate [index] (a tap on the candidate bar). */
    fun pick(index: Int): EngineResult {
        val cands = candidates
        if (index !in cands.indices) return EngineResult("", false)
        learnSent(cands[index])
        buffer = ""
        return EngineResult(cands[index], true)
    }

    /** Send the first candidate if there is one, and clear. Used before punctuation and Enter. */
    fun confirm(): String {
        val cands = candidates
        val first = cands.firstOrNull() ?: ""
        learnSent(first)
        buffer = ""
        return first
    }

    /** Drop the composition without sending anything. */
    fun reset() {
        buffer = ""
    }
}
