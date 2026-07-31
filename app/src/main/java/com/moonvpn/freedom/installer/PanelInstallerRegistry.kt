package com.moonvpn.freedom.installer

object PanelInstallerRegistry {
    private val adapters: Map<PanelType, PanelInstallerAdapter> =
        listOf(
            MarzbanInstallerAdapter(),
            PasarGuardInstallerAdapter(),
            MarzneshinInstallerAdapter(),
            HiddifyInstallerAdapter(),
            ThreeXUiInstallerAdapter(),
            RemnawaveInstallerAdapter(),
            ScriptPanelInstallerAdapter(PanelSpecs.alirezaXUi)
        )
            .associateBy(PanelInstallerAdapter::panel)

    fun adapterFor(panel: PanelType): PanelInstallerAdapter? =
        adapters[panel]
}

private object PanelSpecs {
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
