package local.zhuyin.ime

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AssocTest {
    companion object {
        // Unit tests run with the module folder (app/) as working directory.
        val table: AssocTable by lazy {
            AssocTable.parse(File("src/main/assets/assoc.txt").readText(Charsets.UTF_8))
        }
    }

    private fun state() = AssocState { table }

    @Test
    fun tableLoads() {
        assertTrue(table.size > 5000)
    }

    @Test
    fun todayStartsWithDay() {
        assertEquals("天", table.lookup("今")[0])
    }

    @Test
    fun todayDayGivesSentenceEndings() {
        val l = table.lookup("今天")
        assertEquals(listOf("的", "在", "是", "有", "會", "能"), l.take(6))
        assertEquals("氣", l[6])
    }

    @Test
    fun taiwanFirstTwoAreWanAndBei() {
        val l = table.lookup("臺")
        assertEquals("灣", l[0])
        assertEquals("北", l[1])
    }

    @Test
    fun noiseIsHidden() {
        val l = table.lookup("今")
        assertFalse(l.contains("天的"))
        assertTrue(l.contains("天"))
    }

    @Test
    fun beKeepsNotBe() {
        assertTrue(table.lookup("是").contains("不是"))
    }

    @Test
    fun birthdayHappyFirst() {
        assertEquals("快樂", table.lookup("生日")[0])
    }

    @Test
    fun unknownCharacterGivesEmptyList() {
        assertTrue(table.lookup("龘").isEmpty())
        assertTrue(table.lookup("").isEmpty())
        assertTrue(table.lookup("a").isEmpty())
    }

    @Test
    fun pickAppendsAndQueriesAgain() {
        val s = state()
        s.committed("今")
        assertTrue(s.active)
        assertEquals("天", s.list[0])
        val sent = s.pick(0)
        assertEquals("天", sent)
        assertEquals("今天", s.context)
        assertEquals("的", s.list[0])
    }

    @Test
    fun pickWithBadIndexSendsNothing() {
        val s = state()
        s.committed("今")
        assertEquals("", s.pick(999))
        assertEquals("今", s.context)
    }

    @Test
    fun contextKeepsThreeCharacters() {
        val s = state()
        s.committed("一")
        s.committed("二")
        s.committed("三")
        s.committed("四")
        assertEquals("二三四", s.context)
        s.committed("五六")
        assertEquals("四五六", s.context)
    }

    @Test
    fun noDuplicateTails() {
        for (q in listOf("今", "今天", "是", "不", "我", "你好", "臺", "生日快")) {
            val l = table.lookup(q)
            assertEquals(q, l.size, l.toSet().size)
            assertTrue(q, l.size <= AssocTable.MAX)
        }
    }

    @Test
    fun extensionCharacterIsNotSplit() {
        // U+20000 is outside the BMP (two UTF-16 units). It must stay one character.
        val t = AssocTable.parse("\uD840\uDC00\t\uD840\uDC01 \uD840\uDC01\uD840\uDC02\n甲\t乙\n")
        assertEquals(listOf("\uD840\uDC01", "\uD840\uDC01\uD840\uDC02"), t.lookup("\uD840\uDC00"))
        // The tail after a 2-character context also starts at a character boundary.
        assertEquals(listOf("\uD840\uDC02"), t.lookup("\uD840\uDC00\uD840\uDC01"))
        // Context of 3 characters: only the last 3 count.
        val s = AssocState { t }
        s.committed("\uD840\uDC00")
        assertEquals("\uD840\uDC00", s.context)
        s.committed("甲乙丙")
        assertEquals("甲乙丙", s.context)
    }

    @Test
    fun noDataOrDisabledGivesEmptyList() {
        val none = AssocState { null }
        none.committed("今")
        assertFalse(none.active)
        assertTrue(none.list.isEmpty())
        val off = state()
        off.enabled = false
        off.committed("今")
        assertFalse(off.active)
        assertEquals("", off.context)
        off.enabled = true
        off.committed("今")
        assertTrue(off.active)
        off.clear()
        assertFalse(off.active)
    }

    @Test
    fun longerContextComesFirst() {
        // After 生日: words of "生日" first (快樂), then the ones of "日".
        val l = table.lookup("生日")
        assertTrue(l.indexOf("快樂") < l.indexOf("本") || !l.contains("本"))
    }
}
