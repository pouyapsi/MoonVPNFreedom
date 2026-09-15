package com.moonvpn.freedom.data.ssh

import com.moonvpn.freedom.data.server.ServerConnectionInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SshManagementPreparationTest {
    private val server = ServerConnectionInfo("192.0.2.1", username = "root", password = "secret")

    @Test fun onlySuccessfulWarmupMarksServerReady() = runBlocking {
        var succeeds = false
        val preparation = SshManagementPreparation { succeeds }

        assertFalse(preparation.prepare(server))
        assertFalse(preparation.isReady(server))
        succeeds = true
        assertTrue(preparation.prepare(server))
        assertTrue(preparation.isReady(server))
    }

    @Test(expected = CancellationException::class)
    fun cancellationIsNeverConvertedToAnSshFailure() {
        runBlocking {
            SshManagementPreparation { throw CancellationException("cancel") }.prepare(server)
        }
    }
}
