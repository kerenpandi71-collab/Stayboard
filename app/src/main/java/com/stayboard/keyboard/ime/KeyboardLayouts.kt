package com.stayboard.keyboard.ime

object Codes {
    const val SHIFT = -1
    const val BACKSPACE = -2
    const val MODE_CHANGE = -3
    const val ENTER = -4
    const val SPACE = ' '.code
    const val SPACER = -100
}

object KeyboardLayouts {

    fun digitRow(): List<Key> = row("1234567890")

    fun letters(): List<List<Key>> = listOf(
        row("qwertyuiop", "1234567890"),
        paddedRow("asdfghjkl"),
        listOf(
            special(Codes.SHIFT, "⇧", weight = 1.5f)
        ) + row("zxcvbnm") + listOf(
            special(Codes.BACKSPACE, "⌫", weight = 1.5f)
        ),
        listOf(
            special(Codes.MODE_CHANGE, "?123", weight = 1.5f),
            key(','),
            Key(Codes.SPACE, "", output = " ", weight = 4f),
            key('.'),
            special(Codes.ENTER, "⏎", weight = 1.5f)
        )
    )

    fun symbols(): List<List<Key>> = listOf(
        row("1234567890"),
        paddedRow("@#\$%&-+()"),
        listOf(spacer(0.5f)) + row("*\"':;!?") + listOf(
            spacer(0.5f),
            special(Codes.BACKSPACE, "⌫", weight = 1.5f)
        ),
        listOf(
            special(Codes.MODE_CHANGE, "ABC", weight = 1.5f),
            key(','),
            Key(Codes.SPACE, "", output = " ", weight = 4f),
            key('.'),
            special(Codes.ENTER, "⏎", weight = 1.5f)
        )
    )

    private fun row(chars: String, alts: String? = null): List<Key> = chars.mapIndexed { index, ch ->
        val upper = ch.uppercaseChar().toString()
        val alt = alts?.getOrNull(index)?.toString()
        Key(ch.code, ch.toString(), ch.toString(), upper, upper, alt = alt)
    }

    private fun paddedRow(chars: String): List<Key> =
        listOf(spacer(0.5f)) + row(chars) + listOf(spacer(0.5f))

    private fun key(ch: Char): Key = Key(ch.code, ch.toString(), ch.toString())

    private fun special(code: Int, label: String, weight: Float = 1f): Key =
        Key(code, label, label, label, label, weight)

    private fun spacer(weight: Float): Key = Key(Codes.SPACER, "", weight = weight)
}
