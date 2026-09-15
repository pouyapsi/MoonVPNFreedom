package com.moonvpn.freedom.data.repository

import com.moonvpn.freedom.data.model.ServerInfo
import org.junit.Assert.assertEquals
import org.junit.Test

class SavedServerListTest {
    @Test
    fun `different server IPs remain independent`() {
        val first = upsertSavedServer(
            emptyList(), ServerInfo(ip = "192.0.2.10"), createId = { "first" }
        )
        val second = upsertSavedServer(
            first.servers, ServerInfo(ip = "192.0.2.20"), createId = { "second" }
        )

        assertEquals(listOf("first", "second"), second.servers.map { it.id })
        assertEquals(2, second.servers.size)
    }

    @Test
    fun `same server IP updates its existing entry`() {
        val existing = listOf(ServerInfo(id = "stable", ip = "192.0.2.10", name = "old"))

        val update = upsertSavedServer(
            existing, ServerInfo(ip = "192.0.2.10", name = "new"), createId = { "wrong" }
        )

        assertEquals(1, update.servers.size)
        assertEquals("stable", update.saved.id)
        assertEquals("new", update.saved.name)
    }
}
