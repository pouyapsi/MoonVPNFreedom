package com.moonvpn.freedom.feature.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import com.moonvpn.freedom.MainActivity
import com.moonvpn.freedom.R
import com.moonvpn.freedom.data.network.VpnSocketProtection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.asCoroutineDispatcher
import java.util.concurrent.Executors

class MoonGateVpnService : VpnService() {
    private val dispatcher = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val lifecycleLock = Mutex()
    private var tun: ParcelFileDescriptor? = null
    @Volatile private var publishIdleOnDestroy = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            scope.launch {
                lifecycleLock.withLock {
                    shutdown()
                    publishIdleOnDestroy = true
                    if (stopSelfResult(startId)) {
                        leaveForeground()
                    } else {
                        // A newer START owns this service; its state replaces Stopping.
                        publishIdleOnDestroy = false
                    }
                }
            }
            return START_NOT_STICKY
        }
        val sessionId = intent?.getStringExtra(EXTRA_SESSION).orEmpty()
        val label = intent?.getStringExtra(EXTRA_LABEL).orEmpty().take(64)
        publishIdleOnDestroy = false
        startForeground(NOTIFICATION_ID, notification(label, false))
        scope.launch { lifecycleLock.withLock { start(sessionId, label, startId) } }
        return START_NOT_STICKY
    }

    private fun start(sessionId: String, label: String, startId: Int) {
        // A replacement start owns the service now; never expose a transient Idle state.
        shutdown()
        val candidate = VpnConfigHandoff.take(sessionId)
        if (candidate == null) {
            fail(sessionId, "VPN configuration expired; start the test again.", startId)
            return
        }
        InternalVpnController.update(VpnRuntimeState.Starting(sessionId, label))
        runCatching {
            VpnSocketProtection.install(::protect)
            XrayNativeBridge.installSocketProtection(::protect)
            tun = Builder().setSession("MoonGate — $label").setMtu(candidate.tuning.mtu)
                .addAddress("10.73.0.2", 30).addRoute("0.0.0.0", 0).addDnsServer("10.73.0.1")
                .addAddress("fd73:6d6f:6f6e::2", 126).addRoute("::", 0)
                .setBlocking(true).establish() ?: error("Android could not create the VPN interface.")
            val config = XrayTunConfigFactory.create(candidate, tun!!.fd)
            XrayNativeBridge.invoke(
                LibXrayContract.RUN_JSON_METHOD,
                org.json.JSONObject().put(LibXrayContract.CONFIG_JSON_KEY, config)
            )
            check(XrayNativeBridge.invoke("getXrayState").optBoolean("running")) {
                "Xray did not enter the running state."
            }
        }.onSuccess {
            InternalVpnController.update(VpnRuntimeState.Connected(sessionId, label))
            getSystemService(NotificationManager::class.java)
                .notify(NOTIFICATION_ID, notification(label, true))
        }.onFailure { error ->
            shutdown()
            fail(sessionId, error.message ?: "VPN startup failed.", startId)
        }
    }

    private fun fail(sessionId: String, message: String, startId: Int) {
        InternalVpnController.update(VpnRuntimeState.Failed(sessionId, message.take(300)))
        if (stopSelfResult(startId)) leaveForeground()
    }

    private fun leaveForeground() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    private fun shutdown() {
        XrayNativeBridge.stop()
        runCatching { tun?.close() }
        tun = null
        VpnSocketProtection.clear()
    }

    override fun onRevoke() {
        scope.launch {
            lifecycleLock.withLock {
                shutdown()
                publishIdleOnDestroy = true
                leaveForeground()
                stopSelf()
            }
        }
    }
    override fun onDestroy() {
        shutdown()
        scope.cancel()
        dispatcher.close()
        super.onDestroy()
        if (publishIdleOnDestroy) InternalVpnController.update(VpnRuntimeState.Idle)
    }

    private fun notification(label: String, connected: Boolean): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(NotificationChannel(
                CHANNEL_ID, "MoonGate VPN", NotificationManager.IMPORTANCE_LOW
            ))
        }
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1,
            Intent(this, MoonGateVpnService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(if (connected) "MoonGate VPN connected" else "MoonGate VPN starting")
            .setContentText(label.ifBlank { "Automatic configuration" })
            .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
            .addAction(0, "Disconnect", stop).build()
    }

    companion object {
        const val ACTION_START = "com.moonvpn.freedom.vpn.START"
        const val ACTION_STOP = "com.moonvpn.freedom.vpn.STOP"
        const val EXTRA_SESSION = "session"
        const val EXTRA_LABEL = "label"
        private const val CHANNEL_ID = "moongate_vpn"
        private const val NOTIFICATION_ID = 7301
    }
}
