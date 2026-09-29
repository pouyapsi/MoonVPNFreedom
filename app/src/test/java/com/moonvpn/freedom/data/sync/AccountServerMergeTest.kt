package com.moonvpn.freedom.data.sync

import com.moonvpn.freedom.data.model.ServerInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountServerMergeTest {
    @Test
    fun remoteCopyWinsAndNewLocalServerIsUploaded() {
        val local = listOf(
            ServerInfo(id = "one", name = "Old", ip = "192.0.2.1"),
            ServerInfo(id = "two", name = "Local", ip = "192.0.2.2")
        )
        val remote = listOf(ServerInfo(id = "one", name = "Cloud", ip = "192.0.2.1"))

        val result = mergeAccountServers(local, remote, emptySet())

        assertEquals("Cloud", result.servers.first { it.id == "one" }.name)
        assertEquals(listOf("two"), result.upload.map(ServerInfo::id))
    }

    @Test
    fun deletionTombstonePreventsStaleDeviceRestore() {
        val local = listOf(ServerInfo(id = "deleted", ip = "192.0.2.3"))

        val result = mergeAccountServers(local, emptyList(), setOf("deleted"))

        assertTrue(result.servers.isEmpty())
        assertTrue(result.upload.isEmpty())
    }

    @Test
    fun cloudServersRestoreIntoAnEmptyInstallation() {
        val remote = listOf(ServerInfo(id = "saved", name = "Restored", ip = "192.0.2.4"))

        val result = mergeAccountServers(emptyList(), remote, emptySet())

        assertEquals(remote, result.servers)
        assertTrue(result.upload.isEmpty())
    }
}
