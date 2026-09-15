package com.moonvpn.freedom.feature.testing

import com.moonvpn.freedom.data.network.*
import org.junit.Assert.*
import org.junit.Test

class OptimizationReportFormatterTest {
    @Test fun reportShowsTransferAndDelayNotSyntheticScoreOrCandidateQueue() {
        val sample = BenchmarkSample(180.0, 10.0, 0.0, 20000.0, 5000.0)
        val benchmark = NetworkBenchmark().calculate(List(5) { sample })
        val report = OptimizationWorkflowResult(benchmark, null, benchmark, null,
            OptimizationDecision.KEEP, "No change. Final TCP: bbr | QDisc: fq_codel")
        val formatted = formatOptimizationReport("Main server", report)
        assertTrue(formatted.contains("20.00 Mbps"))
        assertTrue(formatted.contains("5.00 Mbps"))
        assertTrue(formatted.contains("180.00 ms"))
        assertTrue(formatted.contains("fq_codel"))
        assertFalse(formatted.contains("Before score"))
        assertFalse(formatted.contains("Tested TCP"))
    }
}
