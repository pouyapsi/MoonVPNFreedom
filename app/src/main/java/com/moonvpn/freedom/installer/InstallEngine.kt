package com.moonvpn.freedom.installer

class InstallEngine {

    suspend fun startInstallation(

        panel: PanelType

    ): List<InstallStep> {

        return listOf(

            InstallStep.CONNECTING,

            InstallStep.CHECK_OS,

            InstallStep.UPDATE_SYSTEM,

            InstallStep.INSTALL_DOCKER,

            InstallStep.INSTALL_PANEL,

            InstallStep.CREATE_INBOUND,

            InstallStep.OPTIMIZE_NETWORK,

            InstallStep.TEST_CONFIGURATION,

            InstallStep.FINISHED

        )
    }

}