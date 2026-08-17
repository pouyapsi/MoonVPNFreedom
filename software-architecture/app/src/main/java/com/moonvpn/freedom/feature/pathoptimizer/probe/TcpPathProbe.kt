package com.moonvpn.freedom.feature.pathoptimizer.probe

import android.util.Base64
import com.moonvpn.freedom.data.network.SshCommandExecutor
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.feature.pathoptimizer.model.ProbeStats
import com.moonvpn.freedom.feature.pathoptimizer.model.ProbeTarget
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class LocalTcpPathProbe(
    private val connectTimeoutMillis: Int = 2_500,
    private val attemptsPerTarget: Int = 4
) {
    suspend fun probe(targets: List<ProbeTarget>): ProbeStats = withContext(Dispatchers.IO) {
        val samples = mutableListOf<Long?>()
        targets.distinctBy { it.host to it.port }.take(MAX_TARGETS).forEach { target ->
            repeat(attemptsPerTarget) {
                samples += connectOnce(target)
                Thread.sleep(120)
            }
        }
        ProbeStats.fromSamples(samples)
    }

    private fun connectOnce(target: ProbeTarget): Long? {
        val started = System.nanoTime()
        return runCatching {
            Socket().use { socket ->
                socket.tcpNoDelay = true
                socket.connect(
                    InetSocketAddress(target.host, target.port),
                    connectTimeoutMillis
                )
            }
            (System.nanoTime() - started) / 1_000_000L
        }.getOrNull()
    }

    private companion object {
        const val MAX_TARGETS = 6
    }
}

class RemoteTcpPathProbe(
    private val executor: SshCommandExecutor = SshCommandExecutor(),
    private val attemptsPerTarget: Int = 4
) {
    suspend fun probe(
        source: ServerConnectionInfo,
        targets: List<ProbeTarget>
    ): ProbeStats {
        val encoded = encodeTargets(targets.distinctBy { it.host to it.port }.take(MAX_TARGETS))
        val result = executor.executeDetailed(
            server = source,
            command = """
                python3 - '$encoded' '$attemptsPerTarget' <<'PY_MOON_REMOTE_PROBE'
                import base64, json, socket, sys, time
                targets = json.loads(base64.b64decode(sys.argv[1]).decode())
                attempts = int(sys.argv[2])
                samples = []
                for target in targets:
                    for _ in range(attempts):
                        started = time.monotonic_ns()
                        try:
                            sock = socket.create_connection(
                                (target["host"], int(target["port"])),
                                timeout=2.5
                            )
                            sock.close()
                            samples.append((time.monotonic_ns() - started) // 1_000_000)
                        except Exception:
                            samples.append(None)
                        time.sleep(0.12)
                print("MOON_REMOTE_SAMPLES=" + json.dumps(samples, separators=(",", ":")))
                PY_MOON_REMOTE_PROBE
            """.trimIndent(),
            timeoutSeconds = 90
        )
        if (!result.success) {
            return ProbeStats.fromSamples(
                List(targets.size.coerceAtLeast(1) * attemptsPerTarget) { null }
            )
        }
        val raw = result.stdout.lineSequence()
            .lastOrNull { it.startsWith("MOON_REMOTE_SAMPLES=") }
            ?.substringAfter('=')
            ?: return ProbeStats.fromSamples(List(attemptsPerTarget) { null })
        val values = JSONArray(raw)
        val samples = buildList<Long?> {
            for (index in 0 until values.length()) {
                add(if (values.isNull(index)) null else values.optLong(index))
            }
        }
        return ProbeStats.fromSamples(samples)
    }

    private fun encodeTargets(targets: List<ProbeTarget>): String {
        val array = JSONArray().apply {
            targets.forEach { target ->
                put(
                    JSONObject()
                        .put("host", target.host)
                        .put("port", target.port)
                )
            }
        }
        return Base64.encodeToString(
            array.toString().toByteArray(StandardCharsets.UTF_8),
            Base64.NO_WRAP
        )
    }

    private companion object {
        const val MAX_TARGETS = 6
    }
}
