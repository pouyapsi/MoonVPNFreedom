package com.moonvpn.freedom.provisioning

import android.util.Base64
import com.moonvpn.freedom.data.network.SshCommandExecutor
import com.moonvpn.freedom.data.server.ServerConnectionInfo

data class DomainSslResult(val success: Boolean, val certificate: String?, val message: String)

class DomainSslService(
    private val executor: SshCommandExecutor = SshCommandExecutor()
) {
    suspend fun issue(server: ServerConnectionInfo): DomainSslResult {
        val plan = MarzbanPostInstallPlanFactory.create(
            server.domain.orEmpty(),
            server.email.orEmpty()
        )
        val result = executor.executeDetailed(
            server,
            """
                ${plan.dnsCheckCommand}
                domain=${'$'}(printf '%s' '${Base64.encodeToString(
                    plan.domain.toByteArray(), Base64.NO_WRAP)}' | base64 -d)
                email=${'$'}(printf '%s' '${Base64.encodeToString(
                    plan.email.toByteArray(), Base64.NO_WRAP)}' | base64 -d)
                apt-get update
                DEBIAN_FRONTEND=noninteractive apt-get install -y curl socat
                test -x /root/.acme.sh/acme.sh ||
                  curl -fsSL https://get.acme.sh | sh -s email="${'$'}email"
                install -d -m 700 /var/lib/moonvpn/certs
                /root/.acme.sh/acme.sh --issue --standalone -d "${'$'}domain"
                /root/.acme.sh/acme.sh --install-cert -d "${'$'}domain" \
                  --fullchain-file "/var/lib/moonvpn/certs/${'$'}domain.fullchain.pem" \
                  --key-file "/var/lib/moonvpn/certs/${'$'}domain.key"
                chmod 600 "/var/lib/moonvpn/certs/${'$'}domain.key"
            """.trimIndent(),
            timeoutSeconds = 600
        )
        val certificate = "/var/lib/moonvpn/certs/${plan.domain}.fullchain.pem"
        return DomainSslResult(
            result.success, certificate.takeIf { result.success },
            result.error ?: result.stderr.ifBlank { "DNS and SSL were verified." }
        )
    }
}
