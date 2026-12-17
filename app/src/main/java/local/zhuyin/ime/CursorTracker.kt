package local.zhuyin.ime

/**
 * Follows where the cursor is while a Zhuyin is being typed, to see when the user moves it.
 * No Android classes here, so it can be unit tested.
 *
 * base..expected is the range the cursor may be in when only our own actions moved it.
 * -1 means unknown (after a key event or a restart): the next selection event becomes the base.
 */
class CursorTracker {
    private var base = -1
    private var expected = -1

    /** A new input field: the editor told us the cursor (or -1). */
    fun reset(position: Int) {
        base = position
        expected = position
    }

    /** Position unknown until the next selection event. */
    fun unknown() = reset(-1)

    /** We committed [length] characters. The cursor moves by that much. */
    fun committed(length: Int) {
        if (expected >= 0) expected += length
    }

    /** A key is pressed. Without a composition, the cursor range is known again. */
    fun sync(composing: Boolean) {
        if (!composing) base = expected
    }

    /**
     * A selection event from the editor. Returns true when the user moved the cursor (or selected text)
     * during a composition, so the composition must be dropped.
     */
    fun onSelection(composing: Boolean, start: Int, end: Int): Boolean {
        if (!composing || base < 0) {
            // Nothing is composed, or the position was unknown: this event is the new base.
            base = start
            expected = start
            return false
        }
        if (start == end && start in base..expected) {
            // Our own commit (a late event may show an older position, still in range).
            base = start
            return false
        }
        base = start
        expected = start
        return true
    }
}
