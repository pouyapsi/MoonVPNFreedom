package com.moonvpn.freedom.data.auth

import java.security.MessageDigest

object LocalPlusAdminAccount {
    private const val Email = "pashaie.pouya@gmail.com"
    private const val Username = "pouyapsi"
    private const val PasswordSha256 =
        "d269c194baad7844866d042d1ef1b3a7cb3a9a3403e553aed3a7cd5412eea2ea"

    fun login(identifier: String, password: String): AuthResult.Success? {
        val normalizedIdentifier = identifier.trim()
        val knownIdentifier = normalizedIdentifier.equals(Email, ignoreCase = true) ||
            normalizedIdentifier.equals(Username, ignoreCase = true)
        if (!knownIdentifier || sha256(password) != PasswordSha256) return null
        return AuthResult.Success(
            AuthResponse(
                token = "local-plus-admin-$Username",
                userId = "local-plus-admin-$Username",
                email = Email,
                username = Username,
                plan = "plus",
                expiresAt = null,
                permanent = true,
                message = "Local Plus administrator account"
            )
        )
    }

    private fun sha256(value: String): String {
        val bytes = MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
