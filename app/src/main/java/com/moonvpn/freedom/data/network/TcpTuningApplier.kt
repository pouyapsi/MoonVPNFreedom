package com.moonvpn.freedom.data.network

import com.moonvpn.freedom.data.optimization.OptimizationAction
import com.moonvpn.freedom.data.optimization.OptimizationActionType
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.data.ssh.SshConnectionPurpose

class TcpTuningApplier(
    private val executor: SshCommandExecutor =
        SshCommandExecutor(SshConnectionPurpose.VPN_OPTIMIZATION),
    private val inspector: TcpOptimizationInspector =
        TcpOptimizationInspector()
) {

    suspend fun apply(
        server: ServerConnectionInfo,
        action: OptimizationAction
    ): TcpTuningApplyResult {

        val current =
            inspector.inspect(server)

        val command =
            when (action.type) {

                OptimizationActionType.ENABLE_BBR ->
                    tuningCommand(enableBbr = true, enableFq = false)

                OptimizationActionType.SET_FQ_QDISC ->
                    tuningCommand(enableBbr = false, enableFq = true)

                OptimizationActionType.ENABLE_BBR_AND_FQ ->
                    tuningCommand(enableBbr = true, enableFq = true)

                OptimizationActionType.NO_CHANGE ->
                    "true"
            }

        val result =
            executor.executeDetailedAsRoot(
                server = server,
                command = command
            )

        return TcpTuningApplyResult(
            success = result.success,
            message =
                if (result.success) {
                    "TCP tuning applied."
                } else {
                    result.error
                        ?: result.stderr
                        .ifBlank { "TCP tuning failed." }
                },
            previousCongestionControl =
                current.currentCongestionControl,
            previousQdisc =
                current.currentQdisc
        )
    }

    private fun tuningCommand(
        enableBbr: Boolean,
        enableFq: Boolean
    ): String {
        val bbrValue = if (enableBbr) "1" else "0"
        val fqValue = if (enableFq) "1" else "0"
        return """
            set -e
            [ "$bbrValue" = 0 ] || modprobe tcp_bbr
            [ "$fqValue" = 0 ] || modprobe sch_fq
            install -d -m 0755 /etc/sysctl.d
            conf=/etc/sysctl.d/99-moonvpn-optimization.conf
            tmp="${'$'}conf.tmp"
            [ -f "${'$'}conf" ] || : > "${'$'}conf"
            cp "${'$'}conf" "${'$'}tmp"
            python3 - "${'$'}tmp" "$bbrValue" "$fqValue" <<'PY'
            import sys
            path, enable_bbr, enable_fq = sys.argv[1:4]
            text = open(path, encoding="utf-8").read().splitlines()
            drop = set()
            if enable_bbr == "1":
                drop.add("net.ipv4.tcp_congestion_control")
            if enable_fq == "1":
                drop.add("net.core.default_qdisc")
            kept = []
            for line in text:
                key = line.split("=", 1)[0].strip()
                if key and key in drop:
                    continue
                kept.append(line)
            if enable_fq == "1":
                kept.append("net.core.default_qdisc = fq")
            if enable_bbr == "1":
                kept.append("net.ipv4.tcp_congestion_control = bbr")
            open(path, "w", encoding="utf-8").write("\n".join(kept).strip() + "\n")
            PY
            install -m 0644 "${'$'}tmp" "${'$'}conf"
            rm -f "${'$'}tmp"
            sysctl -p "${'$'}conf"
        """.trimIndent() + if (enableFq) "\n" + ActiveQdiscCommands.command("apply") else ""
    }
}
