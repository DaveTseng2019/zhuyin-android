package local.zhuyin.ime

// How often the user picked a character for a reading ("learning", like the Lime IME).
// Pure Kotlin, no Android classes, so JVM unit tests can run it.

/** [count] picks of one (reading, character) pair. [seq] orders the picks in time (larger = later). */
class Entry(val count: Int, val seq: Long)

class UserFreq {
    private val map = HashMap<String, Entry>()
    private var seqCounter = 0L

    /** True when something changed since the last [markSaved]. */
    var dirty = false
        private set

    /** Number of records since the last [markSaved]. */
    var pending = 0
        private set

    /** Increases on every change, so callers can cache a result that depends on the entries. */
    var version = 0
        private set

    val size: Int get() = map.size

    private fun key(reading: String, cand: String) = reading + "\t" + cand

    fun entry(reading: String, cand: String): Entry? = map[key(reading, cand)]

    fun record(reading: String, cand: String) {
        if (reading.isEmpty() || cand.isEmpty()) return
        val k = key(reading, cand)
        val old = map[k]
        seqCounter++
        map[k] = Entry((old?.count ?: 0) + 1, seqCounter)
        if (map.size > MAX_ENTRIES) prune()
        dirty = true
        pending++
        version++
    }

    fun clear() {
        map.clear()
        // The counter restarts: nothing is left that it has to be larger than.
        seqCounter = 0L
        dirty = true
        pending = 0
        version++
    }

    /** Call after [serialize] was handed to a writer. */
    fun markSaved() {
        dirty = false
        pending = 0
    }

    /** Delete the entries with the smallest seq until [KEEP_ENTRIES] are left. */
    private fun prune() {
        val drop = map.size - KEEP_ENTRIES
        if (drop <= 0) return
        val oldest = map.entries.sortedBy { it.value.seq }.take(drop)
        for (e in oldest) map.remove(e.key)
    }

    fun serialize(): String {
        val sb = StringBuilder()
        sb.append(HEADER).append('\n')
        for ((k, e) in map.entries.sortedBy { it.value.seq }) {
            sb.append(k).append('\t').append(e.count).append('\t').append(e.seq).append('\n')
        }
        return sb.toString()
    }

    companion object {
        const val HEADER = "# zhuyin userfreq v1"
        const val MAX_ENTRIES = 5000
        const val KEEP_ENTRIES = 4500

        /** Lines that start with '#' and lines in a wrong format are skipped. Never throws. */
        fun parse(text: String): UserFreq {
            val f = UserFreq()
            try {
                for (line in text.lineSequence()) {
                    if (line.isEmpty() || line[0] == '#') continue
                    val p = line.split('\t')
                    if (p.size != 4) continue
                    if (p[0].isEmpty() || p[1].isEmpty()) continue
                    val count = p[2].toIntOrNull() ?: continue
                    val seq = p[3].toLongOrNull() ?: continue
                    if (count <= 0 || seq <= 0) continue
                    f.map[f.key(p[0], p[1])] = Entry(count, seq)
                    if (seq > f.seqCounter) f.seqCounter = seq
                }
                if (f.map.size > MAX_ENTRIES) f.prune()
            } catch (e: Exception) {
                // notes: a broken file gives what was read so far. The file is rewritten on the next save.
            }
            f.dirty = false
            f.pending = 0
            f.version++
            return f
        }
    }
}
