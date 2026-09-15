package com.moonvpn.freedom.data.network

import com.moonvpn.freedom.data.optimization.OptimizationAction
import com.moonvpn.freedom.data.optimization.OptimizationActionType
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import java.net.SocketTimeoutException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OptimizationBaselineTimeoutTest {
    @Test
    fun transientBaselineTimeoutDoesNotApplyServerTuning() = runBlocking {
        val runner = BenchmarkRunner(measurement = { _, _ ->
            throw SocketTimeoutException("read timed out")
        })
        val workflow = OptimizationWorkflow(benchmarkRunner = runner)
        val result = workflow.execute(
            ServerConnectionInfo("192.0.2.1", username = "root", password = "unused"),
            OptimizationAction(OptimizationActionType.ENABLE_BBR_AND_FQ, "test")
        )

        assertEquals(OptimizationDecision.INCONCLUSIVE, result.decision)
        assertNull(result.tuning)
        assertTrue(result.beforeBenchmark.samples.isEmpty())
        assertTrue(result.message.contains("not changed"))
    }
}
