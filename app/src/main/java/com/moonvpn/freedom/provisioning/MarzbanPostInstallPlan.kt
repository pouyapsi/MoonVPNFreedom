package com.moonvpn.freedom.provisioning

import java.net.IDN
import java.nio.charset.StandardCharsets
import java.security.SecureRandom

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

    fun validAdminUsername(value: String): Boolean =
        usernamePattern.matches(value.trim())

    fun normalizeAdminUsername(raw: String): String {
        val normalized = raw.trim()
            .lowercase()
            .replace(Regex("[^a-z0-9_]"), "_")
            .trim('_')
            .ifBlank { "admin" }
            .let { value ->
                if (value.firstOrNull()?.isLetter() == true) value else "admin_$value"
            }
            .take(32)
            .trimEnd('_')
            .ifBlank { "admin" }
        return when {
            normalized.length >= 6 -> normalized
            else -> ("${normalized}_admin").take(32).padEnd(6, '0')
        }
    }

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
                missing_packages=""
                command -v curl >/dev/null 2>&1 || missing_packages="${'$'}missing_packages curl"
                command -v socat >/dev/null 2>&1 || missing_packages="${'$'}missing_packages socat"
                command -v openssl >/dev/null 2>&1 || missing_packages="${'$'}missing_packages openssl"
                command -v nginx >/dev/null 2>&1 || missing_packages="${'$'}missing_packages nginx"
                if [ -n "${'$'}missing_packages" ]; then
                  apt-get -o Acquire::Retries=3 -o Acquire::http::Timeout=30 update
                  DEBIAN_FRONTEND=noninteractive apt-get \
                    -o Acquire::Retries=3 -o Acquire::http::Timeout=30 \
                    install -y ${'$'}missing_packages
                fi
                if [ ! -x /root/.acme.sh/acme.sh ]; then
                  curl -fsSL https://get.acme.sh | sh -s email="${'$'}acme_email"
                fi
                install -d -m 755 /var/www/moonvpn-acme
                install -d -m 755 /etc/nginx/sites-available /etc/nginx/sites-enabled
                {
                  printf '%s\n' 'server {'
                  printf '%s\n' '    listen 80;'
                  printf '    server_name %s;\n' "${'$'}domain"
                  printf '%s\n' '    location ^~ /.well-known/acme-challenge/ {'
                  printf '%s\n' '        root /var/www/moonvpn-acme;'
                  printf '%s\n' '    }'
                  printf '%s\n' '    location / { return 503; }'
                  printf '%s\n' '}'
                } > /etc/nginx/sites-available/moonvpn-marzban.conf
                ln -sfn /etc/nginx/sites-available/moonvpn-marzban.conf \
                  /etc/nginx/sites-enabled/moonvpn-marzban.conf
                rm -f /etc/nginx/sites-enabled/default
                nginx -t
                systemctl enable --now nginx
                systemctl reload nginx 2>/dev/null || systemctl restart nginx
                for attempt in ${'$'}(seq 1 20); do
                  ss -lnt | awk '{print ${'$'}4}' | grep -Eq '(^|:|\\])80${'$'}' && break
                  [ "${'$'}attempt" -lt 20 ] || {
                    echo 'Nginx HTTP listener did not become ready for ACME.' >&2
                    systemctl --no-pager status nginx >&2 || true
                    exit 44
                  }
                  systemctl restart nginx
                  sleep 1
                done
                install -d -m 700 /var/lib/marzban/certs
                cert_file="/var/lib/marzban/certs/${'$'}domain.cer"
                key_file="/var/lib/marzban/certs/${'$'}domain.cer.key"
                acme_fullchain="/root/.acme.sh/${'$'}{domain}_ecc/fullchain.cer"
                acme_key="/root/.acme.sh/${'$'}{domain}_ecc/${'$'}domain.key"
                if [ ! -s "${'$'}cert_file" ] || [ ! -s "${'$'}key_file" ] || \
                   ! openssl x509 -checkend 604800 -noout -in "${'$'}cert_file" >/dev/null 2>&1; then
                  if [ ! -s "${'$'}acme_fullchain" ] || [ ! -s "${'$'}acme_key" ] || \
                     ! openssl x509 -checkend 604800 -noout -in "${'$'}acme_fullchain" >/dev/null 2>&1; then
                    # acme.sh returns a non-zero "not changed" status when a previous
                    # mobile SSH session already issued the certificate. Accept that
                    # status only when a valid ACME certificate really exists.
                    set +e
                    /root/.acme.sh/acme.sh --issue --server letsencrypt --keylength ec-256 \
                      --webroot /var/www/moonvpn-acme -d "${'$'}domain"
                    issue_status=${'$'}?
                    set -e
                    if [ "${'$'}issue_status" -ne 0 ] && { \
                       [ ! -s "${'$'}acme_fullchain" ] || [ ! -s "${'$'}acme_key" ]; }; then
                      echo 'ACME certificate issuance failed and no reusable certificate exists.' >&2
                      exit "${'$'}issue_status"
                    fi
                  fi
                  test -s "${'$'}acme_fullchain" || { echo 'ACME full chain is missing.' >&2; exit 45; }
                  test -s "${'$'}acme_key" || { echo 'ACME private key is missing.' >&2; exit 46; }
                  /root/.acme.sh/acme.sh --install-cert --ecc -d "${'$'}domain" \
                    --fullchain-file "${'$'}cert_file" \
                    --key-file "${'$'}key_file" \
                    --reloadcmd "systemctl reload nginx 2>/dev/null || systemctl restart nginx"
                fi
                test -s "${'$'}cert_file" || { echo 'Installed Marzban certificate is missing.' >&2; exit 47; }
                test -s "${'$'}key_file" || { echo 'Installed Marzban private key is missing.' >&2; exit 48; }
                openssl x509 -checkend 604800 -noout -in "${'$'}cert_file" >/dev/null 2>&1 || {
                  echo 'Installed Marzban certificate is expired or expires within seven days.' >&2
                  exit 49
                }
                chmod 600 "${'$'}key_file"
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
                curl -fsS --max-time 15 --resolve "${'$'}domain:443:127.0.0.1" \
                  "https://${'$'}domain/dashboard/" >/dev/null
            """.trimIndent()
        )
    }

    fun generateCredentials(random: SecureRandom = SecureRandom()): PanelAdminCredentials {
        val bytes = ByteArray(18).also(random::nextBytes)
        val suffix = Base64Compat.encode(bytes, urlSafe = true, padding = false)
            .replace(Regex("[^A-Za-z0-9_]"), "_")
        return PanelAdminCredentials(
            username = "moon_${suffix.take(10)}",
            password = suffix + "_Aa9!"
        )
    }

    private fun encode(value: String): String =
        Base64Compat.encode(value.toByteArray(StandardCharsets.UTF_8))

    private fun decode(encoded: String): String =
        "${'$'}(printf '%s' '$encoded' | base64 -d)"
}
