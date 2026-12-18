package local.zhuyin.ime

import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutsTest {
    private fun keys(l: Layout) = l.rows.flatten()

    private fun texts(l: Layout) = keys(l).filter { it.kind == KeyKind.TEXT }

    // ---- Numbers page ----

    @Test
    fun numbersPageHasFiveRowsLikeDachen() {
        assertEquals(5, Layouts.numbers.rows.size)
        assertEquals(Layouts.dachen.rows.size, Layouts.numbers.rows.size)
    }

    @Test
    fun numbersPageKeysAndLongPresses() {
        val rows = Layouts.numbers.rows
        assertEquals(listOf("1", "2", "3", "BACKSPACE"), rows[0].map { it.name })
        assertEquals(listOf("4", "5", "6", "-"), rows[1].map { it.name })
        assertEquals(listOf("7", "8", "9", "/"), rows[2].map { it.name })
        assertEquals(listOf(".", "0", ",", ":"), rows[3].map { it.name })
        assertEquals(listOf("ZHUYIN", "SYMBOLS", "SPACE", "ENTER"), rows[4].map { it.name })
        assertEquals("+", rows[1][3].longText)
        assertEquals("*", rows[2][3].longText)
        assertEquals("%", rows[3][0].longText)
        assertEquals("#", rows[3][2].longText)
        assertEquals("=", rows[3][3].longText)
    }

    @Test
    fun numbersPageOutputsHalfWidthAscii() {
        val outputs = texts(Layouts.numbers).flatMap { listOfNotNull(it.text, it.longText) }
        assertTrue(outputs.isNotEmpty())
        for (o in outputs) assertTrue("'$o' is not half-width ASCII", o.length == 1 && o[0].code in 0x21..0x7e)
    }

    @Test
    fun numbersPageDigitsAre28() {
        for (k in texts(Layouts.numbers)) assertEquals(28f, k.size, 0f)
    }

    @Test
    fun numbersPageIsReachableFromEveryPage() {
        for (l in listOf(Layouts.dachen, Layouts.hsu, Layouts.hsuLetters, Layouts.english, Layouts.symbols, Layouts.symbolsEnglish)) {
            val k = keys(l).singleOrNull { it.kind == KeyKind.NUMBERS }
            assertNotNull(k)
            assertEquals("123", k!!.label)
        }
    }

    @Test
    fun numbersKeyIsRightOfSymbolsKey() {
        for (l in listOf(Layouts.dachen, Layouts.hsu, Layouts.hsuLetters, Layouts.english)) {
            val row = l.rows.last()
            val i = row.indexOfFirst { it.kind == KeyKind.SYMBOLS }
            assertEquals(KeyKind.NUMBERS, row[i + 1].kind)
        }
    }

    @Test
    fun everyPageCanGoToTheOtherPages() {
        // Symbols page: back to Zhuyin and on to numbers. Numbers page: Zhuyin and symbols.
        assertTrue(keys(Layouts.symbols).any { it.kind == KeyKind.ZHUYIN_PAGE })
        assertTrue(keys(Layouts.numbers).any { it.kind == KeyKind.ZHUYIN_PAGE })
        assertTrue(keys(Layouts.numbers).any { it.kind == KeyKind.SYMBOLS })
    }

    // ---- Hsu with letters only ----

    @Test
    fun hsuLettersHasTheSameKeysInTheSamePlaces() {
        assertEquals(Layouts.hsu.rows.size, Layouts.hsuLetters.rows.size)
        for ((a, b) in Layouts.hsu.rows.zip(Layouts.hsuLetters.rows)) {
            assertEquals(a.map { it.name }, b.map { it.name })
            assertEquals(a.map { it.kind }, b.map { it.kind })
            assertEquals(a.map { it.code }, b.map { it.code })
            assertEquals(a.map { it.weight }, b.map { it.weight })
        }
    }

    @Test
    fun hsuLettersDrawsOnlyLowercaseLetters() {
        val letterKeys = keys(Layouts.hsuLetters).filter { it.kind == KeyKind.ZHUYIN || it.kind == KeyKind.NONE }
        assertEquals(26, letterKeys.size) // all 26 letters, including the disabled q
        for (k in letterKeys) {
            assertEquals(k.name, k.label)
            assertTrue(k.label.single() in 'a'..'z')
            assertNull("no corner text", k.sub)
            assertEquals(24f, k.size, 0f)
        }
    }

    @Test
    fun hsuLettersQKeyIsDisabled() {
        val q = keys(Layouts.hsuLetters).first { it.name == "q" }
        assertEquals(KeyKind.NONE, q.kind)
    }

    @Test
    fun hsuLettersHasNoZhuyinOrToneMarkOnAnyKey() {
        for (k in keys(Layouts.hsuLetters)) {
            for (c in k.label) assertFalse("Zhuyin/tone '$c' on key ${k.name}", c in '\u3105'..'\u312f' || c in "ˊˇˋ˙")
        }
    }

    @Test
    fun hsuDefaultStillHasZhuyinAndCornerLetter() {
        val f = keys(Layouts.hsu).first { it.name == "f" }
        assertEquals("ㄈˇ", f.label)
        assertEquals("f", f.sub)
    }

    // ---- Page choice ----

    @Test
    fun forPageChoosesTheLayout() {
        assertSame(Layouts.dachen, Layouts.forPage(Page.ZHUYIN, KeyboardType.DACHEN, false))
        assertSame(Layouts.dachen, Layouts.forPage(Page.ZHUYIN, KeyboardType.DACHEN, true)) // letters only: Hsu only
        assertSame(Layouts.hsu, Layouts.forPage(Page.ZHUYIN, KeyboardType.HSU, false))
        assertSame(Layouts.hsuLetters, Layouts.forPage(Page.ZHUYIN, KeyboardType.HSU, true))
        assertSame(Layouts.symbols, Layouts.forPage(Page.SYMBOLS, KeyboardType.HSU, true))
        assertSame(Layouts.numbers, Layouts.forPage(Page.NUMBERS, KeyboardType.DACHEN, false))
        assertSame(Layouts.symbolsEnglish, Layouts.forPage(Page.SYMBOLS, KeyboardType.DACHEN, false, Lang.EN))
        assertSame(Layouts.numbersEnglish, Layouts.forPage(Page.NUMBERS, KeyboardType.HSU, false, Lang.EN))
        assertSame(Layouts.english, Layouts.forPage(Page.ENGLISH, KeyboardType.DACHEN, false, Lang.EN))
        assertSame(Layouts.english, Layouts.forPage(Page.ENGLISH, KeyboardType.HSU, true, Lang.EN))
        assertSame(Layouts.englishShift, Layouts.forPage(Page.ENGLISH, KeyboardType.HSU, false, Lang.EN, Shift.ONCE))
        assertSame(Layouts.englishCaps, Layouts.forPage(Page.ENGLISH, KeyboardType.DACHEN, false, Lang.EN, Shift.LOCK))
    }

    // ---- Which page opens for which field ----

    private fun field(cls: Int, variation: Int = 0) = FieldKind.of(cls or variation)

    @Test
    fun fieldConstantsMatchAndroid() {
        // The copies in FieldKind must be the values of EditorInfo (constants of the android.jar of the build).
        assertEquals(EditorInfo.TYPE_CLASS_NUMBER, 0x2)
        assertEquals(EditorInfo.TYPE_TEXT_VARIATION_PASSWORD, 0x80)
        assertEquals(EditorInfo.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, 0x90)
        assertEquals(EditorInfo.TYPE_TEXT_VARIATION_WEB_PASSWORD, 0xe0)
        assertEquals(EditorInfo.TYPE_NUMBER_VARIATION_PASSWORD, 0x10)
        assertEquals(EditorInfo.TYPE_MASK_VARIATION, 0xff0)
        assertEquals(EditorInfo.TYPE_MASK_CLASS, 0xf)
    }

    @Test
    fun textFieldOpensZhuyin() {
        val f = field(EditorInfo.TYPE_CLASS_TEXT)
        assertEquals(Page.ZHUYIN, f.startPage)
        assertTrue(f.zhuyinEnabled)
    }

    @Test
    fun numberPhoneAndDateFieldsOpenNumbers() {
        for (cls in listOf(EditorInfo.TYPE_CLASS_NUMBER, EditorInfo.TYPE_CLASS_PHONE, EditorInfo.TYPE_CLASS_DATETIME)) {
            val f = field(cls)
            assertEquals(Page.NUMBERS, f.startPage)
            assertTrue(f.zhuyinEnabled)
        }
    }

    @Test
    fun textPasswordOpensEnglishAndDisablesZhuyin() {
        for (v in listOf(
            EditorInfo.TYPE_TEXT_VARIATION_PASSWORD,
            EditorInfo.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            EditorInfo.TYPE_TEXT_VARIATION_WEB_PASSWORD,
        )) {
            val f = field(EditorInfo.TYPE_CLASS_TEXT, v)
            assertEquals(Page.ENGLISH, f.startPage)
            assertFalse(f.zhuyinEnabled)
            assertEquals(Lang.EN, f.startLang(Lang.ZH))
        }
    }

    @Test
    fun emailAndWebAddressFieldsOpenEnglishButKeepZhuyin() {
        assertEquals(EditorInfo.TYPE_TEXT_VARIATION_URI, 0x10)
        assertEquals(EditorInfo.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, 0x20)
        assertEquals(EditorInfo.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS, 0xd0)
        for (v in listOf(
            EditorInfo.TYPE_TEXT_VARIATION_URI,
            EditorInfo.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            EditorInfo.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
        )) {
            val f = field(EditorInfo.TYPE_CLASS_TEXT, v)
            assertEquals(Page.ENGLISH, f.startPage)
            assertTrue(f.zhuyinEnabled)
            assertEquals(Lang.EN, f.startLang(Lang.ZH))
        }
    }

    @Test
    fun textFieldStartsInTheLanguageChosenLast() {
        val f = field(EditorInfo.TYPE_CLASS_TEXT)
        assertEquals(Lang.ZH, f.startLang(Lang.ZH))
        assertEquals(Lang.EN, f.startLang(Lang.EN))
        // A number field keeps the chosen language too: its back key goes to that language.
        assertEquals(Lang.EN, field(EditorInfo.TYPE_CLASS_NUMBER).startLang(Lang.EN))
    }

    // ---- Chinese / English ----

    @Test
    fun noPageHasALangKeyOnTheKeyboardAnyMore() {
        // The 中/英 key moved to the left end of the candidate bar.
        val all = listOf(
            Layouts.dachen, Layouts.hsu, Layouts.hsuLetters, Layouts.english, Layouts.englishShift, Layouts.englishCaps,
            Layouts.symbols, Layouts.symbolsEnglish, Layouts.numbers, Layouts.numbersEnglish,
        )
        for (l in all) assertTrue(keys(l).none { it.name == "LANG" })
    }

    @Test
    fun spaceKeyTookTheWidthOfTheGlobeKey() {
        // Zhuyin pages: 符號 123 ， 空白 。 Enter. English page: the same with space. No globe key.
        for (l in listOf(Layouts.dachen, Layouts.hsu, Layouts.hsuLetters)) {
            val row = l.rows.last()
            assertEquals(listOf("SYMBOLS", "NUMBERS", "，", "SPACE", "。", "ENTER"), row.map { it.name })
            assertEquals(4.25f, row.single { it.kind == KeyKind.SPACE }.weight)
        }
        for (l in listOf(Layouts.english, Layouts.englishShift, Layouts.englishCaps)) {
            val row = l.rows.last()
            assertEquals(listOf("SYMBOLS", "NUMBERS", ",", "SPACE", ".", "ENTER"), row.map { it.name })
            assertEquals(4.25f, row.single { it.kind == KeyKind.SPACE }.weight)
        }
        // Symbol and number pages: the space key is wider by 1 too.
        assertEquals(3f, Layouts.symbols.rows.last().single { it.kind == KeyKind.SPACE }.weight)
        assertEquals(3f, Layouts.numbers.rows.last().single { it.kind == KeyKind.SPACE }.weight)
        for (l in Layouts.run { listOf(dachen, hsu, hsuLetters, english, englishShift, englishCaps, symbols, symbolsEnglish, numbers, numbersEnglish) }) {
            assertTrue(keys(l).none { it.name == "GLOBE" })
        }
        // The bottom row is as wide as before (the weights add up the same).
        assertEquals(10.5f, Layouts.dachen.rows.last().sumOf { it.weight.toDouble() }.toFloat(), 0.001f)
        assertEquals(10.5f, Layouts.english.rows.last().sumOf { it.weight.toDouble() }.toFloat(), 0.001f)
    }

    @Test
    fun symbolAndNumberPagesGoBackToTheLanguageUsedLast() {
        assertEquals("ㄅㄆ", keys(Layouts.symbols).single { it.kind == KeyKind.ZHUYIN_PAGE }.label)
        assertEquals("注音", keys(Layouts.numbers).single { it.kind == KeyKind.ZHUYIN_PAGE }.label)
        for (l in listOf(Layouts.symbolsEnglish, Layouts.numbersEnglish)) {
            assertTrue(keys(l).none { it.kind == KeyKind.ZHUYIN_PAGE })
            val k = keys(l).single { it.kind == KeyKind.ENGLISH_PAGE }
            assertEquals("ABC", k.label)
            assertEquals("ABC", k.name)
        }
        // Apart from the back key, the English variants are the same pages.
        for ((a, b) in listOf(Layouts.symbols to Layouts.symbolsEnglish, Layouts.numbers to Layouts.numbersEnglish)) {
            val na = keys(a).filter { it.kind != KeyKind.ZHUYIN_PAGE }.map { it.name }
            val nb = keys(b).filter { it.kind != KeyKind.ENGLISH_PAGE }.map { it.name }
            assertEquals(na, nb)
        }
    }

    @Test
    fun englishPageHasAllLettersInQwertyOrder() {
        val rows = Layouts.english.rows
        assertEquals(4, rows.size)
        assertEquals("qwertyuiop".map { "en-$it" }, rows[0].map { it.name })
        assertEquals("asdfghjkl".map { "en-$it" }, rows[1].map { it.name })
        assertEquals(listOf("SHIFT") + "zxcvbnm".map { "en-$it" } + "BACKSPACE", rows[2].map { it.name })
        assertEquals(
            listOf("SYMBOLS", "NUMBERS", ",", "SPACE", ".", "ENTER"),
            rows[3].map { it.name },
        )
    }

    @Test
    fun englishLettersAreTextKeysThatSendThemselves() {
        val letters = keys(Layouts.english).filter { it.name.startsWith("en-") }
        assertEquals(26, letters.size)
        for (k in letters) {
            assertEquals(KeyKind.TEXT, k.kind)
            assertEquals(k.name.removePrefix("en-"), k.text)
            assertEquals(k.text, k.label)
            assertNull(k.longText)
        }
    }

    @Test
    fun englishShiftMakesCapitals() {
        for (shift in listOf(Shift.ONCE, Shift.LOCK)) {
            val letters = keys(Layouts.english(shift)).filter { it.name.startsWith("en-") }
            for (k in letters) {
                assertEquals(k.name.removePrefix("en-").uppercase(), k.text)
                assertEquals(k.text, k.label)
            }
        }
        // The key names do not change with shift, so the test scripts find the same keys.
        assertEquals(keys(Layouts.english).map { it.name }, keys(Layouts.englishCaps).map { it.name })
    }

    @Test
    fun englishShiftKeyShowsItsState() {
        fun label(l: Layout) = keys(l).single { it.kind == KeyKind.SHIFT }.label
        assertEquals("⇧", label(Layouts.english(Shift.OFF)))
        assertEquals("⬆", label(Layouts.english(Shift.ONCE)))
        assertEquals("⇪", label(Layouts.english(Shift.LOCK)))
    }

    @Test
    fun englishPunctuationIsHalfWidth() {
        for (k in texts(Layouts.english).filter { !it.name.startsWith("en-") }) {
            for (o in listOfNotNull(k.text, k.longText)) assertTrue("'$o'", o.length == 1 && o[0].code in 0x21..0x7e)
        }
    }

    @Test
    fun shiftCycleAndOneLetter() {
        assertEquals(Shift.ONCE, Shift.OFF.next())
        assertEquals(Shift.LOCK, Shift.ONCE.next())
        assertEquals(Shift.OFF, Shift.LOCK.next())
        assertEquals(Shift.OFF, Shift.ONCE.afterLetter())
        assertEquals(Shift.LOCK, Shift.LOCK.afterLetter())
        assertEquals(Shift.OFF, Shift.OFF.afterLetter())
    }

    @Test
    fun numberPasswordOpensNumbersAndDisablesZhuyin() {
        val f = field(EditorInfo.TYPE_CLASS_NUMBER, EditorInfo.TYPE_NUMBER_VARIATION_PASSWORD)
        assertEquals(Page.NUMBERS, f.startPage)
        assertFalse(f.zhuyinEnabled)
    }
}
