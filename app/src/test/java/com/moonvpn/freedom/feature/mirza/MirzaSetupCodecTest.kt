package com.moonvpn.freedom.feature.mirza

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class MirzaSetupCodecTest {
    @Test fun encryptedPayloadCodecRoundTripsEveryFieldWithoutPublicToStringLeak() {
        val value = MirzaSetup("192.0.2.4", "2222", "ssh-secret", "bot.example.com",
            "123456789:" + "x".repeat(35), "1234567")
        val restored = MirzaSetupCodec.decode(MirzaSetupCodec.encode(value))!!
        assertEquals(value.host, restored.host)
        assertEquals(value.port, restored.port)
        assertEquals(value.password, restored.password)
        assertEquals(value.domain, restored.domain)
        assertEquals(value.token, restored.token)
        assertEquals(value.adminId, restored.adminId)
        assertFalse(value.toString().contains("ssh-secret"))
    }
}
