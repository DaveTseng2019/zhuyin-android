package local.zhuyin.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UserFreqTest {
    @Test
    fun recordCountsAndSeqGrow() {
        val f = UserFreq()
        f.record("ㄋㄧˇ", "你")
        f.record("ㄏㄠˇ", "好")
        f.record("ㄋㄧˇ", "你")
        val a = f.entry("ㄋㄧˇ", "你")!!
        val b = f.entry("ㄏㄠˇ", "好")!!
        assertEquals(2, a.count)
        assertEquals(1, b.count)
        assertTrue("the later pick has the larger seq", a.seq > b.seq)
        assertEquals(2, f.size)
        assertNull(f.entry("ㄋㄧˇ", "好"))
    }

    @Test
    fun dirtyAndPendingFollowRecordAndSave() {
        val f = UserFreq()
        assertFalse(f.dirty)
        f.record("a", "b")
        f.record("a", "c")
        assertTrue(f.dirty)
        assertEquals(2, f.pending)
        f.markSaved()
        assertFalse(f.dirty)
        assertEquals(0, f.pending)
    }

    @Test
    fun clearEmptiesAndMarksDirty() {
        val f = UserFreq()
        f.record("a", "b")
        f.markSaved()
        f.clear()
        assertEquals(0, f.size)
        assertTrue(f.dirty)
        assertNull(f.entry("a", "b"))
    }

    @Test
    fun serializeThenParseGivesTheSame() {
        val f = UserFreq()
        f.record("ㄋㄧˇ", "你")
        f.record("ㄏㄠˇ", "好")
        f.record("ㄋㄧˇ", "你")
        val text = f.serialize()
        assertEquals("# zhuyin userfreq v1", text.lines()[0])
        val g = UserFreq.parse(text)
        assertEquals(f.size, g.size)
        for (k in listOf("ㄋㄧˇ" to "你", "ㄏㄠˇ" to "好")) {
            val x = f.entry(k.first, k.second)!!
            val y = g.entry(k.first, k.second)!!
            assertEquals(x.count, y.count)
            assertEquals(x.seq, y.seq)
        }
        assertFalse("a loaded file is not dirty", g.dirty)
        assertEquals(text, g.serialize())
    }

    @Test
    fun seqContinuesFromTheLargestAfterParse() {
        val g = UserFreq.parse("# zhuyin userfreq v1\nr\tc\t4\t77\n")
        g.record("r", "d")
        assertEquals(78L, g.entry("r", "d")!!.seq)
    }

    @Test
    fun parseSkipsBadLinesWithoutThrowing() {
        val text = listOf(
            "# zhuyin userfreq v1",
            "# another comment",
            "",
            "only-one-field",
            "r\tc\t2", // 3 fields
            "r\tc\tx\t5", // count is not a number
            "r\tc\t2\ty", // seq is not a number
            "r\tc\t0\t5", // count 0
            "r\tc\t-1\t5", // negative count
            "\tc\t2\t5", // empty reading
            "r\t\t2\t5", // empty character
            "r\tc\t2\t5\textra", // 5 fields
            "ㄋㄧˇ\t你\t3\t9", // the only good line
        ).joinToString("\n")
        val f = UserFreq.parse(text)
        assertEquals(1, f.size)
        assertEquals(3, f.entry("ㄋㄧˇ", "你")!!.count)
        assertEquals(0, UserFreq.parse("").size)
        assertEquals(0, UserFreq.parse("\u0000\u0001 garbage \t\t\t").size)
    }

    @Test
    fun overTheLimitKeepsTheNewest4500() {
        val f = UserFreq()
        for (i in 0..5000) f.record("r$i", "c$i") // 5001 records
        assertEquals(4500, f.size)
        // The first 501 (smallest seq) are gone, the rest stay.
        for (i in 0..500) assertNull("r$i should be deleted", f.entry("r$i", "c$i"))
        for (i in 501..5000) assertNotNull("r$i should stay", f.entry("r$i", "c$i"))
    }

    @Test
    fun anEntryThatWasUsedAgainSurvivesThePrune() {
        val f = UserFreq()
        for (i in 0 until 5000) f.record("r$i", "c$i")
        assertEquals(5000, f.size) // exactly at the limit: nothing deleted
        f.record("r0", "c0") // the oldest becomes the newest
        f.record("new", "x") // 5001 entries: prune
        assertEquals(4500, f.size)
        assertEquals(2, f.entry("r0", "c0")!!.count)
        assertNull(f.entry("r1", "c1"))
    }

    @Test
    fun parseOfAnOversizedFileKeepsTheNewest4500() {
        val sb = StringBuilder("# zhuyin userfreq v1\n")
        for (i in 1..5200) sb.append("r$i\tc$i\t1\t$i\n")
        val f = UserFreq.parse(sb.toString())
        assertEquals(4500, f.size)
        assertNull(f.entry("r700", "c700")) // seq 700 is among the 700 smallest
        assertNotNull(f.entry("r701", "c701"))
        assertNotNull(f.entry("r5200", "c5200"))
    }
}
