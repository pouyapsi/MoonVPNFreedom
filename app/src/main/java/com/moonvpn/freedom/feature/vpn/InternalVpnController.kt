package com.moonvpn.freedom.feature.vpn

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import java.util.UUID

object InternalVpnController {
    private val mutableState = MutableStateFlow<VpnRuntimeState>(VpnRuntimeState.Idle)
    val state = mutableState.asStateFlow()

    fun start(context: Context, candidate: XrayCandidate): String {
        val sessionId = UUID.randomUUID().toString()
        VpnConfigHandoff.put(sessionId, candidate)
        mutableState.value = VpnRuntimeState.Starting(sessionId, candidate.label)
        val intent = Intent(context, MoonGateVpnService::class.java)
            .setAction(MoonGateVpnService.ACTION_START)
            .putExtra(MoonGateVpnService.EXTRA_SESSION, sessionId)
            .putExtra(MoonGateVpnService.EXTRA_LABEL, candidate.label)
        runCatching { ContextCompat.startForegroundService(context, intent) }
            .onFailure {
                VpnConfigHandoff.remove(sessionId)
                mutableState.value = VpnRuntimeState.Failed(
                    sessionId, it.message ?: "Android could not start the VPN service."
                )
            }
            .getOrThrow()
        return sessionId
    }

    fun stop(context: Context) {
        if (state.value is VpnRuntimeState.Idle || state.value is VpnRuntimeState.Stopping) return
        mutableState.value = VpnRuntimeState.Stopping
        context.startService(Intent(context, MoonGateVpnService::class.java)
            .setAction(MoonGateVpnService.ACTION_STOP))
    }

    suspend fun awaitConnected(sessionId: String, timeoutMs: Long = 20_000) {
        val final = withTimeout(timeoutMs) {
            state.first { value ->
                value is VpnRuntimeState.Connected && value.sessionId == sessionId ||
                    value is VpnRuntimeState.Failed && value.sessionId == sessionId
            }
        }
        if (final is VpnRuntimeState.Failed) error(final.message)
    }

    suspend fun awaitIdle(timeoutMs: Long = 10_000) {
        withTimeout(timeoutMs) { state.first { it is VpnRuntimeState.Idle } }
    }

    internal fun update(value: VpnRuntimeState) { mutableState.value = value }
}
