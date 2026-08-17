package com.moonvpn.freedom.network

object InstallationScript {
    fun buildInstallCommand(domain: String, email: String, isPlus: Boolean): String {
        val baseCommand = """
            bash -c "$(curl -fsSL https://raw.githubusercontent.com/vaxilu/x-ui/master/install.sh)" <<EOF
            y
            admin
            admin
            54321
            EOF
        """.trimIndent()

        val sslCommand = if (domain.isNotBlank() && email.isNotBlank()) {
            """
            apt-get update && apt-get install -y socat curl
            curl https://get.acme.sh | sh -s email=$email
            ~/.acme.sh/acme.sh --set-default-ca --server letsencrypt
            ~/.acme.sh/acme.sh --issue -d $domain --standalone
            ~/.acme.sh/acme.sh --install-cert -d $domain --key-file /etc/x-ui/server.key --fullchain-file /etc/x-ui/server.crt
            """.trimIndent()
        } else ""

        return "$baseCommand\n$sslCommand"
    }
}