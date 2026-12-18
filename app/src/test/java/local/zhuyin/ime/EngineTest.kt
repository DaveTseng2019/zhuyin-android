package local.zhuyin.ime

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

    // ---- Learning (frequently used characters first) ----

    /** Type [keys], then pick [cand] from the list on the bar. */
    private fun choose(e: Engine, keys: String, cand: String) {
        type(e, keys)
        val i = e.candidates.indexOf(cand)
        assertTrue("$cand is a candidate", i >= 0)
        assertEquals(cand, e.pick(i).commit)
    }

    private fun candsOf(e: Engine, keys: String): List<String> {
        type(e, keys)
        val l = e.candidates
        e.reset()
        return l
    }

    @Test
    fun withoutLearnOrEmptyLearnTheOrderIsTheDictionaryOrder() {
        val base = dachen.candidatesFor("su3")
        assertEquals(base, candsOf(Engine(dachen), "su3"))
        assertEquals(base, candsOf(Engine(dachen, UserFreq()), "su3"))
    }

    @Test
    fun pickedCharacterIsFirstNextTimeAndCounted() {
        val f = UserFreq()
        val e = Engine(dachen, f)
        val base = dachen.candidatesFor("su3")
        val third = base[2]
        choose(e, "su3", third)
        assertEquals(1, f.entry("ㄋㄧˇ", third)!!.count)
        val after = candsOf(e, "su3")
        assertEquals(third, after[0])
        // The others keep the dictionary order behind it.
        assertEquals(base.filter { it != third }, after.drop(1))
        assertEquals(base.size, after.size)
    }

    @Test
    fun lastPickFirstThenHigherCountThenTheLaterPickThenDictionaryOrder() {
        val f = UserFreq()
        val e = Engine(dachen, f)
        val base = dachen.candidatesFor("su3")
        val a = base[3]
        val b = base[4]
        val c = base[5]
        val d = base[6]
        choose(e, "su3", a)
        choose(e, "su3", a) // a: 2
        choose(e, "su3", b) // b: 1
        choose(e, "su3", c) // c: 1, later than b
        choose(e, "su3", d) // d: 1, the last pick: first
        val rest = base.filter { it != a && it != b && it != c && it != d }
        // d (last pick), then a (count 2), then c before b (equal count, c is later), then the dictionary order.
        assertEquals(listOf(d, a, c, b) + rest, candsOf(e, "su3"))
    }

    @Test
    fun lastPickBeatsHigherCountAndComesBackOnTheNextPick() {
        // Pick 你 ten times, then 擬 once: 擬 first, then 你. Pick 你 once more: 你 first, then 擬.
        val f = UserFreq()
        val e = Engine(dachen, f)
        val base = dachen.candidatesFor("su3")
        val ni = base[0]
        val ni3 = base[2]
        repeat(10) { choose(e, "su3", ni) }
        choose(e, "su3", ni3)
        val rest = base.filter { it != ni && it != ni3 }
        assertEquals(listOf(ni3, ni) + rest, candsOf(e, "su3"))
        choose(e, "su3", ni)
        assertEquals(listOf(ni, ni3) + rest, candsOf(e, "su3"))
    }

    @Test
    fun spaceSendsTheLearnedFirstCharacterAndCountsIt() {
        val f = UserFreq()
        val e = Engine(dachen, f)
        val x = dachen.candidatesFor("su3")[2]
        choose(e, "su3", x)
        type(e, "su3")
        assertEquals(x, e.space().commit)
        assertEquals(2, f.entry("ㄋㄧˇ", x)!!.count)
    }

    @Test
    fun autoSendOfTheNextReadingUsesAndCountsTheLearnedCharacter() {
        val f = UserFreq()
        val e = Engine(dachen, f)
        val x = dachen.candidatesFor("su3")[2]
        choose(e, "su3", x)
        assertEquals(x, type(e, "su3cl3")) // ㄋㄧˇ then ㄏㄠˇ: the first is sent by itself
        assertEquals(2, f.entry("ㄋㄧˇ", x)!!.count)
        assertNull(f.entry("ㄏㄠˇ", "好")) // the second reading is still being typed
    }

    @Test
    fun confirmCountsTheFirstCandidate() {
        val f = UserFreq()
        val e = Engine(dachen, f)
        type(e, "su3")
        assertEquals("你", e.confirm())
        assertEquals(1, f.entry("ㄋㄧˇ", "你")!!.count)
        assertEquals("", e.confirm()) // nothing left: no record
        assertEquals(1, f.size)
    }

    @Test
    fun aCharacterWithSeveralReadingsTakesItsLargestEntry() {
        // The real dictionary has no character that sits in two readings of the same Hsu code
        // (checked 2026-12-18), so this uses a small dictionary. ㄐ and ㄓ are both key j in Hsu.
        val small = CodeTable(
            Dictionary(linkedMapOf("ㄐ" to listOf("甲", "乙"), "ㄓ" to listOf("甲", "丙"))),
            KeyCodes.HSU,
        )
        assertEquals(listOf("甲", "乙", "丙"), small.candidatesFor("j"))
        assertEquals(listOf("ㄐ", "ㄓ"), small.readingsOf("j", "甲"))
        assertEquals(listOf("ㄓ"), small.readingsOf("j", "丙"))
        val f = UserFreq()
        repeat(2) { f.record("ㄐ", "甲") } // 甲: 2 under ㄐ, 2 under ㄓ (the sum would be 4)
        repeat(2) { f.record("ㄓ", "甲") }
        repeat(3) { f.record("ㄓ", "丙") } // 丙: 3
        val e = Engine(small, f)
        type(e, "j")
        // Largest entry, not the sum: 丙 (3) before 甲 (2). 乙 was never picked and stays last.
        assertEquals(listOf("丙", "甲", "乙"), e.candidates)
        // Sending 甲 counts it under every reading of the code that lists it.
        e.pick(1)
        assertEquals(3, f.entry("ㄐ", "甲")!!.count)
        assertEquals(3, f.entry("ㄓ", "甲")!!.count)
        assertEquals(3, f.entry("ㄓ", "丙")!!.count)
        // 甲 is now 3 with a later seq than 丙 (3): the later pick goes first.
        type(e, "j")
        assertEquals(listOf("甲", "丙", "乙"), e.candidates)
    }

    @Test
    fun learningOffNeitherSortsNorRecords() {
        val f = UserFreq()
        val base = dachen.candidatesFor("su3")
        f.record("ㄋㄧˇ", base[3]) // there is something to sort by
        val e = Engine(dachen, f)
        e.learning = false
        assertEquals(base, candsOf(e, "su3"))
        choose(e, "su3", base[4])
        assertNull(f.entry("ㄋㄧˇ", base[4]))
        assertEquals(1, f.size)
        e.learning = true
        assertEquals(base[3], candsOf(e, "su3")[0]) // on again: sorted
    }

    @Test
    fun recordOffStillSortsButDoesNotRecord() {
        val f = UserFreq()
        val base = dachen.candidatesFor("su3")
        f.record("ㄋㄧˇ", base[3])
        val e = Engine(dachen, f)
        e.record = false
        assertEquals(base[3], candsOf(e, "su3")[0])
        type(e, "su3")
        e.pick(0)
        type(e, "su3")
        e.space()
        type(e, "su3")
        e.confirm()
        type(e, "su3cl3")
        assertEquals(1, f.size)
        assertEquals(1, f.entry("ㄋㄧˇ", base[3])!!.count)
    }

    @Test
    fun sortedListIsRefreshedAfterEveryRecord() {
        // The sorted list is cached per buffer. A pick in between must not leave an old list behind.
        val f = UserFreq()
        val e = Engine(dachen, f)
        val base = dachen.candidatesFor("su3")
        type(e, "su3")
        assertEquals(base, e.candidates)
        e.pick(2)
        type(e, "su3")
        assertEquals(base[2], e.candidates[0])
        f.clear() // the store was cleared from the settings page
        assertEquals(base, e.candidates)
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
