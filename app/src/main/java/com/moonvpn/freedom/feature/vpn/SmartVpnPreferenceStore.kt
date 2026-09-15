package com.moonvpn.freedom.feature.vpn

import android.content.Context

internal data class PreferredVpnProfile(
    val candidateId: String,
    val tuningId: String
)

internal class SmartVpnPreferenceStore(context: Context) {
    private val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    fun load(subscriptionId: String): PreferredVpnProfile? {
        val candidateId = preferences.getString("$subscriptionId.candidate", null).orEmpty()
        val tuningId = preferences.getString("$subscriptionId.tuning", null).orEmpty()
        return if (candidateId.isBlank() || tuningId.isBlank()) null
        else PreferredVpnProfile(candidateId, tuningId)
    }

    fun save(
        subscriptionId: String,
        importedCandidates: List<XrayCandidate>,
        selected: XrayCandidate
    ) {
        val original = importedCandidates.firstOrNull {
            it.outboundTag == selected.outboundTag && it.xrayJson == selected.xrayJson
        } ?: return
        preferences.edit()
            .putString("$subscriptionId.candidate", original.id)
            .putString("$subscriptionId.tuning", selected.tuning.id)
            .apply()
    }

    private companion object {
        const val PREFERENCES = "smart_vpn_preferences"
    }
}
