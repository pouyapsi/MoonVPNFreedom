package com.moonvpn.freedom.feature.vpn

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class XrayAutoLatencyTester(
    private val expectedExitIps: Set<String>,
    private val cacheDir: File,
    private val probeUrls: List<String> = DEFAULT_PROBE_URLS
) {
    fun test(candidates: List<XrayCandidate>, rounds: Int = 3): List<LatencyEvidence> {
        require(candidates.isNotEmpty()) { "No usable configurations were imported." }
        require(expectedExitIps.isNotEmpty()) { "The selected server has no verifiable IP address." }
        val delays = candidates.associate { it.id to mutableListOf<Double>() }
        repeat(rounds.coerceIn(2, 5)) { round ->
            candidates.chunked(5).forEach { batch ->
                val files = batch.map { candidate ->
                    File.createTempFile("moongate-xray-", ".json", cacheDir).apply {
                        writeText(XrayShareMetadata.runtimeJson(candidate), Charsets.UTF_8)
                    }
                }
                try {
                    val configs = JSONArray().apply {
                        batch.forEachIndexed { index, candidate ->
                            put(JSONObject()
                                .put(LibXrayContract.CONFIG_PATH_KEY, files[index].absolutePath)
                                .put("outboundTag", candidate.outboundTag))
                        }
                    }
                    val data = XrayNativeBridge.invoke("pingBatch", JSONObject()
                        .put("configs", configs)
                        .put("timeout", 8)
                        .put("url", probeUrls[round % probeUrls.size]))
                    val results = data.optJSONArray("results") ?: JSONArray()
                    batch.forEachIndexed { index, candidate ->
                        val item = results.optJSONObject(index) ?: return@forEachIndexed
                        val delay = item.optDouble("delay", 11_000.0)
                        if (item.optBoolean("success") && delay >= 0.0 && delay < 10_000.0) {
                            delays.getValue(candidate.id).add(delay)
                        }
                    }
                } finally {
                    files.forEach { it.delete() }
                }
            }
        }
        return candidates.map { candidate ->
            val values = delays.getValue(candidate.id)
            LatencyEvidence(candidate, values.size, LatencyStatistics.median(values),
                LatencyStatistics.robustJitter(values))
        }.sortedWith(compareByDescending<LatencyEvidence> { it.successfulRuns }
            .thenBy { it.medianDelayMs ?: Double.MAX_VALUE }
            .thenBy { it.jitterMs ?: Double.MAX_VALUE })
    }

    private companion object {
        val DEFAULT_PROBE_URLS = listOf(
            "https://cp.cloudflare.com/generate_204",
            "https://www.gstatic.com/generate_204",
            "https://connectivitycheck.gstatic.com/generate_204"
        )
    }

}
