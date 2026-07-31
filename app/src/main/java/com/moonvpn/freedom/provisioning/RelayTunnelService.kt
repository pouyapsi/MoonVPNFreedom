package com.moonvpn.freedom.provisioning

import com.moonvpn.freedom.data.network.SshCommandExecutor
import com.moonvpn.freedom.data.server.ServerConnectionInfo

data class RelayTunnelResult(
    val success: Boolean,
    val listenPort: Int?,
    val message: String
)

class RelayTunnelService(
    private val executor: SshCommandExecutor = SshCommandExecutor()
) {
    suspend fun configure(
        main: ServerConnectionInfo,
        relay: ServerConnectionInfo
    ): RelayTunnelResult {
        require(main.host.matches(hostPattern) && relay.host.matches(hostPattern)) {
            "Server addresses contain unsupported characters."
        }
        val listenPort = SecurePortAllocator.allocate(1, emptySet()).single()
        val mainKey = prepareAndReadPublicKey(main)
            ?: return RelayTunnelResult(false, null, "Could not create main-server WireGuard key.")
        val relayKey = prepareAndReadPublicKey(relay)
            ?: return RelayTunnelResult(false, null, "Could not create Relay WireGuard key.")
        if (!keyPattern.matches(mainKey) || !keyPattern.matches(relayKey)) {
            return RelayTunnelResult(false, null, "WireGuard public-key validation failed.")
        }

        val mainResult = executor.executeDetailed(
            main,
            configCommand(
                address = "10.77.0.1/30",
                peerKey = relayKey,
                endpoint = "${relay.host}:$listenPort",
                allowedIp = "10.77.0.2/32",
                listenPort = listenPort
            ),
            timeoutSeconds = 180
        )
        if (!mainResult.success) {
            return RelayTunnelResult(false, null, mainResult.error ?: mainResult.stderr)
        }
        val relayResult = executor.executeDetailed(
            relay,
            configCommand(
                address = "10.77.0.2/30",
                peerKey = mainKey,
                endpoint = "${main.host}:$listenPort",
                allowedIp = "10.77.0.1/32",
                listenPort = listenPort
            ),
            timeoutSeconds = 180
        )
        if (!relayResult.success) {
            return RelayTunnelResult(false, null, relayResult.error ?: relayResult.stderr)
        }
        val test = executor.executeDetailed(
            main,
            "ping -c 3 -W 3 10.77.0.2 >/dev/null && wg show moonrelay",
            timeoutSeconds = 30
        )
        return RelayTunnelResult(
            test.success,
            listenPort,
            test.error ?: test.stderr.ifBlank {
                if (test.success) "Relay WireGuard tunnel verified." else "Relay tunnel test failed."
            }
        )
    }

    private suspend fun prepareAndReadPublicKey(server: ServerConnectionInfo): String? {
        val result = executor.executeDetailed(
            server,
            """
                set -eu
                command -v wg >/dev/null || {
                  apt-get update
                  DEBIAN_FRONTEND=noninteractive apt-get install -y wireguard-tools
                }
                install -d -m 700 /etc/wireguard
                if [ ! -s /etc/wireguard/moonrelay.key ]; then
                  umask 077
                  wg genkey > /etc/wireguard/moonrelay.key
                fi
                wg pubkey < /etc/wireguard/moonrelay.key
            """.trimIndent(),
            timeoutSeconds = 180
        )
        return result.stdout.lineSequence().map(String::trim).lastOrNull(keyPattern::matches)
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
        if [ -f /etc/wireguard/moonrelay.conf ]; then
          cp -a /etc/wireguard/moonrelay.conf \
            /etc/wireguard/moonrelay.conf.moonvpn-backup
        fi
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
        PersistentKeepalive = 25
        EOF
        chmod 600 /etc/wireguard/moonrelay.conf
        systemctl enable wg-quick@moonrelay
        systemctl restart wg-quick@moonrelay
    """.trimIndent()

    private companion object {
        val keyPattern = Regex("^[A-Za-z0-9+/]{42}[AEIMQUYcgkosw048]=$")
        val hostPattern = Regex("^[A-Za-z0-9.-]+$")
    }
}
