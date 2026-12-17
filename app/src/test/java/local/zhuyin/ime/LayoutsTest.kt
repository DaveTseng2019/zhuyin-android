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
        assertEquals(listOf("ZHUYIN", "SYMBOLS", "GLOBE", "SPACE", "ENTER"), rows[4].map { it.name })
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
        for (l in listOf(Layouts.dachen, Layouts.hsu, Layouts.hsuLetters, Layouts.symbols)) {
            val k = keys(l).singleOrNull { it.kind == KeyKind.NUMBERS }
            assertNotNull(k)
            assertEquals("123", k!!.label)
        }
    }

    @Test
    fun numbersKeyIsRightOfSymbolsKey() {
        for (l in listOf(Layouts.dachen, Layouts.hsu, Layouts.hsuLetters)) {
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
    fun textPasswordOpensSymbolsAndDisablesZhuyin() {
        for (v in listOf(
            EditorInfo.TYPE_TEXT_VARIATION_PASSWORD,
            EditorInfo.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            EditorInfo.TYPE_TEXT_VARIATION_WEB_PASSWORD,
        )) {
            val f = field(EditorInfo.TYPE_CLASS_TEXT, v)
            assertEquals(Page.SYMBOLS, f.startPage)
            assertFalse(f.zhuyinEnabled)
        }
    }

    @Test
    fun numberPasswordOpensNumbersAndDisablesZhuyin() {
        val f = field(EditorInfo.TYPE_CLASS_NUMBER, EditorInfo.TYPE_NUMBER_VARIATION_PASSWORD)
        assertEquals(Page.NUMBERS, f.startPage)
        assertFalse(f.zhuyinEnabled)
    }
}
