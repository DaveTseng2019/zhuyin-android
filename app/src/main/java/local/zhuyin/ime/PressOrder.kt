package local.zhuyin.ime

/**
 * Decides which pressed keys are sent, and in what order, when several fingers are down.
 * No Android classes here, so it can be unit tested.
 *
 * Rule: keys are sent in the order they were pressed. A key is sent when its finger lifts. When a new
 * finger comes down, the keys that are still held and not yet sent are sent first (in press order),
 * so a key that goes up after a later key is not sent after it.
 * A key that was sent already is never sent again. A key that fired its own long press is never sent.
 */
class PressOrder<K : Any> {
    private class Entry<K>(val item: K) {
        var done = false
    }

    // LinkedHashMap keeps the order in which the fingers came down.
    private val entries = LinkedHashMap<Int, Entry<K>>()

    /** A finger comes down on [item]. Returns the held keys to send now, in press order. */
    fun down(id: Int, item: K): List<K> {
        entries.remove(id)
        val flush = ArrayList<K>()
        for (e in entries.values) {
            if (!e.done) {
                e.done = true
                flush.add(e.item)
            }
        }
        entries[id] = Entry(item)
        return flush
    }

    /** The finger lifts. Returns the key to send, or null when it was sent or handled already. */
    fun up(id: Int): K? {
        val e = entries.remove(id) ?: return null
        return if (e.done) null else e.item
    }

    /** The key did its own job (long press, repeat). It is not sent on release. */
    fun markDone(id: Int) {
        entries[id]?.done = true
    }

    /** The finger left without a send (slide to another key). */
    fun drop(id: Int) {
        entries.remove(id)
    }

    fun isDone(id: Int): Boolean = entries[id]?.done ?: false

    fun has(id: Int): Boolean = entries.containsKey(id)

    operator fun get(id: Int): K? = entries[id]?.item

    /** The held keys, in press order. */
    fun items(): List<K> = entries.values.map { it.item }

    fun clear() = entries.clear()
}
