package com.moonvpn.freedom.data.network

import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.data.ssh.SshConnectionPurpose
import android.util.Base64
import org.json.JSONObject

/** Bounded server-side evidence, without passwords, user identities or subscription URLs. */
internal class OptimizationRunJournal(private val server: ServerConnectionInfo) {
    private val id = java.util.UUID.randomUUID().toString()
    suspend fun record(stage: String, benchmark: NetworkBenchmarkResult? = null): Boolean {
        val data = JSONObject().put("run", id).put("at", System.currentTimeMillis())
            .put("source", "vpn_https_cloudflare").put("stage", stage)
        benchmark?.let {
            data.put("samples", it.samples.size).put("download_kbps", it.averageDownloadKbps)
                .put("upload_kbps", it.averageUploadKbps).put("https_delay_ms", it.averageLatencyMs)
                .put("jitter_ms", it.averageJitterMs)
        }
        val encoded = Base64.encodeToString(data.toString().toByteArray(), Base64.NO_WRAP)
        val command = "python3 - '$encoded' <<'MOON_OPT_LOG'\n" + """
import base64,json,os,pathlib,sys
os.umask(0o077)
p=pathlib.Path('/var/lib/moonvpn/optimization-history.jsonl')
p.parent.mkdir(parents=True,exist_ok=True)
if p.is_symlink(): raise RuntimeError('Refusing symlink log')
lines=p.read_text().splitlines()[-199:] if p.exists() else []
value=json.loads(base64.b64decode(sys.argv[1]))
p.write_text('\n'.join(lines+[json.dumps(value)])+'\n')
p.chmod(0o600)
""".trimIndent() + "\nMOON_OPT_LOG\n"
        return SshCommandExecutor(SshConnectionPurpose.VPN_OPTIMIZATION)
            .executeDetailedAsRoot(server, command).success
    }
}
