package com.moonvpn.freedom.data.network

import java.net.HttpURLConnection
import java.util.Timer
import java.util.TimerTask

/** HttpURLConnection has no write timeout; closing it bounds a stalled upload too. */
internal object VpnProbeDeadline {
    private val timer = Timer("moon-vpn-probe-deadline", true)
    fun arm(connection: HttpURLConnection): TimerTask = object : TimerTask() {
        override fun run() { connection.disconnect() }
    }.also { timer.schedule(it, 50_000) }
}
