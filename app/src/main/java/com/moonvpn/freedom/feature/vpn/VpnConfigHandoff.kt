package com.moonvpn.freedom.feature.vpn

import java.util.concurrent.ConcurrentHashMap

/** In-memory handoff prevents proxy credentials from being placed in Intents or logs. */
internal object VpnConfigHandoff {
    private val pending = ConcurrentHashMap<String, XrayCandidate>()
    fun put(sessionId: String, candidate: XrayCandidate) { pending[sessionId] = candidate }
    fun take(sessionId: String): XrayCandidate? = pending.remove(sessionId)
    fun remove(sessionId: String) { pending.remove(sessionId) }
}
