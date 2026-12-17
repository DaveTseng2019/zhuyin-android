package local.zhuyin.ime

// Key tables for the Dachen keyboard, the Hsu keyboard and the symbol page.
// Pure Kotlin (no Android classes), so unit tests can check them.

enum class KeyKind { ZHUYIN, TEXT, BACKSPACE, SPACE, ENTER, SYMBOLS, NUMBERS, ZHUYIN_PAGE, GLOBE, NONE }

/** The page the keyboard shows: Zhuyin keys (Dachen or Hsu), symbols, or numbers. */
enum class Page { ZHUYIN, SYMBOLS, NUMBERS }

/**
 * One key.
 * [label] is the main text. [sub] is a small text in the corner (the Hsu letter).
 * [code] is the engine key code for ZHUYIN keys. [text] is what a TEXT key sends.
 * [longText] is sent by a long press. [weight] is the relative width.
 * [name] is a plain name for tests and debug output.
 * [size] is the text size in dp for the label (0 = the default of the key kind).
 */
class Key(
    val kind: KeyKind,
    val label: String,
    val name: String = label,
    val sub: String? = null,
    val code: String = "",
    val text: String = "",
    val longText: String? = null,
    val weight: Float = 1f,
    val size: Float = 0f,
)

class Layout(val rows: List<List<Key>>)

object Layouts {
    private fun zy(symbol: String, code: String) = Key(KeyKind.ZHUYIN, symbol, name = symbol, code = code)

    private fun text(label: String, text: String = label, longText: String? = null, weight: Float = 1f) =
        Key(KeyKind.TEXT, label, name = text, text = text, longText = longText, weight = weight)

    private val backspace = Key(KeyKind.BACKSPACE, "⌫", name = "BACKSPACE", weight = 1.5f)

    // Enter label is set at run time (search, send, ...). The label here is the default.
    private fun enter(weight: Float = 1.5f) = Key(KeyKind.ENTER, "換行", name = "ENTER", weight = weight)

    private val globe = Key(KeyKind.GLOBE, "🌐", name = "GLOBE")
    private fun space(weight: Float = 3f) = Key(KeyKind.SPACE, "空白", name = "SPACE", weight = weight)
    private val comma = text("，", "，", longText = "；")
    private val period = text("。", "。", longText = "：")

    private fun numbersKey() = Key(KeyKind.NUMBERS, "123", name = "NUMBERS", weight = 1.25f)

    private fun functionRow(): List<Key> = listOf(
        Key(KeyKind.SYMBOLS, "符號", name = "SYMBOLS", weight = 1.5f),
        numbersKey(), globe, comma, space(2f), period, enter(),
    )

    val dachen = Layout(
        listOf(
            listOf(
                zy("ㄅ", "1"), zy("ㄉ", "2"), zy("ˇ", "3"), zy("ˋ", "4"), zy("ㄓ", "5"), zy("ˊ", "6"),
                zy("˙", "7"), zy("ㄚ", "8"), zy("ㄞ", "9"), zy("ㄢ", "0"), zy("ㄦ", "-"),
            ),
            listOf(
                zy("ㄆ", "q"), zy("ㄊ", "w"), zy("ㄍ", "e"), zy("ㄐ", "r"), zy("ㄔ", "t"),
                zy("ㄗ", "y"), zy("ㄧ", "u"), zy("ㄛ", "i"), zy("ㄟ", "o"), zy("ㄣ", "p"),
            ),
            listOf(
                zy("ㄇ", "a"), zy("ㄋ", "s"), zy("ㄎ", "d"), zy("ㄑ", "f"), zy("ㄕ", "g"),
                zy("ㄘ", "h"), zy("ㄨ", "j"), zy("ㄜ", "k"), zy("ㄠ", "l"), zy("ㄤ", ";"),
            ),
            listOf(
                zy("ㄈ", "z"), zy("ㄌ", "x"), zy("ㄏ", "c"), zy("ㄒ", "v"), zy("ㄖ", "b"),
                zy("ㄙ", "n"), zy("ㄩ", "m"), zy("ㄝ", ","), zy("ㄡ", "."), zy("ㄥ", "/"),
                backspace,
            ),
            functionRow(),
        )
    )

    // Hsu hints: the Zhuyin that each letter can mean (same table as the Kindle version).
    val hsuHints: Map<String, String> = mapOf(
        "a" to "ㄘㄟ", "b" to "ㄅ", "c" to "ㄒㄕ", "d" to "ㄉˊ", "e" to "ㄧㄝ", "f" to "ㄈˇ",
        "g" to "ㄍㄜ", "h" to "ㄏㄛ", "i" to "ㄞ", "j" to "ㄐㄓˋ", "k" to "ㄎㄤ", "l" to "ㄌㄥㄦ",
        "m" to "ㄇㄢ", "n" to "ㄋㄣ", "o" to "ㄡ", "p" to "ㄆ", "r" to "ㄖ", "s" to "ㄙ˙",
        "t" to "ㄊ", "u" to "ㄩ", "v" to "ㄑㄔ", "w" to "ㄠ", "x" to "ㄨ", "y" to "ㄚ", "z" to "ㄗ",
    )

    private fun hsuKey(letter: String): Key {
        val hint = hsuHints[letter]
        // Hsu does not use q. The key stays so the rows keep the QWERTY shape.
        return if (hint == null) Key(KeyKind.NONE, "", name = letter, sub = letter)
        else Key(KeyKind.ZHUYIN, hint, name = letter, sub = letter, code = letter)
    }

