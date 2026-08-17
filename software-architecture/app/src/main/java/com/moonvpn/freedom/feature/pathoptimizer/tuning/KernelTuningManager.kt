package com.moonvpn.freedom.feature.pathoptimizer.tuning

import com.moonvpn.freedom.data.network.SshCommandExecutor
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.feature.pathoptimizer.model.KernelTuningReceipt

class KernelTuningManager(
    private val executor: SshCommandExecutor = SshCommandExecutor()
) {
    suspend fun apply(
        server: ServerConnectionInfo,
        runId: String,
        role: String,
        includeUdpBuffers: Boolean
    ): KernelTuningReceipt {
        requireSafeToken(runId)
        requireSafeToken(role)
        val udpFlag = if (includeUdpBuffers) "1" else "0"
        val result = executor.executeDetailedAsRoot(
            server = server,
            command = """
                set -euo pipefail
                run_id='$runId'
                role='$role'
                include_udp='$udpFlag'
                snapshot="/var/backups/moonvpn/path-optimizer/${'$'}run_id/${'$'}role"
                managed="/etc/sysctl.d/99-moonvpn-smart-path.conf"
                mkdir -p "${'$'}snapshot"
                chmod 700 "${'$'}snapshot"
                if [ -f "${'$'}managed" ]; then
                  cp -a "${'$'}managed" "${'$'}snapshot/managed-before.conf"
                else
                  : > "${'$'}snapshot/managed-file-was-absent"
                fi

                keys='net.ipv4.tcp_congestion_control
                net.core.default_qdisc
                net.ipv4.tcp_mtu_probing
                net.ipv4.tcp_keepalive_time
                net.ipv4.tcp_keepalive_intvl
                net.ipv4.tcp_keepalive_probes
                net.core.somaxconn
                net.ipv4.tcp_max_syn_backlog
                net.ipv4.tcp_slow_start_after_idle
                net.core.rmem_max
                net.core.wmem_max'
                : > "${'$'}snapshot/sysctl-before.tsv"
                while IFS= read -r key; do
                  [ -n "${'$'}key" ] || continue
                  if value=${'$'}(sysctl -n "${'$'}key" 2>/dev/null); then
                    printf '%s\t%s\n' "${'$'}key" "${'$'}value" >> "${'$'}snapshot/sysctl-before.tsv"
                  fi
                done <<EOF_KEYS
                ${'$'}keys
                EOF_KEYS

                modprobe tcp_bbr 2>/dev/null || true
                modprobe sch_fq 2>/dev/null || true
                available_cc=${'$'}(sysctl -n net.ipv4.tcp_available_congestion_control 2>/dev/null || true)
                current_cc=${'$'}(sysctl -n net.ipv4.tcp_congestion_control 2>/dev/null || true)
                current_qdisc=${'$'}(sysctl -n net.core.default_qdisc 2>/dev/null || true)
                bbr=0
                fq=0
                : > "${'$'}snapshot/managed-next.conf"

                add_setting() {
                  key="${'$'}1"; value="${'$'}2"
                  if sysctl -n "${'$'}key" >/dev/null 2>&1; then
                    printf '%s = %s\n' "${'$'}key" "${'$'}value" >> "${'$'}snapshot/managed-next.conf"
                  fi
                }
                raise_floor() {
                  key="${'$'}1"; wanted="${'$'}2"
                  current=${'$'}(sysctl -n "${'$'}key" 2>/dev/null || true)
                  case "${'$'}current" in
                    ''|*[!0-9]*) return 0 ;;
                  esac
                  [ "${'$'}current" -ge "${'$'}wanted" ] || add_setting "${'$'}key" "${'$'}wanted"
                }
                lower_ceiling() {
                  key="${'$'}1"; wanted="${'$'}2"
                  current=${'$'}(sysctl -n "${'$'}key" 2>/dev/null || true)
                  case "${'$'}current" in
                    ''|*[!0-9]*) return 0 ;;
                  esac
                  [ "${'$'}current" -le "${'$'}wanted" ] || add_setting "${'$'}key" "${'$'}wanted"
                }

                case "${'$'}current_cc" in
                  bbr|bbr2|bbr3) bbr=1 ;;
                  *)
                    if printf '%s\n' "${'$'}available_cc" | grep -qw bbr; then
                      add_setting net.ipv4.tcp_congestion_control bbr
                      bbr=1
                    fi
                    ;;
                esac
                if [ "${'$'}current_qdisc" = fq ]; then
                  fq=1
                elif [ -d /sys/module/sch_fq ] || grep -qw sch_fq /proc/modules 2>/dev/null; then
                  add_setting net.core.default_qdisc fq
                  fq=1
                fi

                raise_floor net.ipv4.tcp_mtu_probing 1
                lower_ceiling net.ipv4.tcp_keepalive_time 120
                lower_ceiling net.ipv4.tcp_keepalive_intvl 30
                lower_ceiling net.ipv4.tcp_keepalive_probes 5
                raise_floor net.core.somaxconn 4096
                raise_floor net.ipv4.tcp_max_syn_backlog 4096
                add_setting net.ipv4.tcp_slow_start_after_idle 0

                if [ "${'$'}include_udp" = 1 ]; then
                  raise_floor net.core.rmem_max 16777216
                  raise_floor net.core.wmem_max 16777216
                fi

                install -m 644 "${'$'}snapshot/managed-next.conf" "${'$'}managed"
                sysctl -p "${'$'}managed" > "${'$'}snapshot/sysctl-apply.log" 2>&1
                chmod 600 "${'$'}snapshot/"*
                printf 'MOON_KERNEL_SNAPSHOT=%s\n' "${'$'}snapshot"
                printf 'MOON_KERNEL_BBR=%s\n' "${'$'}bbr"
                printf 'MOON_KERNEL_FQ=%s\n' "${'$'}fq"
                sed -n 's/^\([^#][^=]*\) = .*/MOON_KERNEL_KEY=\1/p' "${'$'}managed"
            """.trimIndent(),
            timeoutSeconds = 120
        )
        check(result.success) {
            result.error ?: result.stderr.ifBlank { "Kernel tuning failed on $role." }
        }
        val snapshot = marker(result.stdout, "MOON_KERNEL_SNAPSHOT=")
            ?: error("Kernel tuning did not return a snapshot path.")
        validateSnapshot(snapshot)
        val keys = result.stdout.lineSequence()
            .filter { it.startsWith("MOON_KERNEL_KEY=") }
            .map { it.substringAfter('=').trim() }
            .filter(String::isNotBlank)
            .toList()
        return KernelTuningReceipt(
            role = role,
            snapshotDirectory = snapshot,
            appliedKeys = keys,
            bbrEnabled = marker(result.stdout, "MOON_KERNEL_BBR=") == "1",
            fqEnabled = marker(result.stdout, "MOON_KERNEL_FQ=") == "1"
        )
    }

    suspend fun rollback(
        server: ServerConnectionInfo,
        receipt: KernelTuningReceipt
    ) {
        validateSnapshot(receipt.snapshotDirectory)
        val result = executor.executeDetailedAsRoot(
            server = server,
            command = """
                set -euo pipefail
                snapshot='${receipt.snapshotDirectory}'
                managed=/etc/sysctl.d/99-moonvpn-smart-path.conf
                test -d "${'$'}snapshot"
                if [ -f "${'$'}snapshot/managed-before.conf" ]; then
                  install -m 644 "${'$'}snapshot/managed-before.conf" "${'$'}managed"
                elif [ -f "${'$'}snapshot/managed-file-was-absent" ]; then
                  rm -f "${'$'}managed"
                fi
                while IFS=${'$'}'\t' read -r key value; do
                  [ -n "${'$'}key" ] || continue
                  sysctl -w "${'$'}key=${'$'}value" >/dev/null 2>&1 || true
                done < "${'$'}snapshot/sysctl-before.tsv"
                sysctl --system >/dev/null 2>&1 || true
                printf 'MOON_KERNEL_ROLLBACK=ok\n'
            """.trimIndent(),
            timeoutSeconds = 120
        )
        check(result.success) {
            result.error ?: result.stderr.ifBlank { "Kernel rollback failed for ${receipt.role}." }
        }
    }

    private fun marker(output: String, prefix: String): String? =
        output.lineSequence().lastOrNull { it.startsWith(prefix) }?.substringAfter(prefix)?.trim()

    private fun requireSafeToken(value: String) {
        require(value.matches(Regex("^[A-Za-z0-9_-]{1,80}$"))) { "Unsafe tuning identifier." }
    }

    private fun validateSnapshot(path: String) {
        require(
            path.matches(
                Regex("^/var/backups/moonvpn/path-optimizer/[A-Za-z0-9_-]{1,80}/[A-Za-z0-9_-]{1,80}$")
            )
        ) { "Kernel snapshot path failed validation." }
    }
}
