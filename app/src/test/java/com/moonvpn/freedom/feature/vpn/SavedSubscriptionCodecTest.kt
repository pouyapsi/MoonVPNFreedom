package com.moonvpn.freedom.feature.vpn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedSubscriptionCodecTest {
    @Test
    fun roundTripPreservesSavedSources() {
        val entries = listOf(
            SavedSubscription("one", "Primary", "https://one.example/sub"),
            SavedSubscription("two", "Backup", "vless://example")
        )

        val decoded = SavedSubscriptionCodec.decode(SavedSubscriptionCodec.encode(entries))
        assertEquals(entries.map { it.id }, decoded.map { it.id })
        assertEquals(entries.map { it.label }, decoded.map { it.label })
        assertEquals(entries.map { it.source }, decoded.map { it.source })
    }

    @Test
    fun invalidPayloadProducesEmptyList() {
        assertTrue(SavedSubscriptionCodec.decode("not-json").isEmpty())
    }

    @Test
    fun sourceIdIsStableWithoutContainingTheSource() {
        val source = "https://private.example/subscription-token"
        val id = SavedSubscriptionCodec.id(source)

        assertEquals(id, SavedSubscriptionCodec.id(source))
        assertTrue(source !in id)
    }
}