    val hsu = Layout(
        listOf(
            "qwertyuiop".map { hsuKey(it.toString()) },
            "asdfghjkl".map { hsuKey(it.toString()) },
            "zxcvbnm".map { hsuKey(it.toString()) } + Key(KeyKind.BACKSPACE, "⌫", name = "BACKSPACE", weight = 1.5f),
            functionRow(),
        )
    )

    // Hsu with letters only: no Zhuyin on the keys (not even the tone marks). Same keys, same places.
    private fun hsuLetterKey(letter: String): Key {
        return if (hsuHints[letter] == null) Key(KeyKind.NONE, letter, name = letter, size = LETTER_SIZE)
        else Key(KeyKind.ZHUYIN, letter, name = letter, code = letter, size = LETTER_SIZE)
    }

    val hsuLetters = Layout(
        listOf(
            "qwertyuiop".map { hsuLetterKey(it.toString()) },
            "asdfghjkl".map { hsuLetterKey(it.toString()) },
            "zxcvbnm".map { hsuLetterKey(it.toString()) } + Key(KeyKind.BACKSPACE, "⌫", name = "BACKSPACE", weight = 1.5f),
            functionRow(),
        )
    )

    val symbols = Layout(
        listOf(
            "1234567890".map { text(it.toString()) },
            listOf("，", "。", "、", "？", "！", "；", "：", "…", "——", "～").map { text(it) },
            listOf("「", "」", "『", "』", "（", "）", "《", "》", "〈", "〉").map { text(it) },
            listOf("@", "#", "$", "%", "&", "*", "+", "-", "=", "/").map { text(it) },
            listOf(
                Key(KeyKind.ZHUYIN_PAGE, "ㄅㄆ", name = "ZHUYIN", weight = 1.5f),
                numbersKey(),
                globe,
                text("."), text(","),
                space(2f),
                Key(KeyKind.BACKSPACE, "⌫", name = "BACKSPACE", weight = 1.25f),
                enter(),
            ),
        )
    )

    // Big keys for numbers. Everything is half-width. Same height as the Dachen page (5 rows).
    private fun num(c: String, longText: String? = null) =
        Key(KeyKind.TEXT, c, name = c, text = c, longText = longText, size = NUMBER_SIZE)

    val numbers = Layout(
        listOf(
            listOf(num("1"), num("2"), num("3"), Key(KeyKind.BACKSPACE, "⌫", name = "BACKSPACE")),
            listOf(num("4"), num("5"), num("6"), num("-", "+")),
            listOf(num("7"), num("8"), num("9"), num("/", "*")),
            listOf(num(".", "%"), num("0"), num(",", "#"), num(":", "=")),
            listOf(
                Key(KeyKind.ZHUYIN_PAGE, "注音", name = "ZHUYIN", weight = 1.5f),
                Key(KeyKind.SYMBOLS, "符號", name = "SYMBOLS", weight = 1.5f),
                globe,
                space(2f),
                enter(),
            ),
        )
    )

    fun forType(type: KeyboardType): Layout = if (type == KeyboardType.DACHEN) dachen else hsu

    /** The layout of a page. [hsuLettersOnly] only matters for the Hsu keyboard. */
    fun forPage(page: Page, type: KeyboardType, hsuLettersOnly: Boolean = false): Layout = when (page) {
        Page.SYMBOLS -> symbols
        Page.NUMBERS -> numbers
        Page.ZHUYIN -> when {
            type == KeyboardType.DACHEN -> dachen
            hsuLettersOnly -> hsuLetters
            else -> hsu
        }
    }

    const val NUMBER_SIZE = 28f
    const val LETTER_SIZE = 24f
}

/** What the keyboard does for the kind of input field. Pure, so it can be tested. */
class FieldKind(val password: Boolean, val numeric: Boolean) {
    /** The page to open for a new field. */
    val startPage: Page get() = if (numeric) Page.NUMBERS else if (password) Page.SYMBOLS else Page.ZHUYIN

    /** False in password fields: the key back to Zhuyin does nothing. */
    val zhuyinEnabled: Boolean get() = !password

    companion object {
        // Values of android.view.inputmethod.EditorInfo (compile-time constants, copied here to stay free of Android).
        private const val CLASS_MASK = 0x0000000f
        private const val VARIATION_MASK = 0x00000ff0
        private const val CLASS_TEXT = 0x1
        private const val CLASS_NUMBER = 0x2
        private const val CLASS_PHONE = 0x3
        private const val CLASS_DATETIME = 0x4
        private const val TEXT_PASSWORD = 0x80
        private const val TEXT_VISIBLE_PASSWORD = 0x90
        private const val TEXT_WEB_PASSWORD = 0xe0
        private const val NUMBER_PASSWORD = 0x10

        fun of(inputType: Int): FieldKind {
            val cls = inputType and CLASS_MASK
            val variation = inputType and VARIATION_MASK
            val password = (cls == CLASS_TEXT &&
                (variation == TEXT_PASSWORD || variation == TEXT_VISIBLE_PASSWORD || variation == TEXT_WEB_PASSWORD)) ||
                (cls == CLASS_NUMBER && variation == NUMBER_PASSWORD)
            val numeric = cls == CLASS_NUMBER || cls == CLASS_PHONE || cls == CLASS_DATETIME
            return FieldKind(password, numeric)
        }
    }
}
