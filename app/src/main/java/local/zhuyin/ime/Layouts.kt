package local.zhuyin.ime

// Key tables for the Dachen keyboard, the Hsu keyboard, the English keyboard, the symbol page and the numbers.
// Pure Kotlin (no Android classes), so unit tests can check them.

/**
 * Kinds of keys. [ZHUYIN_PAGE] goes back to the Zhuyin page, [ENGLISH_PAGE] back to the English page
 * (the symbol and number pages have one of the two, the language that was used last).
 * [LANG] switches between Chinese (Zhuyin) and English. [SHIFT] is the shift key of the English page.
 */
enum class KeyKind { ZHUYIN, TEXT, BACKSPACE, SPACE, ENTER, SYMBOLS, NUMBERS, ZHUYIN_PAGE, ENGLISH_PAGE, LANG, SHIFT, GLOBE, NONE }

/** The page the keyboard shows: Zhuyin keys (Dachen or Hsu), English letters, symbols, or numbers. */
enum class Page { ZHUYIN, ENGLISH, SYMBOLS, NUMBERS }

/** The input language: Chinese (Zhuyin) or English. Decides which page the symbol and number pages go back to. */
enum class Lang { ZH, EN }

/**
 * Shift of the English page. A tap goes OFF -> ONCE -> LOCK -> OFF.
 * ONCE: the next letter is a capital, then shift is off again. LOCK: capitals until shift is tapped again.
 */
enum class Shift {
    OFF, ONCE, LOCK;

    fun next(): Shift = when (this) {
        OFF -> ONCE
        ONCE -> LOCK
        LOCK -> OFF
    }

    /** The state after a letter was typed. */
    fun afterLetter(): Shift = if (this == ONCE) OFF else this
}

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

    /**
     * The Chinese/English key. Its label is the language of the page it is on ("中" or "英"):
     * the keyboard draws both characters and shows that one in the accent color.
     */
    private fun langKey(lang: Lang) =
        Key(KeyKind.LANG, if (lang == Lang.ZH) LANG_ZH else LANG_EN, name = "LANG", weight = 1.25f)

    private fun functionRow(): List<Key> = listOf(
        Key(KeyKind.SYMBOLS, "符號", name = "SYMBOLS", weight = 1.5f),
        numbersKey(), globe, langKey(Lang.ZH), comma, space(2f), period, enter(),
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

    // English: QWERTY letters, sent as they are (no composition). Key names are "en-a" ... "en-z",
    // so they differ from the Hsu keys "a" ... "z" in the key log of the debug build.
    private fun englishKey(letter: Char, upper: Boolean): Key {
        val c = if (upper) letter.uppercaseChar().toString() else letter.toString()
        return Key(KeyKind.TEXT, c, name = "en-$letter", text = c, size = LETTER_SIZE)
    }

    private fun shiftKey(shift: Shift) = Key(
        KeyKind.SHIFT,
        when (shift) {
            Shift.OFF -> "⇧"
            Shift.ONCE -> "⬆"
            Shift.LOCK -> "⇪"
        },
        // The arrows are thin glyphs: at 20 sp the caps-lock arrow was hard to see on the device.
        name = "SHIFT", weight = 1.5f, size = 30f,
    )

    private fun englishLayout(shift: Shift): Layout {
        val upper = shift != Shift.OFF
        return Layout(
            listOf(
                "qwertyuiop".map { englishKey(it, upper) },
                "asdfghjkl".map { englishKey(it, upper) },
                listOf(shiftKey(shift)) + "zxcvbnm".map { englishKey(it, upper) } +
                    Key(KeyKind.BACKSPACE, "⌫", name = "BACKSPACE", weight = 1.5f),
                listOf(
                    Key(KeyKind.SYMBOLS, "符號", name = "SYMBOLS", weight = 1.5f),
                    numbersKey(), globe, langKey(Lang.EN),
                    text(",", ",", longText = "?"),
                    Key(KeyKind.SPACE, "space", name = "SPACE", weight = 2f),
                    text(".", ".", longText = "!"),
                    enter(),
                ),
            )
        )
    }

    val english = englishLayout(Shift.OFF)
    val englishShift = englishLayout(Shift.ONCE)
    val englishCaps = englishLayout(Shift.LOCK)

    fun english(shift: Shift): Layout = when (shift) {
        Shift.OFF -> english
        Shift.ONCE -> englishShift
        Shift.LOCK -> englishCaps
    }

    /** The key that goes back to the letters: "ㄅㄆ" (or "注音") to Zhuyin, "ABC" to English. */
    private fun backKey(lang: Lang, zhLabel: String) =
        if (lang == Lang.ZH) Key(KeyKind.ZHUYIN_PAGE, zhLabel, name = "ZHUYIN", weight = 1.5f)
        else Key(KeyKind.ENGLISH_PAGE, "ABC", name = "ABC", weight = 1.5f)

    private fun symbolsLayout(lang: Lang) = Layout(
        listOf(
            "1234567890".map { text(it.toString()) },
            listOf("，", "。", "、", "？", "！", "；", "：", "…", "——", "～").map { text(it) },
            listOf("「", "」", "『", "』", "（", "）", "《", "》", "〈", "〉").map { text(it) },
            listOf("@", "#", "$", "%", "&", "*", "+", "-", "=", "/").map { text(it) },
            listOf(
                backKey(lang, "ㄅㄆ"),
                numbersKey(),
                globe,
                text("."), text(","),
                space(2f),
                Key(KeyKind.BACKSPACE, "⌫", name = "BACKSPACE", weight = 1.25f),
                enter(),
            ),
        )
    )

    val symbols = symbolsLayout(Lang.ZH)
    val symbolsEnglish = symbolsLayout(Lang.EN)

    // Big keys for numbers. Everything is half-width. Same height as the Dachen page (5 rows).
    private fun num(c: String, longText: String? = null) =
        Key(KeyKind.TEXT, c, name = c, text = c, longText = longText, size = NUMBER_SIZE)

    private fun numbersLayout(lang: Lang) = Layout(
        listOf(
            listOf(num("1"), num("2"), num("3"), Key(KeyKind.BACKSPACE, "⌫", name = "BACKSPACE")),
            listOf(num("4"), num("5"), num("6"), num("-", "+")),
            listOf(num("7"), num("8"), num("9"), num("/", "*")),
            listOf(num(".", "%"), num("0"), num(",", "#"), num(":", "=")),
            listOf(
                backKey(lang, "注音"),
                Key(KeyKind.SYMBOLS, "符號", name = "SYMBOLS", weight = 1.5f),
                globe,
                space(2f),
                enter(),
            ),
        )
    )

    val numbers = numbersLayout(Lang.ZH)
    val numbersEnglish = numbersLayout(Lang.EN)

    fun forType(type: KeyboardType): Layout = if (type == KeyboardType.DACHEN) dachen else hsu

    /**
     * The layout of a page. [hsuLettersOnly] only matters for the Hsu keyboard, [shift] only for the
     * English page. [lang] decides where the symbol and number pages go back to.
     */
    fun forPage(
        page: Page,
        type: KeyboardType,
        hsuLettersOnly: Boolean = false,
        lang: Lang = Lang.ZH,
        shift: Shift = Shift.OFF,
    ): Layout = when (page) {
        Page.SYMBOLS -> if (lang == Lang.EN) symbolsEnglish else symbols
        Page.NUMBERS -> if (lang == Lang.EN) numbersEnglish else numbers
        Page.ENGLISH -> english(shift)
        Page.ZHUYIN -> when {
            type == KeyboardType.DACHEN -> dachen
            hsuLettersOnly -> hsuLetters
            else -> hsu
        }
    }

    const val NUMBER_SIZE = 28f
    const val LETTER_SIZE = 24f
    const val LANG_ZH = "中"
    const val LANG_EN = "英"
}

