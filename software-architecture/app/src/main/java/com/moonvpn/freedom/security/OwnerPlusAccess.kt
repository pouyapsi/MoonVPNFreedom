package com.moonvpn.freedom.security

import com.moonvpn.freedom.BuildConfig
import java.security.MessageDigest

object OwnerPlusAccess {
    const val LICENSE_ID = "owner-local-plus"
    const val DURATION_MILLIS = 30L * 24L * 60L * 60L * 1000L

    fun matches(value: String): Boolean {
        if (!BuildConfig.DEBUG || !value.matches(Regex("\\d{24}"))) return false
        val expected = BuildConfig.OWNER_PLUS_CODE_SHA256
        if (expected.length != 64) return false
        return MessageDigest.isEqual(
            sha256(value).toByteArray(Charsets.US_ASCII),
            expected.toByteArray(Charsets.US_ASCII)
        )
    }

    internal fun sha256(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
}
