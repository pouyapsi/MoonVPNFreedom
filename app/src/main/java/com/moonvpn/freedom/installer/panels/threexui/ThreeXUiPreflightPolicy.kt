package com.moonvpn.freedom.installer.panels.threexui

object ThreeXUiPreflightPolicy {
    const val MIN_MEMORY_KIB = 450_000L
    const val MIN_DISK_KIB = 1_500_000L
    private val supported = setOf("ubuntu", "debian", "armbian", "almalinux", "rocky", "fedora")

    fun validate(
        os: String,
        memoryKiB: Long,
        diskKiB: Long,
        existingXUi: Boolean,
        ownedByMoonVpn: Boolean = false
    ): String? = when {
        os.lowercase() !in supported -> "3x-ui is not supported on this server operating system."
        memoryKiB < MIN_MEMORY_KIB -> "3x-ui requires at least 512 MB RAM."
        diskKiB < MIN_DISK_KIB -> "3x-ui requires at least 1.5 GB free disk space."
        existingXUi && !ownedByMoonVpn ->
            "An x-ui based panel is already installed; it must be migrated or removed first."
        else -> null
    }
}
