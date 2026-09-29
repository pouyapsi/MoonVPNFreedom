package com.moonvpn.freedom.provisioning

import com.moonvpn.freedom.data.network.SshCommandExecutor
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import kotlinx.coroutines.delay

data class RelayTunnelResult(
    val success: Boolean,
    val listenPort: Int?,
    val message: String,
    val forwardedPorts: Set<Int> = emptySet()
)

data class RelayDnsResult(
    val success: Boolean,
    val resolvedAddresses: Set<String>,
    val message: String
)

/**
 * Creates the encrypted main <-> relay management tunnel and forwards only
 * the panel/config ports selected by MoonVPN. SSH is deliberately excluded.
 */
class RelayTunnelService(
    private val executor: SshCommandExecutor = SshCommandExecutor()
) {
    suspend fun verifyDomainBeforeSetup(
        main: ServerConnectionInfo,
        domain: String,
        panelUrl: String = "",
        subscriptionUrl: String = ""
    ): RelayDnsResult {
        val targets = verificationTargets(domain, panelUrl, subscriptionUrl)
            ?: return invalidSubscriptionResult()
        val dns = checkDns(main, domain, main.host,
            "Before Relay setup, the domain must point to the main server.")
        if (!dns.success) return dns
        val https = executor.executeDetailedAsRoot(
            main,
            endpointCurlChecks(domain, targets, main.host),
            timeoutSeconds = (30L * targets.size).coerceAtLeast(30L)
        )
        return if (https.success) dns.copy(
            message = "Verified: $domain currently points to the main server and HTTPS answers."
        ) else RelayDnsResult(
            false,
            dns.resolvedAddresses,
            "The domain points to the main server, but its current HTTPS endpoint did not answer: " +
                (https.error ?: https.stderr)
        )
    }

    suspend fun verifyDomainAfterSwitch(
        main: ServerConnectionInfo,
        relay: ServerConnectionInfo,
        domain: String,
        panelUrl: String = "",
        subscriptionUrl: String = ""
    ): RelayDnsResult {
        val targets = verificationTargets(domain, panelUrl, subscriptionUrl)
            ?: return invalidSubscriptionResult()
        val mainView = checkDns(main, domain, relay.host,
            "The domain has not reached the Relay DNS address yet.")
        if (!mainView.success) return mainView
        val relayView = checkDns(relay, domain, relay.host,
            "The Relay still sees the previous DNS address.")
        if (!relayView.success) return relayView
        val publicCheck = executor.executeDetailedAsRoot(
            main,
            endpointCurlChecks(domain, targets, domain, insecure = false),
            timeoutSeconds = (30L * targets.size).coerceAtLeast(30L)
        )
        return if (publicCheck.success) relayView.copy(
            message = "DNS points to Relay and public HTTPS reaches the main server through it."
        ) else RelayDnsResult(
            false,
            relayView.resolvedAddresses,
            "DNS points to Relay, but public HTTPS forwarding is not healthy yet: " +
                (publicCheck.error ?: publicCheck.stderr)
        )
    }

    suspend fun configure(
        main: ServerConnectionInfo,
        relay: ServerConnectionInfo,
        domain: String,
        installedInbounds: List<String>,
        panelUrl: String = "",
        subscriptionUrl: String = ""
    ): RelayTunnelResult {
        if (!main.host.matches(hostPattern) || !relay.host.matches(hostPattern) ||
            !domain.matches(hostPattern)) {
            return RelayTunnelResult(
                false,
                null,
                "The server address or domain contains unsupported characters."
            )
        }
        val httpsEndpoint = RelayHttpsEndpointResolver.fromPanelUrl(panelUrl)
        val subscriptionEndpoint = RelayHttpsEndpointResolver.fromSubscriptionUrl(
            subscriptionUrl, domain
        )
        if (subscriptionUrl.isNotBlank() && subscriptionEndpoint == null) {
            return RelayTunnelResult(
                false,
                null,
                "The saved subscription URL is not a valid HTTPS URL for $domain."
            )
        }
        val plan = RelayForwardingPlanFactory.create(
            installedInbounds, httpsEndpoint, subscriptionEndpoint
        )
        val existingRelayToMainChecks = plan.tcpPorts.sorted().joinToString("\n") {
            "systemctl cat moonvpn-relay-main-client.service | " +
                "grep -F -- '-L 0.0.0.0:$it:127.0.0.1:$it' >/dev/null"
        }
        val existingRelayToMain = executor.executeDetailedAsRoot(
            relay,
            """
                set -eu
                systemctl is-active --quiet moonvpn-relay-main-client.service
                systemctl cat moonvpn-relay-main-client.service | \
                  grep -F -- 'root@${main.host}' >/dev/null
$existingRelayToMainChecks
${endpointCurlChecks(domain, plan.httpsTargets, "127.0.0.1").prependIndent("                ")}
            """.trimIndent(),
            timeoutSeconds = (30L * plan.httpsTargets.size).coerceAtLeast(30L)
        )
        if (existingRelayToMain.success) {
            return relayTcpFallbackResult(
                main.port,
                plan.tcpPorts,
                plan.udpPorts,
                "The existing restricted Relay-to-Main SSH tunnel and HTTPS forwarding were verified."
            )
        }
        val mainKeyResult = prepareAndReadPublicKey(main)
        val mainKey = mainKeyResult.publicKey
            ?: return RelayTunnelResult(
                false,
                null,
                "Could not prepare the main-server WireGuard key: ${mainKeyResult.error}"
            )
        val relayKeyResult = prepareAndReadPublicKey(relay)
        val relayKey = relayKeyResult.publicKey
            ?: return RelayTunnelResult(
                false,
                null,
                "Could not prepare the Relay WireGuard key: ${relayKeyResult.error}"
            )
        if (!keyPattern.matches(mainKey) || !keyPattern.matches(relayKey)) {
            return RelayTunnelResult(false, null, "WireGuard public-key validation failed.")
        }

        var listenPort: Int? = null
        var lastTunnelError = ""
        val candidatePorts = RELAY_TUNNEL_PORTS.filterNot { it in plan.udpPorts }
        for (candidate in candidatePorts) {
            val mainResult = executor.executeDetailedAsRoot(
                main,
                configCommand(
                    address = MAIN_TUNNEL_ADDRESS,
                    peerKey = relayKey,
                    endpoint = "${relay.host}:$candidate",
                    allowedIp = RELAY_TUNNEL_IP,
                    listenPort = candidate
                ),
                timeoutSeconds = 240
            )
            if (!mainResult.success) {
                lastTunnelError = "Main could not listen on UDP/$candidate: " +
                    (mainResult.error ?: mainResult.stderr)
                continue
            }
            val relayResult = executor.executeDetailedAsRoot(
                relay,
                configCommand(
                    address = RELAY_TUNNEL_ADDRESS,
                    peerKey = mainKey,
                    endpoint = "${main.host}:$candidate",
                    allowedIp = MAIN_TUNNEL_IP,
                    listenPort = candidate
                ),
                timeoutSeconds = 240
            )
            if (!relayResult.success) {
                lastTunnelError = "Relay could not listen on UDP/$candidate: " +
                    (relayResult.error ?: relayResult.stderr)
                continue
            }

            val handshake = executor.executeDetailedAsRoot(
                relay,
                """
                    set -eu
                    for attempt in 1 2 3 4 5 6; do
                      ping -c 1 -W 1 $MAIN_TUNNEL_IP >/dev/null 2>&1 || true
                      now=${'$'}(date +%s)
                      if wg show moonrelay latest-handshakes | awk -v now="${'$'}now" \
                        '{ if (${'$'}2 > 0 && now - ${'$'}2 < 90) ok=1 } END { exit !ok }'; then
                        exit 0
                      fi
                      sleep 3
                    done
                    echo "No fresh WireGuard handshake on UDP/$candidate." >&2
                    exit 46
                """.trimIndent(),
                timeoutSeconds = 35
            )
            if (handshake.success) {
                listenPort = candidate
                break
            }
            lastTunnelError = handshake.error ?: handshake.stderr
        }

        val selectedPort = listenPort ?: return configureSshTcpFallback(
            main = main,
            relay = relay,
            domain = domain,
            tcpPorts = plan.tcpPorts,
            udpPorts = plan.udpPorts,
            httpsTargets = plan.httpsTargets,
            wireGuardDetail = "No handshake on UDP ports ${candidatePorts.joinToString()}. " +
                lastTunnelError
        )

        val forwardResult = executor.executeDetailedAsRoot(
            relay,
            forwardingCommand(
                plan.tcpPorts, plan.udpPorts, selectedPort, domain, plan.httpsTargets
            ),
            timeoutSeconds = 180
        )
        if (!forwardResult.success) {
            return RelayTunnelResult(false, selectedPort,
                forwardResult.error ?: forwardResult.stderr)
        }

        val mainHealthResult = executor.executeDetailedAsRoot(
            main,
            mainHealthMonitorCommand(),
            timeoutSeconds = 90
        )
        if (!mainHealthResult.success) {
            return RelayTunnelResult(
                false,
                selectedPort,
                "The Relay tunnel is working, but its main-server self-healing monitor " +
                    "could not be installed: " +
                    (mainHealthResult.error ?: mainHealthResult.stderr)
            )
        }

        val test = executor.executeDetailedAsRoot(
            relay,
            """
                set -eu
                now=${'$'}(date +%s)
                wg show moonrelay latest-handshakes | awk -v now="${'$'}now" \
                  '{ if (${'$'}2 > 0 && now - ${'$'}2 < 90) ok=1 } END { exit !ok }'
${endpointCurlChecks(domain, plan.httpsTargets, MAIN_TUNNEL_IP).prependIndent("                ")}
            """.trimIndent(),
            timeoutSeconds = (30L * plan.httpsTargets.size + 20L)
        )
        return RelayTunnelResult(
            test.success,
            selectedPort,
            test.error ?: test.stderr.ifBlank {
                if (test.success) {
                    "Relay tunnel, handshake and selective port forwarding were verified."
                } else {
                    "WireGuard handshake succeeded on UDP/$selectedPort, but HTTPS through the tunnel failed: " +
                        (test.error ?: test.stderr).ifBlank { "the main server did not answer through its tunnel address." }
                }
            },
            forwardedPorts = if (test.success) plan.tcpPorts + plan.udpPorts else emptySet()
        )
    }

    /**
     * Some Iran/international routes block every tested UDP port. In that case
     * Relay-to-Main SSH can be blocked even when Main-to-Relay SSH works. Main
     * therefore owns the key and opens restricted remote forwards on Relay.
     */
    private suspend fun configureSshTcpFallback(
        main: ServerConnectionInfo,
        relay: ServerConnectionInfo,
        domain: String,
        tcpPorts: Set<Int>,
        udpPorts: Set<Int>,
        httpsTargets: List<RelayHttpsEndpoint>,
        wireGuardDetail: String
    ): RelayTunnelResult {
        if (tcpPorts.isEmpty()) {
            return RelayTunnelResult(
                false,
                null,
                "$wireGuardDetail No TCP inbound is available for the encrypted SSH fallback."
            )
        }

        if (!relay.username.matches(usernamePattern)) {
            return RelayTunnelResult(false, null, "The Relay SSH username is invalid.")
        }
        val primaryTarget = httpsTargets.first()

        val keyResult = executor.executeDetailedAsRoot(
            main,
            """
                set -eu
                install -d -m 700 /var/lib/moonvpn-relay
                if [ ! -s /var/lib/moonvpn-relay/id_ed25519 ]; then
                  rm -f /var/lib/moonvpn-relay/id_ed25519.pub
                  ssh-keygen -q -t ed25519 -N '' \
                    -C moonvpn-relay-tcp -f /var/lib/moonvpn-relay/id_ed25519
                fi
                chmod 600 /var/lib/moonvpn-relay/id_ed25519
                cat /var/lib/moonvpn-relay/id_ed25519.pub
            """.trimIndent(),
            timeoutSeconds = 60
        )
        val publicKey = keyResult.stdout.lineSequence().map(String::trim)
            .lastOrNull { sshPublicKeyPattern.matches(it) }
            ?: return RelayTunnelResult(
                false,
                null,
                "$wireGuardDetail SSH fallback key creation failed: " +
                    (keyResult.error ?: keyResult.stderr.ifBlank { "invalid public key" })
            )

        val permitListen = tcpPorts.sorted().joinToString(",") {
            "permitlisten=\"0.0.0.0:$it\""
        }
        val authorizedLine = "restrict,port-forwarding,$permitListen $publicKey"
        val sshCandidatePorts = listOf(8443, 2053, 2087, 2222, relay.port)
            .distinct()
            .filterNot(tcpPorts::contains)
        val sshPortConfig = sshCandidatePorts.joinToString("\n") { "Port $it" }
            .prependIndent("                ")
        val sshPortFirewallRules = sshCandidatePorts.joinToString("\n") {
            "ufw allow $it/tcp comment 'MoonVPN Relay SSH transport'"
        }.prependIndent("                  ")
        val authorizeResult = executor.executeDetailedAsRoot(
            relay,
            """
                set -eu
                relay_user='${relay.username}'
                relay_home=${'$'}(getent passwd "${'$'}relay_user" | cut -d: -f6)
                test -n "${'$'}relay_home"
                if [ -f "${'$'}relay_home/.ssh/authorized_keys" ]; then
                  sed -i '/ moonvpn-relay-tcp${'$'}/d' "${'$'}relay_home/.ssh/authorized_keys"
                fi
                install -d -m 700 /root/.ssh
                touch /root/.ssh/authorized_keys
                chmod 600 /root/.ssh/authorized_keys
                tmp=${'$'}(mktemp)
                grep -v ' moonvpn-relay-tcp${'$'}' /root/.ssh/authorized_keys > "${'$'}tmp" || true
                printf '%s\n' '$authorizedLine' >> "${'$'}tmp"
                cat "${'$'}tmp" > /root/.ssh/authorized_keys
                rm -f "${'$'}tmp"
                install -d -m 755 /etc/ssh/sshd_config.d
                cat > /etc/ssh/sshd_config.d/99-moonvpn-relay.conf <<'MOONVPN_SSHD'
                GatewayPorts clientspecified
$sshPortConfig
                MOONVPN_SSHD
                sshd -t
                systemctl reload ssh 2>/dev/null || systemctl reload sshd
                if command -v ufw >/dev/null 2>&1 && ufw status | grep -q '^Status: active'; then
$sshPortFirewallRules
                fi
            """.trimIndent(),
            timeoutSeconds = 60
        )
        if (!authorizeResult.success) {
            return RelayTunnelResult(
                false,
                null,
                "$wireGuardDetail Relay rejected the restricted SSH fallback key: " +
                    (authorizeResult.error ?: authorizeResult.stderr)
            )
        }

        var probeResult = executor.executeDetailedAsRoot(
            main,
            """
                set -u
                systemctl disable --now moonvpn-relay-tcp-client.service 2>/dev/null || true
                for ssh_port in ${sshCandidatePorts.joinToString(" ")}; do
                  probe_output=${'$'}(timeout --signal=TERM --kill-after=2s 18s \
                    /usr/bin/ssh -T -p "${'$'}ssh_port" \
                    -i /var/lib/moonvpn-relay/id_ed25519 \
                    -o BatchMode=yes -o ExitOnForwardFailure=yes \
                    -o ConnectTimeout=8 -o ConnectionAttempts=1 -o IPQoS=none \
                    -o StrictHostKeyChecking=accept-new \
                    -o UserKnownHostsFile=/var/lib/moonvpn-relay/known_hosts \
                    -R 0.0.0.0:${primaryTarget.port}:127.0.0.1:${primaryTarget.port} root@${relay.host} \
                    "printf 'MOON_RELAY_FORWARD_READY\\n'" 2>&1)
                  result=${'$'}?
                  if [ "${'$'}result" -eq 0 ] && \
                    printf '%s\\n' "${'$'}probe_output" | grep -Fxq MOON_RELAY_FORWARD_READY; then
                    echo "MOON_RELAY_SSH_PORT=${'$'}ssh_port"
                    exit 0
                  fi
                done
                echo 'No Relay SSH port completed authentication and remote-forward setup.' >&2
                exit 48
            """.trimIndent(),
            timeoutSeconds = ((sshCandidatePorts.size * 15) + 20).toLong()
        )
        if (!probeResult.success && probeResult.isTransientSshFailure()) {
            // The pooled mobile SSH session may look connected although the
            // underlying socket was dropped. The executor invalidates that
            // session on failure; one delayed retry opens a fresh connection.
            // This probe is idempotent and is safe to repeat.
            delay(1_500)
            probeResult = executor.executeDetailedAsRoot(
                main,
                """
                    set -u
                    systemctl disable --now moonvpn-relay-tcp-client.service 2>/dev/null || true
                    for ssh_port in ${sshCandidatePorts.joinToString(" ")}; do
                      probe_output=${'$'}(timeout --signal=TERM --kill-after=2s 18s \
                        /usr/bin/ssh -T -p "${'$'}ssh_port" \
                        -i /var/lib/moonvpn-relay/id_ed25519 \
                        -o BatchMode=yes -o ExitOnForwardFailure=yes \
                        -o ConnectTimeout=8 -o ConnectionAttempts=1 -o IPQoS=none \
                        -o StrictHostKeyChecking=accept-new \
                        -o UserKnownHostsFile=/var/lib/moonvpn-relay/known_hosts \
                        -R 0.0.0.0:${primaryTarget.port}:127.0.0.1:${primaryTarget.port} root@${relay.host} \
                        "printf 'MOON_RELAY_FORWARD_READY\\n'" 2>&1)
                      result=${'$'}?
                      if [ "${'$'}result" -eq 0 ] && \
                        printf '%s\\n' "${'$'}probe_output" | grep -Fxq MOON_RELAY_FORWARD_READY; then
                        echo "MOON_RELAY_SSH_PORT=${'$'}ssh_port"
                        exit 0
                      fi
                    done
                    echo 'No Relay SSH port completed authentication and remote-forward setup.' >&2
                    exit 48
                """.trimIndent(),
                timeoutSeconds = ((sshCandidatePorts.size * 15) + 20).toLong()
            )
        }
        val selectedSshPort = probeResult.stdout.lineSequence()
            .map(String::trim)
            .lastOrNull { it.startsWith("MOON_RELAY_SSH_PORT=") }
            ?.substringAfter('=')
            ?.toIntOrNull()
            ?: return configureRelayToMainSshFallback(
                main = main,
                relay = relay,
                domain = domain,
                tcpPorts = tcpPorts,
                udpPorts = udpPorts,
                httpsTargets = httpsTargets,
                priorDetail = "$wireGuardDetail Main-to-Relay SSH transport selection failed: " +
                    (probeResult.error ?: probeResult.stderr.ifBlank { probeResult.stdout })
            )

        val forwardArguments = tcpPorts.sorted().joinToString(" ") {
            "-R 0.0.0.0:$it:127.0.0.1:$it"
        }
        val ufwRules = tcpPorts.sorted().joinToString("\n") {
            "ufw allow $it/tcp comment 'MoonVPN encrypted TCP Relay'"
        }.prependIndent("                ")

        val cleanupOldRelayService = executor.executeDetailedAsRoot(
            relay,
            """
                systemctl disable --now moonvpn-relay-tcp.service 2>/dev/null || true
                systemctl disable --now moonvpn-relay-forward.service 2>/dev/null || true
${managedFirewallCleanupCommand().prependIndent("                ")}
            """.trimIndent(),
            timeoutSeconds = 30
        )
        if (!cleanupOldRelayService.success) {
            return RelayTunnelResult(
                false, null, cleanupOldRelayService.error ?: cleanupOldRelayService.stderr
            )
        }

        val serviceResult = executor.executeDetailedAsRoot(
            main,
            """
                set -eu
                cat > /etc/systemd/system/moonvpn-relay-tcp-client.service <<'MOONVPN_SSH_UNIT'
                [Unit]
                Description=MoonVPN reverse encrypted TCP Relay fallback
                After=network-online.target ssh.service
                Wants=network-online.target

                [Service]
                Type=simple
                ExecStart=/usr/bin/ssh -NT -p $selectedSshPort -i /var/lib/moonvpn-relay/id_ed25519 -o BatchMode=yes -o ExitOnForwardFailure=yes -o ConnectTimeout=12 -o ConnectionAttempts=3 -o IPQoS=none -o ServerAliveInterval=20 -o ServerAliveCountMax=3 -o StrictHostKeyChecking=accept-new -o UserKnownHostsFile=/var/lib/moonvpn-relay/known_hosts $forwardArguments root@${relay.host}
                Restart=always
                RestartSec=5

                [Install]
                WantedBy=multi-user.target
                MOONVPN_SSH_UNIT
                systemctl daemon-reload
                systemctl enable moonvpn-relay-tcp-client.service
                systemctl restart moonvpn-relay-tcp-client.service
            """.trimIndent(),
            timeoutSeconds = 60
        )
        if (!serviceResult.success) {
            return RelayTunnelResult(
                false,
                null,
                "$wireGuardDetail Encrypted SSH fallback could not start: " +
                    (serviceResult.error ?: serviceResult.stderr)
            )
        }

        val relayVerification = executor.executeDetailedAsRoot(
            relay,
            """
                set -eu
                if command -v ufw >/dev/null 2>&1 && ufw status | grep -q '^Status: active'; then
$ufwRules
                fi
                for attempt in 1 2 3 4 5 6 7 8; do
                  if ${listenerChecks(httpsTargets).replace("\n", " && \\\n                    ")} && \
${endpointCurlChecks(domain, httpsTargets, "127.0.0.1", maxTimeSeconds = 8).prependIndent("                    ").replace("\n", " && \\\n                    ")}; then
                    exit 0
                  fi
                  sleep 3
                done
                echo 'The reverse SSH session did not create a working HTTPS listener on Relay.' >&2
                ss -ltnp >&2 || true
                exit 47
            """.trimIndent(),
            timeoutSeconds = 90
        )
        if (!relayVerification.success) {
            val mainStatus = executor.executeDetailedAsRoot(
                main,
                "systemctl status moonvpn-relay-tcp-client.service --no-pager -l || true",
                timeoutSeconds = 30
            )
            return configureRelayToMainSshFallback(
                main = main,
                relay = relay,
                domain = domain,
                tcpPorts = tcpPorts,
                udpPorts = udpPorts,
                httpsTargets = httpsTargets,
                priorDetail = "$wireGuardDetail Main-to-Relay reverse SSH verification failed: " +
                    (relayVerification.error ?: relayVerification.stderr) + "\n" + mainStatus.stdout
            )
        }

        return relayTcpFallbackResult(
            main.port,
            tcpPorts,
            udpPorts,
            "WireGuard UDP was blocked by the network, so an encrypted persistent SSH " +
                "Relay was configured and its HTTPS targets were verified."
        )
    }

    /**
     * Iran-to-international SSH can stay stable when the reverse direction
     * stalls after authentication. In that case Relay owns the restricted key
     * and opens local listeners for only the approved Main-server ports.
     */
    private suspend fun configureRelayToMainSshFallback(
        main: ServerConnectionInfo,
        relay: ServerConnectionInfo,
        domain: String,
        tcpPorts: Set<Int>,
        udpPorts: Set<Int>,
        httpsTargets: List<RelayHttpsEndpoint>,
        priorDetail: String
    ): RelayTunnelResult {
        val keyResult = executor.executeDetailedAsRoot(
            relay,
            """
                set -eu
                install -d -m 700 /var/lib/moonvpn-main-relay
                if [ ! -s /var/lib/moonvpn-main-relay/id_ed25519 ]; then
                  rm -f /var/lib/moonvpn-main-relay/id_ed25519.pub
                  ssh-keygen -q -t ed25519 -N '' -C moonvpn-relay-main-tcp \
                    -f /var/lib/moonvpn-main-relay/id_ed25519
                fi
                chmod 600 /var/lib/moonvpn-main-relay/id_ed25519
                cat /var/lib/moonvpn-main-relay/id_ed25519.pub
            """.trimIndent(),
            timeoutSeconds = 60
        )
        val publicKey = keyResult.stdout.lineSequence().map(String::trim)
            .lastOrNull { relayToMainPublicKeyPattern.matches(it) }
            ?: return RelayTunnelResult(
                false,
                null,
                "$priorDetail Relay-to-Main fallback key creation failed: " +
                    (keyResult.error ?: keyResult.stderr.ifBlank { "invalid public key" })
            )

        val permitOpen = tcpPorts.sorted().joinToString(",") {
            "permitopen=\"127.0.0.1:$it\""
        }
        val authorizedLine = "restrict,port-forwarding,$permitOpen $publicKey"
        val authorizeResult = executor.executeDetailedAsRoot(
            main,
            """
                set -eu
                install -d -m 700 /root/.ssh
                touch /root/.ssh/authorized_keys
                chmod 600 /root/.ssh/authorized_keys
                install -d -m 700 /var/backups/moonvpn/relay
                if ! grep -q ' moonvpn-relay-main-tcp${'$'}' /root/.ssh/authorized_keys; then
                  cp -a /root/.ssh/authorized_keys \
                    /var/backups/moonvpn/relay/authorized_keys-before-relay-to-main
                fi
                tmp=${'$'}(mktemp)
                grep -v ' moonvpn-relay-main-tcp${'$'}' /root/.ssh/authorized_keys > "${'$'}tmp" || true
                printf '%s\\n' '$authorizedLine' >> "${'$'}tmp"
                cat "${'$'}tmp" > /root/.ssh/authorized_keys
                rm -f "${'$'}tmp"
            """.trimIndent(),
            timeoutSeconds = 60
        )
        if (!authorizeResult.success) {
            return RelayTunnelResult(
                false,
                null,
                "$priorDetail Main server rejected the restricted Relay key: " +
                    (authorizeResult.error ?: authorizeResult.stderr)
            )
        }

        val stopUnhealthyReverse = executor.executeDetailedAsRoot(
            main,
            "systemctl disable --now moonvpn-relay-tcp-client.service 2>/dev/null || true",
            timeoutSeconds = 30
        )
        if (!stopUnhealthyReverse.success) {
            return RelayTunnelResult(
                false,
                null,
                "$priorDetail The unhealthy Main-to-Relay service could not be stopped safely: " +
                    (stopUnhealthyReverse.error ?: stopUnhealthyReverse.stderr)
            )
        }

        val localForwardArguments = tcpPorts.sorted().joinToString(" ") {
            "-L 0.0.0.0:$it:127.0.0.1:$it"
        }
        val ufwRules = tcpPorts.sorted().joinToString("\n") {
            "ufw allow $it/tcp comment 'MoonVPN encrypted TCP Relay'"
        }.prependIndent("                  ")
        val serviceResult = executor.executeDetailedAsRoot(
            relay,
            """
                set -eu
                systemctl disable --now moonvpn-relay-forward.service 2>/dev/null || true
${managedFirewallCleanupCommand().prependIndent("                ")}
                if [ -f /etc/systemd/system/moonvpn-relay-main-client.service ] && \
                  [ ! -f /var/backups/moonvpn/relay/moonvpn-relay-main-client.service ]; then
                  install -d -m 700 /var/backups/moonvpn/relay
                  cp -a /etc/systemd/system/moonvpn-relay-main-client.service \
                    /var/backups/moonvpn/relay/moonvpn-relay-main-client.service
                fi
                cat > /etc/systemd/system/moonvpn-relay-main-client.service <<'MOONVPN_RELAY_MAIN_UNIT'
                [Unit]
                Description=MoonVPN encrypted Relay to Main TCP fallback
                After=network-online.target ssh.service
                Wants=network-online.target

                [Service]
                Type=simple
                ExecStart=/usr/bin/ssh -NT -g -p ${main.port} -i /var/lib/moonvpn-main-relay/id_ed25519 -o BatchMode=yes -o ExitOnForwardFailure=yes -o ConnectTimeout=12 -o ConnectionAttempts=3 -o IPQoS=none -o ServerAliveInterval=20 -o ServerAliveCountMax=3 -o StrictHostKeyChecking=accept-new -o UserKnownHostsFile=/var/lib/moonvpn-main-relay/known_hosts $localForwardArguments root@${main.host}
                Restart=always
                RestartSec=5

                [Install]
                WantedBy=multi-user.target
                MOONVPN_RELAY_MAIN_UNIT
                systemctl daemon-reload
                systemctl enable moonvpn-relay-main-client.service
                systemctl restart moonvpn-relay-main-client.service
                if command -v ufw >/dev/null 2>&1 && ufw status | grep -q '^Status: active'; then
$ufwRules
                fi
            """.trimIndent(),
            timeoutSeconds = 60
        )
        if (!serviceResult.success) {
            return RelayTunnelResult(
                false,
                null,
                "$priorDetail Relay-to-Main encrypted fallback could not start: " +
                    (serviceResult.error ?: serviceResult.stderr)
            )
        }

        val verification = executor.executeDetailedAsRoot(
            relay,
            """
                set -eu
                for attempt in 1 2 3 4 5 6 7 8 9 10; do
                  if systemctl is-active --quiet moonvpn-relay-main-client.service && \
                    ${listenerChecks(httpsTargets).replace("\n", " && \\\n                    ")} && \
${endpointCurlChecks(domain, httpsTargets, "127.0.0.1", maxTimeSeconds = 8).prependIndent("                    ").replace("\n", " && \\\n                    ")}; then
                    exit 0
                  fi
                  sleep 3
                done
                echo 'Relay-to-Main SSH connected, but the forwarded HTTPS endpoint is not healthy.' >&2
                systemctl status moonvpn-relay-main-client.service --no-pager -l >&2 || true
                ss -ltnp >&2 || true
                exit 49
            """.trimIndent(),
            timeoutSeconds = 105
        )
        if (!verification.success) {
            return RelayTunnelResult(
                false,
                null,
                "$priorDetail Relay-to-Main verification failed: " +
                    (verification.error ?: verification.stderr)
            )
        }

        return relayTcpFallbackResult(
            main.port,
            tcpPorts,
            udpPorts,
            "The Main-to-Relay direction was unstable, so a restricted persistent " +
                "Relay-to-Main SSH tunnel was configured and its HTTPS targets were verified."
        )
    }

    private suspend fun checkDns(
        source: ServerConnectionInfo,
        domain: String,
        expectedIp: String,
        failureMessage: String
    ): RelayDnsResult {
        if (!domain.matches(hostPattern)) {
            return RelayDnsResult(false, emptySet(), "The domain is missing or invalid.")
        }
        val result = executor.executeDetailedAsRoot(
            source,
            "getent ahostsv4 $domain | awk '{print ${'$'}1}' | sort -u",
            timeoutSeconds = 30
        )
        val addresses = result.stdout.lineSequence().map(String::trim)
            .filter(String::isNotBlank).toSet()
        val success = result.success && expectedIp in addresses
        return RelayDnsResult(
            success,
            addresses,
            if (success) "DNS verified: $domain -> $expectedIp" else
                "$failureMessage Current IPv4 results: ${addresses.ifEmpty { setOf("none") }.joinToString()}"
        )
    }

    private suspend fun prepareAndReadPublicKey(
        server: ServerConnectionInfo
    ): PublicKeyPreparationResult {
        val result = executor.executeDetailedAsRoot(
            server,
            """
                set -eu
                command -v wg >/dev/null || {
                  export DEBIAN_FRONTEND=noninteractive

                  # A previous interrupted mobile session may leave apt running.
                  # Never start a second package operation while dpkg/apt owns a lock.
                  waited=0
                  while fuser /var/lib/dpkg/lock-frontend /var/lib/dpkg/lock \
                    /var/lib/apt/lists/lock /var/cache/apt/archives/lock \
                    >/dev/null 2>&1; do
                    if [ "${'$'}waited" -ge 180 ]; then
                      echo "The package manager is still busy after 180 seconds. Wait for apt/unattended-upgrades to finish, then retry this saved Relay step." >&2
                      exit 41
                    fi
                    sleep 5
                    waited=${'$'}((waited + 5))
                  done

                  apt_options="-o Acquire::Retries=1 -o Acquire::ForceIPv4=true -o Acquire::http::Timeout=12 -o Acquire::https::Timeout=12 -o DPkg::Lock::Timeout=180"

                  # A regional network may block one Ubuntu repository while the
                  # package indexes and the reachable mirrors are still usable.
                  # Therefore apt-update is best-effort; package installation and
                  # the resulting `wg` executable are the actual success criteria.
                  timeout --signal=TERM --kill-after=15s 150s \
                    apt-get ${'$'}apt_options update || true

                  if ! timeout --signal=TERM --kill-after=15s 240s \
                    apt-get ${'$'}apt_options install -y --no-install-recommends \
                      wireguard-tools iptables curl; then
                    # Refresh once more for servers whose image shipped without
                    # package lists, then retry the required package operation.
                    timeout --signal=TERM --kill-after=15s 150s \
                      apt-get ${'$'}apt_options update || true
                    timeout --signal=TERM --kill-after=15s 240s \
                      apt-get ${'$'}apt_options install -y --no-install-recommends \
                        wireguard-tools iptables curl || {
                        echo "wireguard-tools installation failed on this Relay. Reachable Ubuntu package indexes are required; the unreachable optional repository was ignored." >&2
                        exit 43
                      }
                  fi
                }
                command -v wg >/dev/null || {
                  echo "wireguard-tools finished without providing the wg command." >&2
                  exit 44
                }
                install -d -m 700 /etc/wireguard
                if [ ! -s /etc/wireguard/moonrelay.key ]; then
                  umask 077
                  wg genkey > /etc/wireguard/moonrelay.key
                fi
                test "${'$'}(wc -c < /etc/wireguard/moonrelay.key)" -ge 44 || {
                  echo "The generated WireGuard private key is incomplete." >&2
                  exit 45
                }
                wg pubkey < /etc/wireguard/moonrelay.key
            """.trimIndent(),
            timeoutSeconds = 720
        )
        val publicKey = result.stdout.lineSequence().map(String::trim)
            .lastOrNull(keyPattern::matches)
        val stderrDetail = result.stderr.trim().takeIf { it.isNotBlank() }
        val stdoutDetail = result.stdout.lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .toList()
            .takeLast(8)
            .joinToString("\n")
            .takeIf { it.isNotBlank() }
        val detail: String = result.error
            ?: stderrDetail
            ?: stdoutDetail
            ?: "The server did not return a valid WireGuard public key."
        return PublicKeyPreparationResult(publicKey, detail)
    }

    private fun com.moonvpn.freedom.data.network.SshCommandResult.isTransientSshFailure(): Boolean {
        val detail = error.orEmpty()
        return detail.contains("SSH port did not answer", ignoreCase = true) ||
            detail.contains("socket is not established", ignoreCase = true) ||
            detail.contains("session is down", ignoreCase = true) ||
            detail.contains("connection reset", ignoreCase = true)
    }

    private fun configCommand(
        address: String,
        peerKey: String,
        endpoint: String,
        allowedIp: String,
        listenPort: Int
    ) = """
        set -eu
        test -s /etc/wireguard/moonrelay.key
        private_key=${'$'}(cat /etc/wireguard/moonrelay.key)
        cat > /etc/wireguard/moonrelay.conf <<EOF
        [Interface]
        Address = $address
        PrivateKey = ${'$'}private_key
        ListenPort = $listenPort

        [Peer]
        PublicKey = $peerKey
        Endpoint = $endpoint
        AllowedIPs = $allowedIp
        PersistentKeepalive = 20
        EOF
        chmod 600 /etc/wireguard/moonrelay.conf
        if command -v ufw >/dev/null 2>&1 && ufw status | grep -q '^Status: active'; then
          ufw allow $listenPort/udp comment 'MoonVPN encrypted Relay tunnel'
        fi
        systemctl enable wg-quick@moonrelay
        systemctl restart wg-quick@moonrelay
    """.trimIndent()

    private fun forwardingCommand(
        tcpPorts: Set<Int>,
        udpPorts: Set<Int>,
        tunnelPort: Int,
        domain: String,
        httpsTargets: List<RelayHttpsEndpoint>
    ): String {
        val tcp = tcpPorts.joinToString(",")
        val udp = udpPorts.joinToString(",")
        val tcpRules = if (tcp.isBlank()) "true" else """
            iptables -t nat -A MOONVPN_RELAY_NAT -p tcp -m multiport --dports $tcp -j DNAT --to-destination $MAIN_TUNNEL_IP
            iptables -A MOONVPN_RELAY_FWD -i ${'$'}public_if -o moonrelay -d $MAIN_TUNNEL_IP -p tcp -m multiport --dports $tcp -j ACCEPT
        """.trimIndent()
        val udpRules = if (udp.isBlank()) "true" else """
            iptables -t nat -A MOONVPN_RELAY_NAT -p udp -m multiport --dports $udp -j DNAT --to-destination $MAIN_TUNNEL_IP
            iptables -A MOONVPN_RELAY_FWD -i ${'$'}public_if -o moonrelay -d $MAIN_TUNNEL_IP -p udp -m multiport --dports $udp -j ACCEPT
        """.trimIndent()
        val firewallRules = "$tcpRules\n$udpRules".prependIndent("            ")
        val ufwRules = buildList {
            tcpPorts.forEach { add("ufw allow $it/tcp comment 'MoonVPN Relay forward'") }
            udpPorts.forEach { add("ufw allow $it/udp comment 'MoonVPN Relay forward'") }
        }.joinToString("\n").prependIndent("              ")
        val tcpHealthCheck = if (tcp.isBlank()) "true" else
            "iptables -t nat -C MOONVPN_RELAY_NAT -p tcp -m multiport --dports $tcp " +
                "-j DNAT --to-destination $MAIN_TUNNEL_IP"
        val udpHealthCheck = if (udp.isBlank()) "true" else
            "iptables -t nat -C MOONVPN_RELAY_NAT -p udp -m multiport --dports $udp " +
                "-j DNAT --to-destination $MAIN_TUNNEL_IP"
        return """
            set -eu
            systemctl disable --now moonvpn-relay-main-client.service 2>/dev/null || true
            systemctl disable --now moonvpn-relay-tcp.service 2>/dev/null || true
${managedFirewallCleanupCommand().prependIndent("            ")}
            sysctl -w net.ipv4.ip_forward=1 >/dev/null
            printf 'net.ipv4.ip_forward=1\n' > /etc/sysctl.d/99-moonvpn-relay.conf
            cat > /usr/local/sbin/moonvpn-relay-forward <<'MOONVPN_RELAY_SCRIPT'
            #!/bin/sh
            set -eu
            public_if=${'$'}(ip -4 route show default | awk 'NR==1 {print ${'$'}5}')
            test -n "${'$'}public_if"
            iptables -t nat -N MOONVPN_RELAY_NAT 2>/dev/null || true
            iptables -t nat -F MOONVPN_RELAY_NAT
            iptables -N MOONVPN_RELAY_FWD 2>/dev/null || true
            iptables -F MOONVPN_RELAY_FWD
            iptables -t nat -C PREROUTING -j MOONVPN_RELAY_NAT 2>/dev/null || \
              iptables -t nat -I PREROUTING 1 -j MOONVPN_RELAY_NAT
            iptables -C FORWARD -j MOONVPN_RELAY_FWD 2>/dev/null || \
              iptables -I FORWARD 1 -j MOONVPN_RELAY_FWD
$firewallRules
            iptables -t nat -C POSTROUTING -o moonrelay -d $MAIN_TUNNEL_IP -j MASQUERADE 2>/dev/null || \
              iptables -t nat -A POSTROUTING -o moonrelay -d $MAIN_TUNNEL_IP -j MASQUERADE
            iptables -A MOONVPN_RELAY_FWD -i moonrelay -m conntrack --ctstate ESTABLISHED,RELATED -j ACCEPT
            iptables -A MOONVPN_RELAY_FWD -j RETURN
            MOONVPN_RELAY_SCRIPT
            chmod 700 /usr/local/sbin/moonvpn-relay-forward
            cat > /etc/systemd/system/moonvpn-relay-forward.service <<'MOONVPN_RELAY_UNIT'
            [Unit]
            Description=MoonVPN selective Relay forwarding
            After=network-online.target wg-quick@moonrelay.service
            Wants=network-online.target wg-quick@moonrelay.service

            [Service]
            Type=oneshot
            ExecStart=/usr/local/sbin/moonvpn-relay-forward
            RemainAfterExit=yes

            [Install]
            WantedBy=multi-user.target
            MOONVPN_RELAY_UNIT
            systemctl daemon-reload
            systemctl enable moonvpn-relay-forward.service
            systemctl restart moonvpn-relay-forward.service
            cat > /usr/local/sbin/moonvpn-relay-health <<'MOONVPN_RELAY_HEALTH'
            #!/bin/sh
            set -u
            exec 9>/run/moonvpn-relay-health.lock
            flock -n 9 || exit 0

            handshake_is_fresh() {
              ip link show moonrelay >/dev/null 2>&1 || return 1
              now=${'$'}(date +%s)
              wg show moonrelay latest-handshakes 2>/dev/null | awk -v now="${'$'}now" \
                '{ if (${'$'}2 > 0 && now - ${'$'}2 < 180) ok=1 } END { exit !ok }'
            }

            forwarding_is_complete() {
              [ "${'$'}(sysctl -n net.ipv4.ip_forward 2>/dev/null)" = "1" ] || return 1
              iptables -t nat -C PREROUTING -j MOONVPN_RELAY_NAT \
                >/dev/null 2>&1 || return 1
              iptables -C FORWARD -j MOONVPN_RELAY_FWD \
                >/dev/null 2>&1 || return 1
              $tcpHealthCheck >/dev/null 2>&1 || return 1
              $udpHealthCheck >/dev/null 2>&1 || return 1
              iptables -t nat -C POSTROUTING -o moonrelay -d $MAIN_TUNNEL_IP \
                -j MASQUERADE >/dev/null 2>&1 || return 1
            }

            if ! handshake_is_fresh; then
              logger -t moonvpn-relay-health \
                'WireGuard handshake became stale; starting controlled recovery.'
              systemctl restart wg-quick@moonrelay.service || true
              recovered=0
              for attempt in 1 2 3 4 5 6; do
                ping -c 1 -W 1 $MAIN_TUNNEL_IP >/dev/null 2>&1 || true
                if handshake_is_fresh; then recovered=1; break; fi
                sleep 5
              done
              if [ "${'$'}recovered" -ne 1 ]; then
                logger -p daemon.err -t moonvpn-relay-health \
                  'WireGuard recovery failed; the next timer run will retry.'
                exit 1
              fi
              systemctl restart moonvpn-relay-forward.service || exit 1
              logger -t moonvpn-relay-health 'WireGuard handshake recovered.'
            fi

            if ! forwarding_is_complete; then
              logger -t moonvpn-relay-health \
                'Relay forwarding rules are incomplete; rebuilding managed rules.'
              systemctl restart moonvpn-relay-forward.service || exit 1
              forwarding_is_complete || exit 1
            fi

            if ! (
${endpointCurlChecks(domain, httpsTargets, MAIN_TUNNEL_IP, maxTimeSeconds = 15).prependIndent("              ")}
            ); then
              logger -p daemon.warning -t moonvpn-relay-health \
                'Tunnel handshake is fresh, but a required HTTPS endpoint did not answer.'
              exit 1
            fi
            MOONVPN_RELAY_HEALTH
            chmod 700 /usr/local/sbin/moonvpn-relay-health
            cat > /etc/systemd/system/moonvpn-relay-health.service <<'MOONVPN_HEALTH_UNIT'
            [Unit]
            Description=MoonVPN Relay tunnel health and self-healing check
            After=network-online.target wg-quick@moonrelay.service moonvpn-relay-forward.service
            Wants=network-online.target wg-quick@moonrelay.service

            [Service]
            Type=oneshot
            ExecStart=/usr/local/sbin/moonvpn-relay-health
            TimeoutStartSec=55
            MOONVPN_HEALTH_UNIT
            cat > /etc/systemd/system/moonvpn-relay-health.timer <<'MOONVPN_HEALTH_TIMER'
            [Unit]
            Description=Run the MoonVPN Relay health check every minute

            [Timer]
            OnBootSec=90s
            OnUnitActiveSec=60s
            AccuracySec=10s
            Persistent=true
            Unit=moonvpn-relay-health.service

            [Install]
            WantedBy=timers.target
            MOONVPN_HEALTH_TIMER
            systemctl daemon-reload
            systemctl enable --now moonvpn-relay-health.timer
            systemctl start moonvpn-relay-health.service
            if command -v ufw >/dev/null 2>&1 && ufw status | grep -q '^Status: active'; then
              ufw allow $tunnelPort/udp comment 'MoonVPN Relay tunnel'
$ufwRules
            fi
        """.trimIndent()
    }

    private fun mainHealthMonitorCommand(): String = """
        set -eu
        cat > /usr/local/sbin/moonvpn-relay-health <<'MOONVPN_MAIN_HEALTH'
        #!/bin/sh
        set -u
        exec 9>/run/moonvpn-relay-health.lock
        flock -n 9 || exit 0

        handshake_is_fresh() {
          ip link show moonrelay >/dev/null 2>&1 || return 1
          now=${'$'}(date +%s)
          wg show moonrelay latest-handshakes 2>/dev/null | awk -v now="${'$'}now" \
            '{ if (${'$'}2 > 0 && now - ${'$'}2 < 180) ok=1 } END { exit !ok }'
        }

        handshake_is_fresh && exit 0
        logger -t moonvpn-relay-health \
          'WireGuard handshake became stale on Main; starting controlled recovery.'
        systemctl restart wg-quick@moonrelay.service || true
        for attempt in 1 2 3 4 5 6; do
          ping -c 1 -W 1 $RELAY_TUNNEL_IP >/dev/null 2>&1 || true
          if handshake_is_fresh; then
            logger -t moonvpn-relay-health 'Main WireGuard handshake recovered.'
            exit 0
          fi
          sleep 5
        done
        logger -p daemon.err -t moonvpn-relay-health \
          'Main WireGuard recovery failed; the next timer run will retry.'
        exit 1
        MOONVPN_MAIN_HEALTH
        chmod 700 /usr/local/sbin/moonvpn-relay-health
        cat > /etc/systemd/system/moonvpn-relay-health.service <<'MOONVPN_MAIN_HEALTH_UNIT'
        [Unit]
        Description=MoonVPN main-side Relay tunnel health and self-healing check
        After=network-online.target wg-quick@moonrelay.service
        Wants=network-online.target wg-quick@moonrelay.service

        [Service]
        Type=oneshot
        ExecStart=/usr/local/sbin/moonvpn-relay-health
        TimeoutStartSec=55
        MOONVPN_MAIN_HEALTH_UNIT
        cat > /etc/systemd/system/moonvpn-relay-health.timer <<'MOONVPN_MAIN_HEALTH_TIMER'
        [Unit]
        Description=Run the MoonVPN main-side Relay health check every minute

        [Timer]
        OnBootSec=90s
        OnUnitActiveSec=60s
        AccuracySec=10s
        Persistent=true
        Unit=moonvpn-relay-health.service

        [Install]
        WantedBy=timers.target
        MOONVPN_MAIN_HEALTH_TIMER
        systemctl daemon-reload
        systemctl enable --now moonvpn-relay-health.timer
        systemctl start moonvpn-relay-health.service
    """.trimIndent()

    private fun verificationTargets(
        domain: String,
        panelUrl: String,
        subscriptionUrl: String
    ): List<RelayHttpsEndpoint>? {
        val panel = RelayHttpsEndpointResolver.fromPanelUrl(panelUrl)
        val subscription = RelayHttpsEndpointResolver.fromSubscriptionUrl(
            subscriptionUrl, domain
        )
        if (subscriptionUrl.isNotBlank() && subscription == null) return null
        return listOfNotNull(panel, subscription).distinct()
    }

    private fun invalidSubscriptionResult() = RelayDnsResult(
        false,
        emptySet(),
        "The saved subscription URL must use HTTPS and the same Relay domain."
    )

    private fun endpointCurlChecks(
        domain: String,
        targets: List<RelayHttpsEndpoint>,
        address: String,
        insecure: Boolean = true,
        maxTimeSeconds: Int = 20
    ): String = targets.joinToString("\n") { target ->
        val flags = if (insecure) "-kfsS" else "-fsS"
        "curl $flags --max-time $maxTimeSeconds " +
            "--resolve $domain:${target.port}:$address ${target.publicUrl(domain)} >/dev/null"
    }

    private fun listenerChecks(targets: List<RelayHttpsEndpoint>): String =
        targets.map(RelayHttpsEndpoint::port).distinct().joinToString("\n") { port ->
            "ss -ltnH | awk '{print ${'$'}4}' | grep -Eq '(^|:|\\])$port${'$'}'"
        }

    private fun managedFirewallCleanupCommand(): String = """
        for moon_iptables in iptables-legacy iptables-nft iptables; do
          command -v "${'$'}moon_iptables" >/dev/null 2>&1 || continue
          while "${'$'}moon_iptables" -t nat -C PREROUTING -j MOONVPN_RELAY_NAT 2>/dev/null; do
            "${'$'}moon_iptables" -t nat -D PREROUTING -j MOONVPN_RELAY_NAT || break
          done
          while "${'$'}moon_iptables" -C FORWARD -j MOONVPN_RELAY_FWD 2>/dev/null; do
            "${'$'}moon_iptables" -D FORWARD -j MOONVPN_RELAY_FWD || break
          done
          "${'$'}moon_iptables" -t nat -F MOONVPN_RELAY_NAT 2>/dev/null || true
          "${'$'}moon_iptables" -t nat -X MOONVPN_RELAY_NAT 2>/dev/null || true
          "${'$'}moon_iptables" -F MOONVPN_RELAY_FWD 2>/dev/null || true
          "${'$'}moon_iptables" -X MOONVPN_RELAY_FWD 2>/dev/null || true
        done
    """.trimIndent()
    private data class PublicKeyPreparationResult(
        val publicKey: String?,
        val error: String
    )

    private companion object {
        val RELAY_TUNNEL_PORTS = listOf(51820, 443, 8443, 2053, 2087)
        const val MAIN_TUNNEL_ADDRESS = "10.77.0.1/30"
        const val RELAY_TUNNEL_ADDRESS = "10.77.0.2/30"
        const val MAIN_TUNNEL_IP = "10.77.0.1"
        const val RELAY_TUNNEL_IP = "10.77.0.2"
        val keyPattern = Regex("^[A-Za-z0-9+/]{42}[AEIMQUYcgkosw048]=$")
        val sshPublicKeyPattern = Regex(
            "^ssh-ed25519 [A-Za-z0-9+/]+={0,3} moonvpn-relay-tcp$"
        )
        val relayToMainPublicKeyPattern = Regex(
            "^ssh-ed25519 [A-Za-z0-9+/]+={0,3} moonvpn-relay-main-tcp$"
        )
        val hostPattern = Regex("^[A-Za-z0-9.-]+$")
        val usernamePattern = Regex("^[A-Za-z_][A-Za-z0-9_-]*$")
    }
}

internal fun relayTcpFallbackResult(
    selectedPort: Int,
    tcpPorts: Set<Int>,
    udpPorts: Set<Int>,
    successMessage: String
): RelayTunnelResult = RelayTunnelResult(
    success = tcpPorts.isNotEmpty(),
    listenPort = selectedPort,
    message = if (udpPorts.isEmpty()) {
        successMessage
    } else {
        "$successMessage TCP forwarding is ready. UDP-only ports " +
            "${udpPorts.sorted().joinToString()} are excluded from this SSH route; " +
            "the app will use the verified TCP configurations on Relay."
    },
    forwardedPorts = tcpPorts
)
