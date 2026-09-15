package com.moonvpn.freedom.feature.installation

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TerminalLogDisplayPolicyTest {
    @Test fun capsAnsiDecoratedMixedDirectionOutputBeforeAndroidLayout() {
        val raw = buildString {
            repeat(600) { index ->
                append("\u001B[0;31m[$index] خروجی Hiddify (value) [nested]\u001B[0m\n")
            }
            append("FINAL_MARKER")
        }

        val safe = TerminalLogDisplayPolicy.prepare(raw)

        assertTrue(safe.length <= 12_000)
        assertTrue(safe.lineSequence().count() <= 120)
        assertTrue(safe.endsWith("FINAL_MARKER"))
        assertFalse(safe.contains('\u001B'))
    }

    @Test fun removesDirectionalFormattingControlsAndLimitsSingleHugeLine() {
        val raw = "\u202E" + "[".repeat(40_960) + "TAIL\u2069"

        val safe = TerminalLogDisplayPolicy.prepare(raw)

        assertTrue(safe.length <= 12_000)
        assertTrue(safe.endsWith("TAIL"))
        assertFalse(safe.contains('\u202E'))
        assertFalse(safe.contains('\u2069'))
    }
}
