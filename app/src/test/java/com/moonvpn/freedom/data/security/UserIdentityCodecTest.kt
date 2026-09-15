package com.moonvpn.freedom.data.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UserIdentityCodecTest {
    @Test
    fun roundTripPreservesIdentity() {
        val identity = SavedUserIdentity("owner@example.com", "123456789")

        assertEquals(identity, UserIdentityCodec.decode(UserIdentityCodec.encode(identity)))
    }

    @Test
    fun invalidPayloadIsRejected() {
        assertNull(UserIdentityCodec.decode("not-json"))
    }
}
