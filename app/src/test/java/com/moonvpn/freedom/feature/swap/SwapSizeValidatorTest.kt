package com.moonvpn.freedom.feature.swap

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SwapSizeValidatorTest {
    @Test fun acceptsSafeRange() {
        assertNull(SwapSizeValidator.error("1")); assertNull(SwapSizeValidator.error("16"))
    }
    @Test fun rejectsUnsafeSizes() {
        listOf("", "0", "17", "-1", "two").forEach { assertNotNull(SwapSizeValidator.error(it)) }
    }
}
