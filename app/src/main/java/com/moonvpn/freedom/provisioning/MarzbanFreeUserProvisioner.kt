package com.moonvpn.freedom.provisioning

import com.moonvpn.freedom.data.network.SshCommandExecutor
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import org.json.JSONArray
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.net.IDN
import android.util.Base64

data class MarzbanProvisionedUser(
    val username: String,
    val expiresAtUnixSeconds: Long,
    val subscriptionUrl: String
)

/**
 * Creates a time-limited Marzban user through Marzban's local authenticated API.
 * The panel credentials travel through SSH stdin and are never interpolated into
 * the remote command. A null data_limit means unlimited traffic.
 */
class MarzbanFreeUserProvisioner(
    private val executor: SshCommandExecutor = SshCommandExecutor()
) {
    suspend fun create(
        server: ServerConnectionInfo,
        request: FreeProvisioningRequest
    ): MarzbanProvisionedUser {
        val validated = FreePlanPolicy.validate(request)
        require(Regex("^[A-Za-z0-9_]{3,32}$").matches(validated.username)) {
            "Username must contain 3-32 letters, numbers, or underscores."
        }
        val protocol = validated.protocol.trim().lowercase()
        require(Regex("^[a-z][a-z0-9_-]{1,20}$").matches(protocol)) {
            "Unsupported protocol name."
        }
        val panelUsername = requireNotNull(server.panelUsername?.takeIf(String::isNotBlank)) {
            "Panel username is required."
        }
        val panelPassword = requireNotNull(server.panelPassword?.takeIf(String::isNotBlank)) {
            "Panel password is required."
        }
        val domain = IDN.toASCII(
            requireNotNull(server.domain?.trim()?.lowercase()?.takeIf(String::isNotBlank)) {
                "A public domain is required for reliable Host Settings."
            }
        )
        require(
            Regex("^(?=.{1,253}$)(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,63}$")
                .matches(domain)
        ) { "A valid public domain is required." }

        val payload = JSONObject()
            .put("username", validated.username)
            .put("status", "active")
            .put("expire", validated.expiresAtEpochSeconds)
            .put("data_limit", JSONObject.NULL)
            .put("data_limit_reset_strategy", "no_reset")
            .put("proxies", JSONObject().put(protocol, JSONObject()))
            .put(
                "inbounds",
                JSONObject().put(protocol, JSONArray(validated.inboundTags.toList()))
            )
            .put("note", "Moon VPN free plan — 7 days, unlimited IPs")

        val payload64 = Base64.encodeToString(
            payload.toString().toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP
        )
        val command = """
            set -eu
            IFS= read -r panel_username
            IFS= read -r panel_password
            token=${'$'}(
              curl -fsS --max-time 15 \
                --data-urlencode "username=${'$'}panel_username" \
                --data-urlencode "password=${'$'}panel_password" \
                http://127.0.0.1:8000/api/admin/token |
              jq -er '.access_token'
            )
            IFS= read -r public_domain
            hosts=${'$'}(
              curl -fsS --max-time 15 \
                -H "Authorization: Bearer ${'$'}token" \
                http://127.0.0.1:8000/api/hosts
            )
            corrected_hosts=${'$'}(
              printf '%s' "${'$'}hosts" |
                jq -c --arg domain "${'$'}public_domain" \
                  'with_entries(.value |= map(.address = ${'$'}domain))'
            )
            curl -fsS --max-time 20 \
              -X PUT \
              -H "Authorization: Bearer ${'$'}token" \
              -H "Content-Type: application/json" \
              --data-binary "${'$'}corrected_hosts" \
              http://127.0.0.1:8000/api/hosts >/dev/null
            payload=${'$'}(printf '%s' '$payload64' | base64 -d)
            response=${'$'}(
              curl -fsS --max-time 20 \
                -H "Authorization: Bearer ${'$'}token" \
                -H "Content-Type: application/json" \
                --data-binary "${'$'}payload" \
                http://127.0.0.1:8000/api/user
            )
            printf 'MOON_RESULT=%s\n' \
              "${'$'}(printf '%s' "${'$'}response" | base64 -w0)"
        """.trimIndent()

        val result = executor.executeDetailedAsRoot(
            server = server,
            command = command,
            timeoutSeconds = 45,
            standardInput = "$panelUsername\n$panelPassword\n$domain\n"
        )
        check(result.success) {
            result.error ?: result.stderr.ifBlank { "Marzban user creation failed." }
        }
        val encodedResponse = result.stdout.lineSequence()
            .firstOrNull { it.startsWith("MOON_RESULT=") }
            ?.substringAfter('=')
            ?: error("Marzban returned no user result.")
        val response = JSONObject(
            String(Base64.decode(encodedResponse, Base64.DEFAULT), StandardCharsets.UTF_8)
        )
        check(response.optLong("expire") == validated.expiresAtEpochSeconds) {
            "Marzban returned an unexpected expiration."
        }
        val links = response.optJSONArray("links") ?: JSONArray()
        check(links.length() > 0) { "Marzban generated no connection links." }
        check((0 until links.length()).all { links.getString(it).contains(domain) }) {
            "Generated links do not use the verified public domain."
        }
        val rawSubscriptionUrl = response.getString("subscription_url")
        val subscriptionUrl =
            if (rawSubscriptionUrl.startsWith("/")) {
                "https://$domain$rawSubscriptionUrl"
            } else {
                rawSubscriptionUrl
            }
        return MarzbanProvisionedUser(
            username = response.getString("username"),
            expiresAtUnixSeconds = response.getLong("expire"),
            subscriptionUrl = subscriptionUrl
        )
    }
}
