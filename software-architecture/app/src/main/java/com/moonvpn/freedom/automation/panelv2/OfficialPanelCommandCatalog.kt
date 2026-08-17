package com.moonvpn.freedom.automation.panelv2

import com.moonvpn.freedom.installer.PanelType

/**
 * Official command catalog separated from the existing installers.
 *
 * A profile being present here does not mean its API adapter is production
 * complete. AUTOMATIC is used only when the upstream installer documents a
 * non-interactive path. GUIDED profiles require version/API verification.
 */
object OfficialPanelCommandCatalog {
    private val profiles = listOf(
        PanelAutomationProfile(
            panel = PanelType.MARZBAN,
            displayName = "Marzban",
            officialProject = "https://github.com/Gozargah/Marzban",
            automationLevel = AutomationLevel.GUIDED,
            supportedOperatingSystems = setOf("ubuntu", "debian"),
            backupPaths = listOf("/opt/marzban", "/var/lib/marzban"),
            installCommand = """
                curl -fsSL https://github.com/Gozargah/Marzban-scripts/raw/master/marzban.sh \
                  -o /tmp/moon-marzban.sh
                chmod 700 /tmp/moon-marzban.sh
                bash /tmp/moon-marzban.sh @ install
                rm -f /tmp/moon-marzban.sh
            """.trimIndent(),
            verifyCommand = """
                command -v marzban >/dev/null
                test -f /opt/marzban/.env
                test -d /var/lib/marzban
                marzban status
            """.trimIndent(),
            restartCommand = "marzban restart",
            apiDiscoveryCommand = """
                for url in \
                  http://127.0.0.1:8000/openapi.json \
                  http://127.0.0.1:8000/docs \
                  http://127.0.0.1:8000/redoc; do
                  curl -fsS --max-time 5 "${'$'}url" && exit 0 || true
                done
                exit 1
            """.trimIndent(),
            requiredInputs = setOf("domain", "panelUsername", "panelPassword"),
            notes = listOf(
                "Enable and inspect the API schema of the installed version before provisioning.",
                "Back up both /opt/marzban and /var/lib/marzban."
            )
        ),
        PanelAutomationProfile(
            panel = PanelType.MARZNESHIN,
            displayName = "Marzneshin",
            officialProject = "https://github.com/marzneshin/Marzneshin",
            automationLevel = AutomationLevel.GUIDED,
            supportedOperatingSystems = setOf("ubuntu", "debian"),
            backupPaths = listOf(
                "/etc/opt/marzneshin",
                "/var/lib/marzneshin",
                "/var/lib/marznode"
            ),
            installCommand = """
                curl -fsSL https://github.com/marzneshin/Marzneshin/raw/master/script.sh \
                  -o /tmp/moon-marzneshin.sh
                chmod 700 /tmp/moon-marzneshin.sh
                bash /tmp/moon-marzneshin.sh install
                rm -f /tmp/moon-marzneshin.sh
            """.trimIndent(),
            verifyCommand = """
                test -f /etc/opt/marzneshin/.env
                cd /etc/opt/marzneshin
                docker compose ps --status running
            """.trimIndent(),
            restartCommand = "cd /etc/opt/marzneshin && docker compose restart",
            apiDiscoveryCommand = """
                for port in 8000 8200; do
                  curl -fsS --max-time 5 "http://127.0.0.1:${'$'}port/openapi.json" && exit 0 || true
                done
                exit 1
            """.trimIndent(),
            requiredInputs = setOf("domain", "panelUsername", "panelPassword"),
            notes = listOf(
                "Marznode health must be verified separately from the dashboard.",
                "Provision only protocols exposed by the live API schema."
            )
        ),
        PanelAutomationProfile(
            panel = PanelType.THREE_X_UI,
            displayName = "Sanaei 3x-ui",
            officialProject = "https://github.com/MHSanaei/3x-ui",
            automationLevel = AutomationLevel.AUTOMATIC,
            supportedOperatingSystems = setOf(
                "ubuntu", "debian", "armbian", "fedora",
                "centos", "rhel", "almalinux", "rocky", "arch", "alpine"
            ),
            backupPaths = listOf(
                "/etc/x-ui",
                "/usr/local/x-ui",
                "/etc/default/x-ui",
                "/etc/systemd/system/x-ui.service"
            ),
            installCommand = """
                curl -fsSL https://raw.githubusercontent.com/MHSanaei/3x-ui/master/install.sh \
                  -o /tmp/moon-3x-ui.sh
                chmod 700 /tmp/moon-3x-ui.sh
                XUI_NONINTERACTIVE=1 bash /tmp/moon-3x-ui.sh
                rm -f /tmp/moon-3x-ui.sh
                test -s /etc/x-ui/install-result.env
            """.trimIndent(),
            verifyCommand = """
                test -x /usr/local/x-ui/x-ui
                test -s /etc/x-ui/x-ui.db
                systemctl is-active --quiet x-ui
                x-ui status
            """.trimIndent(),
            restartCommand = "systemctl restart x-ui",
            apiDiscoveryCommand = """
                . /etc/x-ui/install-result.env
                base="http://127.0.0.1:${'$'}XUI_PANEL_PORT/${'$'}XUI_WEB_BASE_PATH"
                for path in panel/api/openapi.json openapi.json swagger/index.html; do
                  curl -fsS --max-time 5 "${'$'}base/${'$'}path" && exit 0 || true
                done
                exit 1
            """.trimIndent(),
            requiredInputs = setOf("domain"),
            notes = listOf(
                "Read generated credentials from /etc/x-ui/install-result.env.",
                "Use the live Swagger/OpenAPI contract for inbound and client payloads."
            )
        ),
        PanelAutomationProfile(
            panel = PanelType.HIDDIFY,
            displayName = "Hiddify Manager",
            officialProject = "https://hiddify.com/manager/",
            automationLevel = AutomationLevel.GUIDED,
            supportedOperatingSystems = setOf("ubuntu"),
            backupPaths = listOf("/opt/hiddify-manager", "/opt/hiddify-config"),
            installCommand = "bash <(curl -fsSL https://i.hiddify.com/docker/latest)",
            verifyCommand = """
                docker ps --format '{{.Names}} {{.Status}}' | grep -i hiddify
            """.trimIndent(),
            restartCommand = """
                if [ -x /opt/hiddify-manager/hiddify-panel ]; then
                  /opt/hiddify-manager/hiddify-panel apply
                else
                  docker ps --format '{{.Names}}' | grep -i hiddify | xargs -r docker restart
                fi
            """.trimIndent(),
            apiDiscoveryCommand = """
                find /opt -maxdepth 4 -type f \( -iname '*openapi*.json' -o -iname '*swagger*.json' \) \
                  -print 2>/dev/null | head -20
            """.trimIndent(),
            requiredInputs = setOf("domain", "apiKey"),
            notes = listOf(
                "Hiddify recommends a dedicated Ubuntu host.",
                "Use Hiddify-API-Key and the v2 API only after setup is finalized."
            )
        ),
        PanelAutomationProfile(
            panel = PanelType.REMNAWAVE,
            displayName = "Remnawave",
            officialProject = "https://docs.rw/",
            automationLevel = AutomationLevel.GUIDED,
            supportedOperatingSystems = setOf("ubuntu", "debian"),
            backupPaths = listOf("/opt/remnawave"),
            installCommand = """
                install -d -m 700 /opt/remnawave
                cd /opt/remnawave
                curl -fsSL -o docker-compose.yml \
                  https://raw.githubusercontent.com/remnawave/backend/refs/heads/main/docker-compose-prod.yml
                curl -fsSL -o .env \
                  https://raw.githubusercontent.com/remnawave/backend/refs/heads/main/.env.sample
                sed -i "s/^APP_SECRET=.*/APP_SECRET=${'$'}(openssl rand -hex 64)/" .env
                sed -i "s/^METRICS_PASS=.*/METRICS_PASS=${'$'}(openssl rand -hex 64)/" .env
                sed -i "s/^WEBHOOK_SECRET_HEADER=.*/WEBHOOK_SECRET_HEADER=${'$'}(openssl rand -hex 64)/" .env
                chmod 600 .env
                echo 'MOON_INPUT_REQUIRED=Complete all required .env domains and credentials before docker compose up.'
            """.trimIndent(),
            verifyCommand = """
                test -s /opt/remnawave/.env
                test -s /opt/remnawave/docker-compose.yml
                cd /opt/remnawave
                docker compose config -q
                docker compose ps --status running
            """.trimIndent(),
            restartCommand = """
                cd /opt/remnawave
                docker compose down
                docker compose up -d
            """.trimIndent(),
            apiDiscoveryCommand = """
                cd /opt/remnawave
                docker compose ps
                grep -RniE 'openapi|swagger|api' docker-compose.yml .env | head -50 || true
            """.trimIndent(),
            requiredInputs = setOf(
                "panelDomain",
                "subscriptionDomain",
                "databasePassword",
                "jwtSecrets"
            ),
            notes = listOf(
                "The generated .env must be completed before containers are started.",
                "Environment changes require container recreation, not only restart."
            )
        ),
        PanelAutomationProfile(
            panel = PanelType.ALIREZA_X_UI,
            displayName = "Alireza x-ui",
            officialProject = "https://github.com/alireza0/x-ui",
            automationLevel = AutomationLevel.GUIDED,
            supportedOperatingSystems = setOf(
                "ubuntu", "debian", "centos", "almalinux",
                "rocky", "fedora", "arch"
            ),
            backupPaths = listOf("/etc/x-ui", "/usr/local/x-ui"),
            installCommand = """
                curl -fsSL https://raw.githubusercontent.com/alireza0/x-ui/master/install.sh \
                  -o /tmp/moon-alireza-x-ui.sh
                chmod 700 /tmp/moon-alireza-x-ui.sh
                bash /tmp/moon-alireza-x-ui.sh
                rm -f /tmp/moon-alireza-x-ui.sh
            """.trimIndent(),
            verifyCommand = """
                command -v x-ui >/dev/null
                test -s /etc/x-ui/x-ui.db
                test -x /usr/local/x-ui/x-ui
                systemctl is-active --quiet x-ui
                x-ui status
            """.trimIndent(),
            restartCommand = "systemctl restart x-ui",
            apiDiscoveryCommand = """
                x-ui settings 2>/dev/null || true
                find /usr/local/x-ui -maxdepth 3 -type f \
                  \( -iname '*openapi*.json' -o -iname '*swagger*.json' \) -print
            """.trimIndent(),
            requiredInputs = setOf("domain", "panelUsername", "panelPassword"),
            notes = listOf(
                "The upstream installer can prompt; run it only with a controlled TTY strategy.",
                "Pin and test a release before production automation."
            )
        )
    ).associateBy(PanelAutomationProfile::panel)

    fun profileFor(panel: PanelType): PanelAutomationProfile? = profiles[panel]

    fun all(): List<PanelAutomationProfile> = profiles.values.toList()
}
