package local.zhuyin.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PressOrderTest {
    // Collects what is sent, as a list of names.
    private class Run {
        val p = PressOrder<String>()
        val sent = ArrayList<String>()
        fun down(id: Int, name: String) { sent.addAll(p.down(id, name)) }
        fun up(id: Int) { p.up(id)?.let { sent.add(it) } }
    }

    @Test
    fun singleTapIsSentOnRelease() {
        val r = Run()
        r.down(0, "A")
        assertTrue(r.sent.isEmpty())
        r.up(0)
        assertEquals(listOf("A"), r.sent)
    }

    @Test
    fun secondFingerLiftsFirstKeepsPressOrder() {
        // A down, B down, B up, A up: the old code sent B then A.
        val r = Run()
        r.down(0, "A")
        r.down(1, "B")
        r.up(1)
        r.up(0)
        assertEquals(listOf("A", "B"), r.sent)
    }

    @Test
    fun firstFingerLiftsFirst() {
        val r = Run()
        r.down(0, "A")
        r.down(1, "B")
        r.up(0)
        r.up(1)
        assertEquals(listOf("A", "B"), r.sent)
    }

    @Test
    fun threeFingersGoInPressOrder() {
        val r = Run()
        r.down(0, "A")
        r.down(1, "B")
        r.down(2, "C")
        r.up(2)
        r.up(0)
        r.up(1)
        assertEquals(listOf("A", "B", "C"), r.sent)
    }

    @Test
    fun keyIsNeverSentTwice() {
        val r = Run()
        r.down(0, "A")
        r.down(1, "B") // sends A
        r.up(0) // A was sent already
        r.up(1)
        assertEquals(listOf("A", "B"), r.sent)
    }

    @Test
    fun longPressKeyIsNotSentAgain() {
        val r = Run()
        r.down(0, "A")
        r.p.markDone(0) // long press or repeat fired
        r.down(1, "B")
        assertTrue(r.sent.isEmpty()) // A is not sent by B
        r.up(1)
        r.up(0)
        assertEquals(listOf("B"), r.sent)
    }

    @Test
    fun keyHeldWhileAnotherIsPressedIsSentAsTap() {
        // A is held (long press not fired yet), B comes down: A is sent now and its timer must stop.
        val r = Run()
        r.down(0, "A")
        val flushed = r.p.down(1, "B")
        assertEquals(listOf("A"), flushed)
        assertTrue(r.p.isDone(0))
    }

    @Test
    fun slideDropsWithoutSending() {
        val r = Run()
        r.down(0, "A")
        r.p.drop(0)
        r.up(0)
        assertTrue(r.sent.isEmpty())
    }

    @Test
    fun upWithoutDownIsIgnored() {
        assertNull(PressOrder<String>().up(5))
    }

    @Test
    fun itemsKeepPressOrder() {
        val p = PressOrder<String>()
        p.down(3, "A")
        p.down(1, "B")
        p.down(2, "C")
        assertEquals(listOf("A", "B", "C"), p.items())
    }
}
