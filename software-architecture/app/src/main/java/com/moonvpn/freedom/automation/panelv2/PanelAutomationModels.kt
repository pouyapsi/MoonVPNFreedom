package com.moonvpn.freedom.automation.panelv2

import com.moonvpn.freedom.installer.PanelType

enum class AutomationLevel {
    AUTOMATIC,
    GUIDED,
    DISCOVERY_ONLY
}

data class PanelAutomationProfile(
    val panel: PanelType,
    val displayName: String,
    val officialProject: String,
    val automationLevel: AutomationLevel,
    val supportedOperatingSystems: Set<String>,
    val backupPaths: List<String>,
    val installCommand: String?,
    val verifyCommand: String,
    val restartCommand: String,
    val apiDiscoveryCommand: String,
    val requiredInputs: Set<String>,
    val notes: List<String>
)

data class PanelPreflightResult(
    val success: Boolean,
    val operatingSystem: String,
    val architecture: String,
    val freeDiskKiB: Long,
    val memoryKiB: Long,
    val message: String
)

data class PanelAutomationResult(
    val success: Boolean,
    val message: String,
    val details: String = "",
    val backupArchive: String? = null
)
