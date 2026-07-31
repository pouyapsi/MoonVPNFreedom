package com.moonvpn.freedom.installer

object PanelInstallerRegistry {
    private val adapters: Map<PanelType, PanelInstallerAdapter> =
        listOf(
            MarzbanInstallerAdapter(),
            PasarGuardInstallerAdapter(),
            MarzneshinInstallerAdapter(),
            HiddifyInstallerAdapter(),
            ThreeXUiInstallerAdapter(),
            ScriptPanelInstallerAdapter(PanelSpecs.remnawave),
            ScriptPanelInstallerAdapter(PanelSpecs.alirezaXUi)
        )
            .associateBy(PanelInstallerAdapter::panel)

    fun adapterFor(panel: PanelType): PanelInstallerAdapter? =
        adapters[panel]
}

private object PanelSpecs {
    val remnawave = ScriptPanelSpec(
        panel = PanelType.REMNAWAVE,
        slug = "remnawave",
        backupPaths = listOf("/opt/remnawave"),
        installCommand = """
            command -v docker >/dev/null || curl -fsSL https://get.docker.com | sh
            install -d -m 700 /opt/remnawave
            cd /opt/remnawave
            curl -fsSLo docker-compose.yml \
              https://raw.githubusercontent.com/remnawave/backend/refs/heads/main/docker-compose-prod.yml
            curl -fsSLo .env \
              https://raw.githubusercontent.com/remnawave/backend/refs/heads/main/.env.sample
            sed -i "s/^JWT_AUTH_SECRET=.*/JWT_AUTH_SECRET=${'$'}(openssl rand -hex 64)/" .env
            sed -i "s/^JWT_API_TOKENS_SECRET=.*/JWT_API_TOKENS_SECRET=${'$'}(openssl rand -hex 64)/" .env
            sed -i "s/^METRICS_PASS=.*/METRICS_PASS=${'$'}(openssl rand -hex 64)/" .env
            sed -i "s/^WEBHOOK_SECRET_HEADER=.*/WEBHOOK_SECRET_HEADER=${'$'}(openssl rand -hex 64)/" .env
            db_pass=${'$'}(openssl rand -hex 24)
            sed -i "s/^POSTGRES_PASSWORD=.*/POSTGRES_PASSWORD=${'$'}db_pass/" .env
            sed -i "s|^\(DATABASE_URL=\"postgresql://postgres:\)[^@]*\(@.*\)|\1${'$'}db_pass\2|" .env
            sed -i "s/^FRONT_END_DOMAIN=.*/FRONT_END_DOMAIN={{DOMAIN}}/" .env
            sed -i "s|^SUB_PUBLIC_DOMAIN=.*|SUB_PUBLIC_DOMAIN={{DOMAIN}}/api/sub|" .env
            chmod 600 .env
            docker compose up -d
        """.trimIndent(),
        verifyCommand = """
            test -f /opt/remnawave/docker-compose.yml
            test -f /opt/remnawave/.env
            cd /opt/remnawave
            test -n "$(docker compose ps -q remnawave)"
            docker compose ps --status running | grep -q remnawave
        """.trimIndent(),
        restartCommand = "cd /opt/remnawave && docker compose up -d || true"
    )

    val alirezaXUi = ScriptPanelSpec(
        panel = PanelType.ALIREZA_X_UI,
        slug = "alireza-x-ui",
        backupPaths = listOf("/etc/x-ui", "/usr/local/x-ui"),
        installCommand = """
            curl -fsSL https://raw.githubusercontent.com/alireza0/x-ui/master/install.sh \
              -o /tmp/alireza-x-ui-install.sh
            chmod 700 /tmp/alireza-x-ui-install.sh
            bash /tmp/alireza-x-ui-install.sh
            rm -f /tmp/alireza-x-ui-install.sh
        """.trimIndent(),
        verifyCommand = """
            command -v x-ui >/dev/null
            test -d /usr/local/x-ui
            systemctl is-active --quiet x-ui
        """.trimIndent(),
        restartCommand = "systemctl restart x-ui 2>/dev/null || true"
    )
}
