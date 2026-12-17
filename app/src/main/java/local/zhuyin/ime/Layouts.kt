package local.zhuyin.ime

// Key tables for the Dachen keyboard, the Hsu keyboard and the symbol page.
// Pure Kotlin (no Android classes), so unit tests can check them.

enum class KeyKind { ZHUYIN, TEXT, BACKSPACE, SPACE, ENTER, SYMBOLS, ZHUYIN_PAGE, GLOBE, NONE }

/**
 * One key.
 * [label] is the main text. [sub] is a small text in the corner (the Hsu letter).
 * [code] is the engine key code for ZHUYIN keys. [text] is what a TEXT key sends.
 * [longText] is sent by a long press. [weight] is the relative width.
 * [name] is a plain name for tests and debug output.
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

    private fun functionRow(): List<Key> = listOf(
        Key(KeyKind.SYMBOLS, "符號", name = "SYMBOLS", weight = 1.5f),
        globe, comma, space(), period, enter(),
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

    val symbols = Layout(
        listOf(
            "1234567890".map { text(it.toString()) },
            listOf("，", "。", "、", "？", "！", "；", "：", "…", "——", "～").map { text(it) },
            listOf("「", "」", "『", "』", "（", "）", "《", "》", "〈", "〉").map { text(it) },
            listOf("@", "#", "$", "%", "&", "*", "+", "-", "=", "/").map { text(it) },
            listOf(
                Key(KeyKind.ZHUYIN_PAGE, "ㄅㄆ", name = "ZHUYIN", weight = 1.5f),
                globe,
                text("."), text(","),
                space(),
                Key(KeyKind.BACKSPACE, "⌫", name = "BACKSPACE", weight = 1.5f),
                enter(),
            ),
        )
    )

    fun forType(type: KeyboardType): Layout = if (type == KeyboardType.DACHEN) dachen else hsu
}
