package com.moonvpn.freedom.feature.server

import com.moonvpn.freedom.installer.panels.threexui.ThreeXUiProvisioningPython

internal object ThreeXUiSettingsScripts {
    // Reuse the tested panel API helpers, leaving the install entry point unchanged.
    val python: String get() {
        val entryPoint = "\nspecs = requested_specs()\n"
        check(entryPoint in ThreeXUiProvisioningPython.script) { "3x-ui helper entry point changed." }
        return ThreeXUiProvisioningPython.script.substringBefore(entryPoint) +
            "\n" + ThreeXUiSettingsTransactionPython.script
    }

    fun apply(domain: String, mainAddress: String, spec: String, relay: Boolean): String {
        fun quote(value: String): String {
            require('\n' !in value && '\r' !in value) { "Invalid multiline settings value." }
            return "'" + value.replace("'", "'\"'\"'") + "'"
        }
        val specLines = spec.lineSequence().joinToString(" ") { quote(it) }
        return """
            set -euo pipefail
            test -x /usr/local/x-ui/x-ui; test -s /etc/x-ui/x-ui.db
            test -s /etc/x-ui/install-result.env
            exec 9>/var/lock/moongate-3x-settings.lock
            flock -n 9 || { echo 'MOON_SETTINGS_ERROR=Another settings update is running.' >&2; exit 1; }
            set +u; . /etc/x-ui/install-result.env; set -u
            systemctl is-active --quiet x-ui
            test -n "${'$'}{XUI_API_TOKEN:-}"; test -n "${'$'}{XUI_PANEL_PORT:-}"
            test -n "${'$'}{XUI_WEB_BASE_PATH:-}"
            web_path="${'$'}{XUI_WEB_BASE_PATH#/}"; web_path="${'$'}{web_path%/}"
            cert=${'$'}(/usr/local/x-ui/x-ui setting -getCert true | awk -F': ' '/cert:/{print ${'$'}2}' | tr -d '[:space:]')
            key=${'$'}(/usr/local/x-ui/x-ui setting -getCert true | awk -F': ' '/key:/{print ${'$'}2}' | tr -d '[:space:]')
            test -s "${'$'}cert"; test -s "${'$'}key"
            openssl x509 -in "${'$'}cert" -noout -checkhost ${quote(domain)} >/dev/null 2>&1 || {
              echo 'MOON_SETTINGS_ERROR=The installed certificate does not cover this domain. Configure its certificate before changing the domain; no inbounds were changed.' >&2
              exit 1
            }
            export MOON_XUI_BASE="https://127.0.0.1:${'$'}XUI_PANEL_PORT/${'$'}web_path"
            export MOON_XUI_TOKEN="${'$'}XUI_API_TOKEN"
            export MOON_XUI_DOMAIN=${quote(domain)}
            export MOON_XUI_MAIN_ADDRESS=${quote(mainAddress)}
            export MOON_XUI_RELAY_ENABLED='${if (relay) "1" else "0"}'
            export MOON_XUI_CERT="${'$'}cert" MOON_XUI_KEY="${'$'}key"
            export MOON_XUI_SPEC64=${'$'}(printf '%s\n' $specLines | base64 -w0)
            python3 - <<'PY_SETTINGS'
${python.prependIndent("            ")}
            PY_SETTINGS
        """.trimIndent()
    }
}
