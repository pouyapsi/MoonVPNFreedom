package com.moonvpn.freedom.data.auth

data class AuthResponse(
    val token: String,
    val userId: String,
    val email: String,
    val username: String,
    val plan: String,
    val expiresAt: Long?,
    val permanent: Boolean,
    val message: String
)

data class AuthSession(
    val token: String,
    val userId: String,
    val email: String,
    val username: String
)

sealed interface AuthResult {
    data class Success(val response: AuthResponse) : AuthResult
    data class Failed(val message: String) : AuthResult
}
