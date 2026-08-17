package com.moonvpn.freedom.security

object DeveloperPlusAccess {
    const val isAvailable: Boolean = false

    fun grant(): Nothing {
        error("Developer Plus access is not available in release builds.")
    }
}
