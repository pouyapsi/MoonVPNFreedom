package com.moonvpn.freedom.feature.setup

/** Normalizes decimal digits from Persian, Arabic and Latin keyboards. */
internal object LocalizedPortInput {
    fun normalize(value: String, maxDigits: Int = 5): String = buildString {
        value.forEach { character ->
            val digit = Character.digit(character, 10)
            if (digit in 0..9 && length < maxDigits) append(digit)
        }
    }

    fun parse(value: String): Int? = normalize(value).takeIf(String::isNotBlank)?.toIntOrNull()
}
