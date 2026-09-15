package com.moonvpn.freedom.installer.panels.hiddify

object HiddifyPreflightPolicy {
    const val REQUIRED_OS = "ubuntu"
    const val REQUIRED_VERSION = "22.04"
    const val MIN_MEMORY_KIB = 900_000L
    const val MIN_DISK_KIB = 9_000_000L

    fun validate(
        os: String,
        version: String,
        memoryKiB: Long,
        diskKiB: Long,
        conflictingServices: Boolean,
        existingHiddify: Boolean = false,
        ownedByMoonVpn: Boolean = false
    ): String? = when {
        os.lowercase() != REQUIRED_OS || version != REQUIRED_VERSION ->
            "Hiddify requires a clean Ubuntu 22.04 server."
        memoryKiB < MIN_MEMORY_KIB -> "Hiddify requires at least 1 GB RAM."
        diskKiB < MIN_DISK_KIB -> "Hiddify requires at least 10 GB disk space."
        existingHiddify && !ownedByMoonVpn ->
            "An unmanaged Hiddify installation already exists; it must be migrated or explicitly removed first."
        conflictingServices ->
            "Hiddify requires a dedicated clean server; another panel or web service is active."
        else -> null
    }
}
