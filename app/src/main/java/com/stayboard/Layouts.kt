package com.stayboard

enum class KeyType { CHAR, SHIFT, DELETE, SPACE, ENTER, SYMBOLS, SYMBOLS2, ALPHA, EMOJI }

enum class LayoutId { ALPHA, SYMBOLS, SYMBOLS2, NUMPAD }

class KeyDef(
    val label: String,
    val type: KeyType = KeyType.CHAR,
    val width: Float = 1f,
    val hint: String? = null,
    val alts: List<String> = emptyList(),
)

object Layouts {
    private val accents = mapOf(
        "a" to listOf("à", "á", "â", "ä", "æ", "ã", "å", "ā"),
        "e" to listOf("è", "é", "ê", "ë", "ē"),
        "i" to listOf("ì", "í", "î", "ï", "ī"),
        "o" to listOf("ò", "ó", "ô", "ö", "õ", "ø", "œ"),
        "u" to listOf("ù", "ú", "û", "ü", "ū"),
        "c" to listOf("ç"),
        "n" to listOf("ñ"),
        "s" to listOf("ß"),
        "y" to listOf("ÿ"),
    )

    private val symbolAlts = mapOf(
        "$" to listOf("€", "£", "¥", "¢", "₩", "₹"),
        "-" to listOf("_", "–", "—", "·"),
        "+" to listOf("±"),
        "(" to listOf("<", "{", "["),
        ")" to listOf(">", "}", "]"),
        "!" to listOf("¡"),
        "?" to listOf("¿"),
        "\"" to listOf("“", "”", "«", "»"),
        "'" to listOf("‘", "’", "‚"),
        "*" to listOf("†", "‡", "★"),
        "1" to listOf("¹", "½", "⅓", "¼"),
        "2" to listOf("²", "⅔"),
        "3" to listOf("³", "¾"),
        "0" to listOf("ⁿ", "∅"),
    )

    private fun letter(c: String, hint: String?): KeyDef {
        val alts = ArrayList<String>()
        if (hint != null) alts.add(hint)
        accents[c]?.let { alts.addAll(it) }
        return KeyDef(c, hint = hint, alts = alts)
    }

    private fun chars(s: String) = s.split(" ").map { KeyDef(it, alts = symbolAlts[it] ?: emptyList()) }

    private fun shift() = KeyDef("shift", KeyType.SHIFT, 1.5f)
    private fun delete() = KeyDef("del", KeyType.DELETE, 1.5f)

    private fun bottomRow(modeKey: KeyDef) = listOf(
        modeKey,
        KeyDef(","),
        KeyDef("emoji", KeyType.EMOJI),
        KeyDef(" ", KeyType.SPACE, 4f),
        KeyDef(".", alts = listOf("?", "!", ",", "'", "\"", ":", ";", "-")),
        KeyDef("enter", KeyType.ENTER, 1.5f),
    )

    fun get(id: LayoutId, numberRow: Boolean): List<List<KeyDef>> = when (id) {
        LayoutId.ALPHA -> alpha(numberRow)
        LayoutId.SYMBOLS -> listOf(
            chars("1 2 3 4 5 6 7 8 9 0"),
            chars("@ # $ _ & - + ( ) /"),
            listOf(KeyDef("=\\<", KeyType.SYMBOLS2, 1.5f)) + chars("* \" ' : ; ! ?") + delete(),
            bottomRow(KeyDef("ABC", KeyType.ALPHA, 1.5f)),
        )
        LayoutId.SYMBOLS2 -> listOf(
            chars("~ ` | • √ π ÷ × ¶ ∆"),
            chars("£ ¢ € ¥ ^ ° = { } \\"),
            listOf(KeyDef("?123", KeyType.SYMBOLS, 1.5f)) + chars("% © ® ™ ✓ [ ]") + delete(),
            bottomRow(KeyDef("ABC", KeyType.ALPHA, 1.5f)),
        )
        LayoutId.NUMPAD -> listOf(
            listOf(n("1"), n("2"), n("3"), n("-")),
            listOf(n("4"), n("5"), n("6"), KeyDef(" ", KeyType.SPACE, 2.5f)),
            listOf(n("7"), n("8"), n("9"), KeyDef("del", KeyType.DELETE, 2.5f)),
            listOf(n(","), n("0"), n("."), KeyDef("enter", KeyType.ENTER, 2.5f)),
        )
    }

    private fun n(s: String) = KeyDef(s, width = 2.5f)

    private fun alpha(numberRow: Boolean): List<List<KeyDef>> {
        val nums = "1 2 3 4 5 6 7 8 9 0".split(" ")
        val rows = ArrayList<List<KeyDef>>()
        if (numberRow) rows.add(chars("1 2 3 4 5 6 7 8 9 0"))
        rows.add("q w e r t y u i o p".split(" ").mapIndexed { i, c -> letter(c, if (numberRow) null else nums[i]) })
        rows.add("a s d f g h j k l".split(" ").map { letter(it, null) })
        rows.add(listOf(shift()) + "z x c v b n m".split(" ").map { letter(it, null) } + delete())
        rows.add(bottomRow(KeyDef("?123", KeyType.SYMBOLS, 1.5f)))
        return rows
    }
}
