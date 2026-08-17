package com.moonvpn.freedom.data.network

import com.moonvpn.freedom.data.optimization.OptimizationAction
import com.moonvpn.freedom.data.optimization.OptimizationActionType
import com.moonvpn.freedom.data.server.ServerConnectionInfo

class TcpTuningApplier(
    private val executor: SshCommandExecutor =
        SshCommandExecutor(),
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
                    """
                    set -e
                    modprobe tcp_bbr
                    install -d -m 0755 /etc/sysctl.d
                    printf '%s\n' \
                        'net.ipv4.tcp_congestion_control = bbr' \
                        'net.ipv4.tcp_mtu_probing = 1' \
                        'net.ipv4.tcp_fastopen = 3' \
                        'net.ipv4.tcp_keepalive_time = 60' \
                        'net.ipv4.tcp_keepalive_intvl = 10' \
                        'net.ipv4.tcp_keepalive_probes = 6' \
                        > /etc/sysctl.d/99-moonvpn-optimization.conf.tmp
                    install -m 0644 /etc/sysctl.d/99-moonvpn-optimization.conf.tmp /etc/sysctl.d/99-moonvpn-optimization.conf
                    rm -f /etc/sysctl.d/99-moonvpn-optimization.conf.tmp
                    sysctl -p /etc/sysctl.d/99-moonvpn-optimization.conf
                    """.trimIndent()

                OptimizationActionType.SET_FQ_QDISC ->
                    """
                    set -e
                    modprobe sch_fq
                    install -d -m 0755 /etc/sysctl.d
                    printf '%s\n' \
                        'net.core.default_qdisc = fq' \
                        'net.ipv4.tcp_mtu_probing = 1' \
                        'net.ipv4.tcp_fastopen = 3' \
                        'net.ipv4.tcp_keepalive_time = 60' \
                        'net.ipv4.tcp_keepalive_intvl = 10' \
                        'net.ipv4.tcp_keepalive_probes = 6' \
                        > /etc/sysctl.d/99-moonvpn-optimization.conf.tmp
                    install -m 0644 /etc/sysctl.d/99-moonvpn-optimization.conf.tmp /etc/sysctl.d/99-moonvpn-optimization.conf
                    rm -f /etc/sysctl.d/99-moonvpn-optimization.conf.tmp
                    sysctl -p /etc/sysctl.d/99-moonvpn-optimization.conf
                    """.trimIndent()

                OptimizationActionType.ENABLE_BBR_AND_FQ ->
                    """
                    set -e
                    modprobe tcp_bbr
                    modprobe sch_fq
                    install -d -m 0755 /etc/sysctl.d
                    printf '%s\n' \
                        'net.core.default_qdisc = fq' \
                        'net.ipv4.tcp_congestion_control = bbr' \
                        'net.ipv4.tcp_mtu_probing = 1' \
                        'net.ipv4.tcp_fastopen = 3' \
                        'net.ipv4.tcp_keepalive_time = 60' \
                        'net.ipv4.tcp_keepalive_intvl = 10' \
                        'net.ipv4.tcp_keepalive_probes = 6' \
                        > /etc/sysctl.d/99-moonvpn-optimization.conf.tmp
                    install -m 0644 /etc/sysctl.d/99-moonvpn-optimization.conf.tmp /etc/sysctl.d/99-moonvpn-optimization.conf
                    rm -f /etc/sysctl.d/99-moonvpn-optimization.conf.tmp
                    sysctl -p /etc/sysctl.d/99-moonvpn-optimization.conf
                    """.trimIndent()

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
}