/**
 * What the keyboard does for the kind of input field. Pure, so it can be tested.
 * [latin]: an e-mail address or web address field, where English is wanted first.
 */
class FieldKind(val password: Boolean, val numeric: Boolean, val latin: Boolean = false) {
    /**
     * The page to open for a new field. [Page.ZHUYIN] means "the language the user chose last"
     * (the service turns it into the English page when English was chosen).
     */
    val startPage: Page get() = when {
        numeric -> Page.NUMBERS
        password || latin -> Page.ENGLISH
        else -> Page.ZHUYIN
    }

    /** False in password fields: Zhuyin keys and the way back to Zhuyin do nothing. */
    val zhuyinEnabled: Boolean get() = !password

    /** The language of a new field, given the one the user chose last. */
    fun startLang(chosen: Lang): Lang = if (password || latin) Lang.EN else chosen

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
        private const val TEXT_URI = 0x10
        private const val TEXT_EMAIL_ADDRESS = 0x20
        private const val TEXT_WEB_EMAIL_ADDRESS = 0xd0

        fun of(inputType: Int): FieldKind {
            val cls = inputType and CLASS_MASK
            val variation = inputType and VARIATION_MASK
            val password = (cls == CLASS_TEXT &&
                (variation == TEXT_PASSWORD || variation == TEXT_VISIBLE_PASSWORD || variation == TEXT_WEB_PASSWORD)) ||
                (cls == CLASS_NUMBER && variation == NUMBER_PASSWORD)
            val numeric = cls == CLASS_NUMBER || cls == CLASS_PHONE || cls == CLASS_DATETIME
            val latin = cls == CLASS_TEXT &&
                (variation == TEXT_URI || variation == TEXT_EMAIL_ADDRESS || variation == TEXT_WEB_EMAIL_ADDRESS)
            return FieldKind(password, numeric, latin)
        }
    }
}
