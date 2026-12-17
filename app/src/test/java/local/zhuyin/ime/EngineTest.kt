package local.zhuyin.ime

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineTest {
    companion object {
        // Unit tests run with the module folder (app/) as working directory.
        val dict: Dictionary by lazy {
            Dictionary.parse(File("src/main/assets/dict.txt").readText(Charsets.UTF_8))
        }
        val dachen: CodeTable by lazy { CodeTable(dict, KeyCodes.DACHEN) }
        val hsu: CodeTable by lazy { CodeTable(dict, KeyCodes.HSU) }
    }

    private fun type(engine: Engine, keys: String): String {
        val sb = StringBuilder()
        for (ch in keys) sb.append(engine.pressKey(ch.toString()).commit)
        return sb.toString()
    }

    @Test
    fun dictionaryLoads() {
        assertTrue(dict.readings.size > 1400)
        assertEquals("你", dict.readings.getValue("ㄋㄧˇ")[0])
        assertEquals("好", dict.readings.getValue("ㄏㄠˇ")[0])
    }

    @Test
    fun dachenKeysBuildReadingAndCandidates() {
        val e = Engine(dachen)
        type(e, "su3") // ㄋ ㄧ ˇ
        assertEquals("ㄋㄧˇ", e.composingText)
        assertEquals("你", e.candidates[0])
    }

    @Test
    fun dachenNiHaoTypedWithoutPicking() {
        val e = Engine(dachen)
        // ㄋㄧˇ then ㄏㄠˇ. The second reading starts, so 你 is sent by itself.
        val sent = type(e, "su3cl3")
        assertEquals("你", sent)
        assertEquals("ㄏㄠˇ", e.composingText)
        val r = e.space()
        assertTrue(r.handled)
        assertEquals("好", r.commit)
        assertFalse(e.hasComposition)
    }

    @Test
    fun hsuNiHaoTypedWithoutPicking() {
        val e = Engine(hsu)
        // Hsu: ㄋ=n ㄧ=e ˇ=f, ㄏ=h ㄠ=w ˇ=f
        val sent = type(e, "nefhwf")
        assertEquals("你", sent)
        assertEquals("ㄏㄠˇ", e.composingText)
        assertEquals("好", e.space().commit)
    }

    @Test
    fun hsuRepeatedKeyCodes() {
        // j is ㄐ, ㄓ and ˋ. l is ㄌ, ㄥ and ㄦ.
        val j = hsu.candidatesFor("j")
        assertTrue(j.containsAll(listOf("ㄐ", "ㄓ", "ˋ")))
        val l = hsu.candidatesFor("l")
        assertTrue(l.containsAll(listOf("ㄌ", "ㄥ", "ㄦ")))
        // ㄦˊ is code "ld". 而 is read ㄦˊ.
        assertTrue(hsu.candidatesFor("ld").contains("而"))
        // The collision list names the readings that share a code.
        val coll = hsu.collisions.first { it.code == "l" }
        assertTrue(coll.readings.containsAll(listOf("ㄌ", "ㄥ", "ㄦ")))
        assertEquals(0, dachen.collisions.size)
    }

    @Test
    fun hsuShowsTheSymbolThatFitsTheReading() {
        val e = Engine(hsu)
        type(e, "n") // ㄋ starts many more readings than ㄣ
        assertEquals("ㄋ", e.composingText)
        e.reset()
        type(e, "ji") // ji: only ㄓㄞ is a reading
        assertEquals("ㄓㄞ", e.composingText)
        e.reset()
        type(e, "je") // je: only ㄐㄧ is a reading
        assertEquals("ㄐㄧ", e.composingText)
        e.reset()
        type(e, "nef")
        assertEquals("ㄋㄧˇ", e.composingText)
    }

    @Test
    fun symbolCandidatesComeLast() {
        val symbols = KeyCodes.HSU.keys
        for (table in listOf(dachen, hsu)) {
            val codes = if (table === hsu) KeyCodes.HSU else KeyCodes.DACHEN
            fun isSymbol(c: String) = CodeTable.splitCodePoints(c).all { codes.containsKey(it) }
            for ((code, list) in table.candidates) {
                val firstSymbol = list.indexOfFirst { isSymbol(it) }
                if (firstSymbol >= 0) {
                    assertTrue("symbols not last for $code", list.drop(firstSymbol).all { isSymbol(it) })
                }
            }
        }
        assertTrue(symbols.isNotEmpty())
    }

    @Test
    fun toneKeyAloneGivesTheToneMark() {
        val e = Engine(dachen)
        type(e, "3")
        assertEquals("ˇ", e.composingText)
        assertEquals("ˇ", e.candidates[0])
    }

    @Test
    fun keyThatCannotContinueWithNoCandidateIsIgnored() {
        // Find a code prefix that is not a code itself, and a key that cannot follow it.
        val codes = dachen.candidates.keys
        val allKeys = KeyCodes.DACHEN.values.toSet()
        var tested = false
        for (code in codes) {
            for (n in 1 until code.length) {
                val p = code.substring(0, n)
                if (codes.contains(p)) continue
                val bad = allKeys.firstOrNull { !dachen.isPrefix(p + it) } ?: continue
                val e = Engine(dachen)
                type(e, p)
                assertTrue(e.candidates.isEmpty())
                val r = e.pressKey(bad)
                assertEquals("", r.commit)
                assertEquals(p, e.buffer)
                tested = true
                break
            }
            if (tested) break
        }
        assertTrue("no incomplete prefix found", tested)
    }

    @Test
    fun backspaceRemovesTheLastKeyThenPassesThrough() {
        val e = Engine(dachen)
        type(e, "su")
        assertTrue(e.backspace().handled)
        assertEquals("ㄋ", e.composingText)
        assertTrue(e.backspace().handled)
        assertFalse(e.hasComposition)
        assertFalse(e.backspace().handled) // empty: the service deletes the previous char
    }

    @Test
    fun spaceWithoutCompositionIsNotHandled() {
        val e = Engine(dachen)
        assertFalse(e.space().handled)
    }

    @Test
    fun spaceOnIncompleteReadingKeepsTheBuffer() {
        val e = Engine(dachen)
        val codes = dachen.candidates.keys
        val p = codes.flatMap { c -> (1 until c.length).map { c.substring(0, it) } }.first { !codes.contains(it) }
        type(e, p)
        val r = e.space()
        assertTrue(r.handled)
        assertEquals("", r.commit)
        assertEquals(p, e.buffer)
    }

    @Test
    fun pickSendsThatCandidateAndClears() {
        val e = Engine(dachen)
        type(e, "su3")
        val third = e.candidates[2]
        val r = e.pick(2)
        assertEquals(third, r.commit)
        assertFalse(e.hasComposition)
        assertFalse(e.pick(0).handled)
    }

    @Test
    fun pickOutOfRangeIsNotHandled() {
        val e = Engine(dachen)
        type(e, "su3")
        assertFalse(e.pick(10000).handled)
        assertTrue(e.hasComposition)
    }

    @Test
    fun confirmSendsFirstCandidateOrNothing() {
        val e = Engine(dachen)
        type(e, "su3")
        assertEquals("你", e.confirm())
        assertFalse(e.hasComposition)
        assertEquals("", e.confirm())
    }

    @Test
    fun resetDropsTheCompositionWithoutText() {
        val e = Engine(dachen)
        type(e, "su3")
        e.reset()
        assertFalse(e.hasComposition)
        assertEquals("", e.composingText)
        assertTrue(e.candidates.isEmpty())
    }

    @Test
    fun everyDachenAndHsuCodeIsOneCharacter() {
        for (m in listOf(KeyCodes.DACHEN, KeyCodes.HSU)) {
            for ((sym, code) in m) assertEquals("code of $sym", 1, code.length)
        }
        assertEquals(41, KeyCodes.DACHEN.size) // 37 symbols + 4 tone marks
        assertEquals(41, KeyCodes.HSU.size)
    }
}
