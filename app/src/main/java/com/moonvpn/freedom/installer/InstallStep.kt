package com.moonvpn.freedom.installer

enum class InstallStep {

    CONNECTING,

    CHECK_OS,

    UPDATE_SYSTEM,

    INSTALL_DOCKER,

    INSTALL_PANEL,

    CREATE_INBOUND,

    OPTIMIZE_NETWORK,

    TEST_CONFIGURATION,

    FINISHED
}