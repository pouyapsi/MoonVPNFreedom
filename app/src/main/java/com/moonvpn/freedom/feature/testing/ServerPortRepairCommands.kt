package com.moonvpn.freedom.feature.testing

/** Numeric arguments only; avoids multiline interpolation inside shell heredocs. */
internal object ServerPortRepairCommands {
    fun create(rules: List<Pair<Int, String>>): String {
        require(rules.isNotEmpty())
        require(rules.all { it.first in 1..65535 && it.second in setOf("tcp", "udp") })
        val arguments = rules.distinct().joinToString(" ") { "'${it.first}|${it.second}'" }
        return """
            set -eu
            backend=none
            if command -v ufw >/dev/null && ufw status | grep -q '^Status: active'; then
              backend=ufw
            elif command -v firewall-cmd >/dev/null && firewall-cmd --state >/dev/null 2>&1; then
              backend=firewalld
            elif command -v iptables >/dev/null; then
              backend=iptables
            fi
            [ "${'$'}backend" != none ] || { echo 'No supported OS firewall backend found.' >&2; exit 1; }
            for rule in $arguments; do
              port=${'$'}{rule%|*}; proto=${'$'}{rule#*|}
              case "${'$'}backend" in
                ufw) ufw allow "${'$'}port/${'$'}proto" >/dev/null ;;
                firewalld)
                  firewall-cmd --add-port="${'$'}port/${'$'}proto" >/dev/null
                  firewall-cmd --permanent --add-port="${'$'}port/${'$'}proto" >/dev/null ;;
                iptables)
                  iptables -C INPUT -p "${'$'}proto" --dport "${'$'}port" -j ACCEPT 2>/dev/null ||
                    iptables -I INPUT -p "${'$'}proto" --dport "${'$'}port" -j ACCEPT
                  iptables -C INPUT -p "${'$'}proto" --dport "${'$'}port" -j ACCEPT ;;
              esac
              echo "MOON_PORT_OPENED=${'$'}port/${'$'}proto"
            done
            echo MOON_PORT_REPAIR_COMPLETE
        """.trimIndent()
    }
}
