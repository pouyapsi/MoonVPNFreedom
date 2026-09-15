package com.moonvpn.freedom.feature.setup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocalizedPortInputTest {
    @Test fun parsesLatinPersianAndArabicIndicDigits() {
        assertEquals(44_333, LocalizedPortInput.parse("44333"))
        assertEquals(44_333, LocalizedPortInput.parse("۴۴۳۳۳"))
        assertEquals(44_333, LocalizedPortInput.parse("٤٤٣٣٣"))
    }

    @Test fun keepsOnlyFiveDecimalDigits() {
        assertEquals("12345", LocalizedPortInput.normalize("a۱2-٣456"))
        assertNull(LocalizedPortInput.parse("not a port"))
    }
}
