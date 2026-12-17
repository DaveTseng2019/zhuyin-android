package local.zhuyin.ime

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CursorTrackerTest {
    @Test
    fun ownCommitDoesNotDropComposition() {
        val t = CursorTracker()
        t.reset(2)
        t.sync(composing = false)
        t.committed(1) // we sent one character, then started a new composition
        assertFalse(t.onSelection(composing = true, start = 3, end = 3))
    }

    @Test
    fun userMovesCursorDuringCompositionDropsIt() {
        val t = CursorTracker()
        t.reset(5)
        t.sync(composing = false)
        assertTrue(t.onSelection(composing = true, start = 1, end = 1))
    }

    @Test
    fun selectingTextDuringCompositionDropsIt() {
        val t = CursorTracker()
        t.reset(5)
        assertTrue(t.onSelection(composing = true, start = 2, end = 5))
    }

    @Test
    fun lateEventAfterBackspaceKeyEventDoesNotDropComposition() {
        // Backspace is a key event: the cursor moves 5 -> 4 in the editor, the event comes later.
        // The user types the next Zhuyin right away, so the event arrives during the composition.
        val t = CursorTracker()
        t.reset(5)
        t.sync(composing = false)
        t.unknown() // fixed code: Backspace sent as a key event
        t.sync(composing = false) // the next key press
        assertFalse(t.onSelection(composing = true, start = 4, end = 4))
    }

    @Test
    fun withoutTheFixTheLateEventLooksLikeAUserMove() {
        // The old behavior: the position stayed 5 after the key event, so the late event (4) was out of range.
        val t = CursorTracker()
        t.reset(5)
        t.sync(composing = false)
        // no unknown() here
        assertTrue(t.onSelection(composing = true, start = 4, end = 4))
    }

    @Test
    fun afterUnknownTheNextEventBecomesTheBase() {
        val t = CursorTracker()
        t.unknown()
        assertFalse(t.onSelection(composing = true, start = 7, end = 7))
        // Later, a real move is detected again.
        assertTrue(t.onSelection(composing = true, start = 1, end = 1))
    }

    @Test
    fun withoutCompositionEventsJustUpdateThePosition() {
        val t = CursorTracker()
        t.reset(0)
        assertFalse(t.onSelection(composing = false, start = 9, end = 9))
        t.sync(composing = false)
        t.committed(1)
        assertFalse(t.onSelection(composing = true, start = 10, end = 10))
    }
}
