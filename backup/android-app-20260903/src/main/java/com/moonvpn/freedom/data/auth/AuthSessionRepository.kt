package com.moonvpn.freedom.data.auth

import android.content.Context
import com.moonvpn.freedom.data.license.LicenseRepository

object AuthSessionRepository {
    private var context: Context? = null
    private var session: AuthSession? = null

    fun initialize(applicationContext: Context) {
        context = applicationContext.applicationContext
        val preferences = context!!.getSharedPreferences("account_session", Context.MODE_PRIVATE)
        val token = preferences.getString("token", null).orEmpty()
        val userId = preferences.getString("user_id", null).orEmpty()
        val email = preferences.getString("email", null).orEmpty()
        val username = preferences.getString("username", null).orEmpty()
        session = if (token.isNotBlank() && userId.isNotBlank()) {
            AuthSession(token, userId, email, username)
        } else {
            null
        }
        if (session != null) {
            when (preferences.getString("plan", null)?.lowercase()) {
                "plus" -> LicenseRepository.activatePlus(
                    licenseId = userId,
                    expiresAt = preferences.getLong("expires_at", Long.MIN_VALUE)
                        .takeUnless { it == Long.MIN_VALUE }
                )
                "free" -> LicenseRepository.setFree(forceDowngrade = true)
            }
        }
    }

    fun save(response: AuthResponse) {
        session = AuthSession(
            token = response.token,
            userId = response.userId,
            email = response.email,
            username = response.username
        )
        context?.getSharedPreferences("account_session", Context.MODE_PRIVATE)
            ?.edit()
            ?.putString("token", response.token)
            ?.putString("user_id", response.userId)
            ?.putString("email", response.email)
            ?.putString("username", response.username)
            ?.putString("plan", response.plan.lowercase())
            ?.putBoolean("permanent", response.permanent)
            ?.apply {
                if (response.expiresAt == null) remove("expires_at")
                else putLong("expires_at", response.expiresAt)
            }
            ?.apply()

        if (response.plan.equals("plus", ignoreCase = true)) {
            LicenseRepository.activatePlus(response.userId, response.expiresAt)
        } else {
            LicenseRepository.setFree(forceDowngrade = true)
        }
    }

    fun current(): AuthSession? = session

    fun authorizationHeader(): String? = session?.token?.let { "Bearer $it" }

    fun clear() {
        session = null
        context?.getSharedPreferences("account_session", Context.MODE_PRIVATE)
            ?.edit()
            ?.clear()
            ?.apply()
        LicenseRepository.setFree(forceDowngrade = true)
    }
}
