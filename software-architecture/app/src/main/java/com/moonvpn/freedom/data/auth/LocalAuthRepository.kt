package com.moonvpn.freedom.data.auth

import android.content.Context
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Device-local sign-in for protecting access to saved server details.
 * Plus entitlement is checked separately and cannot be granted here.
 */
object LocalAuthRepository {
    private const val PREFERENCES = "moonvpn_local_account"
    private const val KEY_EMAIL = "email"
    private const val KEY_SALT = "salt"
    private const val KEY_PASSWORD_HASH = "password_hash"
    private const val KEY_ALGORITHM = "algorithm"
    private const val KEY_SIGNED_IN = "signed_in"
    private const val ITERATIONS = 180_000
    private const val KEY_LENGTH_BITS = 256

    private var context: Context? = null

    fun initialize(context: Context) {
        this.context = context.applicationContext
    }

    fun hasAccount(): Boolean = preferences().contains(KEY_PASSWORD_HASH)

    fun isSignedIn(): Boolean =
        hasAccount() && preferences().getBoolean(KEY_SIGNED_IN, false)

    fun register(email: String, password: CharArray): Result<Unit> = runCatching {
        val normalizedEmail = normalizeEmail(email)
        require(isValidEmail(normalizedEmail)) { "Enter a valid email address." }
        require(isValidPassword(password)) {
            "Use at least 10 characters with uppercase, lowercase and a number."
        }

        val algorithm = preferredAlgorithm()
        val salt = ByteArray(16).also(SecureRandom()::nextBytes)
        val passwordHash = derive(password, salt, algorithm)
        preferences().edit()
            .putString(KEY_EMAIL, normalizedEmail)
            .putString(KEY_SALT, salt.encode())
            .putString(KEY_PASSWORD_HASH, passwordHash.encode())
            .putString(KEY_ALGORITHM, algorithm)
            .putBoolean(KEY_SIGNED_IN, true)
            .apply()
    }.also { password.fill('\u0000') }

    fun signIn(email: String, password: CharArray): Result<Unit> = runCatching {
        require(hasAccount()) { "Create a local account first." }
        val preferences = preferences()
        val expectedEmail = preferences.getString(KEY_EMAIL, null)
            ?: error("The local account is incomplete.")
        require(normalizeEmail(email) == expectedEmail) { "Email or password is incorrect." }

        val salt = preferences.getString(KEY_SALT, null)?.decode()
            ?: error("The local account is incomplete.")
        val expectedHash = preferences.getString(KEY_PASSWORD_HASH, null)?.decode()
            ?: error("The local account is incomplete.")
        val algorithm = preferences.getString(KEY_ALGORITHM, null)
            ?: error("The local account is incomplete.")
        val actualHash = derive(password, salt, algorithm)
        require(MessageDigest.isEqual(expectedHash, actualHash)) {
            "Email or password is incorrect."
        }
        preferences.edit().putBoolean(KEY_SIGNED_IN, true).apply()
    }.also { password.fill('\u0000') }

    fun signOut() {
        preferences().edit().putBoolean(KEY_SIGNED_IN, false).apply()
    }

    private fun preferences() = requireNotNull(context) {
        "LocalAuthRepository is not initialized."
    }.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    private fun normalizeEmail(value: String): String =
        value.trim().lowercase(Locale.ROOT)

    private fun isValidEmail(value: String): Boolean =
        value.matches(Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$"))

    private fun isValidPassword(value: CharArray): Boolean =
        value.size >= 10 && value.any(Char::isUpperCase) &&
            value.any(Char::isLowerCase) && value.any(Char::isDigit)

    private fun preferredAlgorithm(): String =
        runCatching {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            "PBKDF2WithHmacSHA256"
        }.getOrElse { "PBKDF2WithHmacSHA1" }

    private fun derive(password: CharArray, salt: ByteArray, algorithm: String): ByteArray {
        val specification = PBEKeySpec(password, salt, ITERATIONS, KEY_LENGTH_BITS)
        return try {
            SecretKeyFactory.getInstance(algorithm).generateSecret(specification).encoded
        } finally {
            specification.clearPassword()
        }
    }

    private fun ByteArray.encode(): String = Base64.encodeToString(this, Base64.NO_WRAP)
    private fun String.decode(): ByteArray = Base64.decode(this, Base64.NO_WRAP)
}
