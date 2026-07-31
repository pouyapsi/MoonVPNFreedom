package com.moonvpn.freedom.provisioning

import java.net.IDN
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.Base64

data class PanelAdminCredentials(
    val username: String,
    val password: String
)

data class MarzbanPostInstallPlan(
    val domain: String,
    val email: String,
    val credentials: PanelAdminCredentials,
    val dnsCheckCommand: String,
    val issueCertificateCommand: String,
    val importAdminCommand: String,
    val verifyCommand: String
)

/**
 * Builds commands from validated/base64-encoded values so user input is never
 * interpolated as executable shell syntax.
 */
object MarzbanPostInstallPlanFactory {
    private val domainPattern =
        Regex("^(?=.{1,253}$)(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,63}$")
    private val emailPattern =
        Regex("^[A-Za-z0-9.!#$%&'*+/=?^_`{|}~-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,63}$")
    private val usernamePattern = Regex("^[A-Za-z0-9_]{6,32}$")

    fun create(
        rawDomain: String,
        email: String,
        credentials: PanelAdminCredentials = generateCredentials()
    ): MarzbanPostInstallPlan {
        val domain = IDN.toASCII(rawDomain.trim().lowercase())
        require(domainPattern.matches(domain)) { "A valid public domain is required." }
        require(emailPattern.matches(email.trim())) { "A valid ACME email is required." }
        require(usernamePattern.matches(credentials.username)) {
            "Admin username must contain 6-32 letters, numbers, or underscores."
        }
        require(credentials.password.length >= 20) {
            "Admin password must contain at least 20 characters."
        }

        val domain64 = encode(domain)
        val email64 = encode(email.trim())
        val username64 = encode(credentials.username)
        val password64 = encode(credentials.password)

        return MarzbanPostInstallPlan(
            domain = domain,
            email = email.trim(),
            credentials = credentials,
            dnsCheckCommand = """
                set -eu
                domain=${decode(domain64)}
                expected_ip=${'$'}(curl -4fsS --max-time 10 https://api.ipify.org)
                resolved_ips=${'$'}(getent ahostsv4 "${'$'}domain" | awk '{print ${'$'}1}' | sort -u)
                printf '%s\n' "${'$'}resolved_ips" | grep -Fx "${'$'}expected_ip" >/dev/null
            """.trimIndent(),
            issueCertificateCommand = """
                set -eu
                domain=${decode(domain64)}
                acme_email=${decode(email64)}
                apt-get update
                DEBIAN_FRONTEND=noninteractive apt-get install -y curl socat
                if [ ! -x /root/.acme.sh/acme.sh ]; then
                  curl -fsSL https://get.acme.sh | sh -s email="${'$'}acme_email"
                fi
                install -d -m 700 /var/lib/marzban/certs
                /root/.acme.sh/acme.sh --issue --standalone -d "${'$'}domain"
                /root/.acme.sh/acme.sh --install-cert -d "${'$'}domain" \
                  --fullchain-file "/var/lib/marzban/certs/${'$'}domain.cer" \
                  --key-file "/var/lib/marzban/certs/${'$'}domain.cer.key" \
                  --reloadcmd "marzban restart"
                chmod 600 "/var/lib/marzban/certs/${'$'}domain.cer.key"
                sed -i '/^UVICORN_SSL_CERTFILE=/d;/^UVICORN_SSL_KEYFILE=/d' /opt/marzban/.env
                printf 'UVICORN_SSL_CERTFILE=/var/lib/marzban/certs/%s.cer\n' "${'$'}domain" >> /opt/marzban/.env
                printf 'UVICORN_SSL_KEYFILE=/var/lib/marzban/certs/%s.cer.key\n' "${'$'}domain" >> /opt/marzban/.env
                marzban restart
            """.trimIndent(),
            importAdminCommand = """
                set -eu
                admin_user=${decode(username64)}
                admin_pass=${decode(password64)}
                env_file=/opt/marzban/.env
                cleanup() {
                  sed -i '/^SUDO_USERNAME=/d;/^SUDO_PASSWORD=/d' "${'$'}env_file"
                }
                trap cleanup EXIT HUP INT TERM
                cleanup
                printf 'SUDO_USERNAME=%s\nSUDO_PASSWORD=%s\n' "${'$'}admin_user" "${'$'}admin_pass" >> "${'$'}env_file"
                marzban cli admin import-from-env -y
            """.trimIndent(),
            verifyCommand = """
                set -eu
                domain=${decode(domain64)}
                test -s "/var/lib/marzban/certs/${'$'}domain.cer"
                test -s "/var/lib/marzban/certs/${'$'}domain.cer.key"
                marzban status
                curl -fsS --max-time 15 "https://${'$'}domain:8000/api/system" >/dev/null
            """.trimIndent()
        )
    }

    fun generateCredentials(random: SecureRandom = SecureRandom()): PanelAdminCredentials {
        val bytes = ByteArray(18).also(random::nextBytes)
        val suffix = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        return PanelAdminCredentials(
            username = "moon_${suffix.take(10)}",
            password = suffix + "_Aa9!"
        )
    }

    private fun encode(value: String): String =
        Base64.getEncoder().encodeToString(value.toByteArray(StandardCharsets.UTF_8))

    private fun decode(encoded: String): String =
        "${'$'}(printf '%s' '$encoded' | base64 -d)"
}

