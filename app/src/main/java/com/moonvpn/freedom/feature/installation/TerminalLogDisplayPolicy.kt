package com.moonvpn.freedom.feature.installation

/**
 * Keeps untrusted server output small and layout-safe before Compose hands it to
 * Android's bidirectional text engine. Installation logs can contain very long
 * ANSI-decorated lines, including directional control characters.
 */
internal object TerminalLogDisplayPolicy {
    private const val DEFAULT_MAX_CHARS = 12_000
    private const val DEFAULT_MAX_LINES = 120
    private const val MAX_LINE_CHARS = 2_048
    private const val TRUNCATION_NOTICE = "[Earlier terminal output hidden]\n"

    private val csiEscape = Regex("\u001B\\[[0-?]*[ -/]*[@-~]")
    private val oscEscape = Regex("\u001B\\][^\u0007]*(?:\u0007|\u001B\\\\)")
    private val assignedSecret = Regex(
        "(?im)\\b([A-Z0-9_]*(?:PASSWORD|PASSWD|TOKEN|SECRET|PRIVATE_KEY)[A-Z0-9_]*)" +
            "\\s*([=:])\\s*([^\\r\\n]+)"
    )
    private val bearerToken = Regex("(?i)(Authorization\\s*:\\s*Bearer)\\s+[^\\s]+")
    private val proxyUri = Regex("(?i)\\b(?:vless|vmess|trojan|ss)://[^\\s]+")
    private val urlUserInfo = Regex("(?i)(https?://[^\\s/:@]+:)[^\\s@]+@")

    fun prepare(
        lines: Iterable<String>,
        maxChars: Int = DEFAULT_MAX_CHARS,
        maxLines: Int = DEFAULT_MAX_LINES
    ): String = prepare(lines.joinToString("\n"), maxChars, maxLines)

    fun prepare(
        raw: String,
        maxChars: Int = DEFAULT_MAX_CHARS,
        maxLines: Int = DEFAULT_MAX_LINES
    ): String {
        require(maxChars > TRUNCATION_NOTICE.length)
        require(maxLines > 0)

        val assignmentsHidden = assignedSecret.replace(raw) {
            "${it.groupValues[1]}${it.groupValues[2]}[REDACTED]"
        }
        val bearerHidden = bearerToken.replace(assignmentsHidden) {
            "${it.groupValues[1]} [REDACTED]"
        }
        val proxyUrisHidden = proxyUri.replace(bearerHidden, "[REDACTED_PROXY_URI]")
        val redacted = urlUserInfo.replace(proxyUrisHidden) {
            "${it.groupValues[1]}[REDACTED]@"
        }
        val withoutEscapes = oscEscape.replace(csiEscape.replace(redacted, ""), "")
        val safe = buildString(withoutEscapes.length.coerceAtMost(maxChars)) {
            withoutEscapes.forEach { character ->
                when {
                    character == '\n' || character == '\t' -> append(character)
                    character == '\r' -> Unit
                    character.isBidiFormattingControl() -> Unit
                    Character.isISOControl(character) -> Unit
                    else -> append(character)
                }
            }
        }
        val boundedLines = safe.lineSequence()
            .map { line -> line.takeLast(MAX_LINE_CHARS) }
            .toList()
            .takeLast(maxLines)
        var output = boundedLines.joinToString("\n")
        if (output.length <= maxChars) return output

        var tail = output.takeLast(maxChars - TRUNCATION_NOTICE.length)
        if (tail.firstOrNull()?.isLowSurrogate() == true) tail = tail.drop(1)
        output = TRUNCATION_NOTICE + tail
        return output
    }

    private fun Char.isBidiFormattingControl(): Boolean =
        code == 0x061C ||
            code == 0x200E ||
            code == 0x200F ||
            code in 0x202A..0x202E ||
            code in 0x2066..0x2069
}
