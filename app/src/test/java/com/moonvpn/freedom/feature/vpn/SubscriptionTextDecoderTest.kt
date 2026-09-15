package com.moonvpn.freedom.feature.vpn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SubscriptionTextDecoderTest {
    @Test fun hysteriaLinksRemainIndividualCandidates() {
        val documents = SubscriptionTextDecoder.candidateDocuments(
            "vless://id@example.com:443\nhysteria2://secret@example.com:8443\nhy2://other@example.com:9443"
        )

        assertEquals(3, documents.size)
        assertTrue(documents[1].startsWith("hysteria2://"))
        assertTrue(documents[2].startsWith("hy2://"))
    }
}
