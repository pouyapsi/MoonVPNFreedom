package com.moonvpn.freedom.feature.vpn

import libXray.DialerController
import libXray.LibXray
import org.json.JSONObject

/** Narrow, versioned boundary around libXray. Raw subscriptions are never logged. */
object XrayNativeBridge {
    private var activeController: DialerController? = null

    fun invoke(method: String, payload: JSONObject = JSONObject()): JSONObject {
        val request = JSONObject()
            .put("apiVersion", LibXrayContract.API_VERSION)
            .put("method", method)
            .put("payload", payload)
        val response = JSONObject(LibXray.invoke(request.toString()))
        check(response.optBoolean("success")) {
            response.optString("error").take(300).ifBlank { "Xray operation failed." }
        }
        return response.optJSONObject("data") ?: JSONObject()
    }

    fun installSocketProtection(protect: (Int) -> Boolean) {
        val controller = object : DialerController {
            override fun protectFd(fd: Long): Boolean = protect(fd.toInt())
        }
        activeController = controller
        LibXray.registerDialerController(controller)
        LibXray.registerListenerController(controller)
        LibXray.setDNS(controller, "1.1.1.1:53")
    }

    fun stop() {
        runCatching { invoke("stopXray") }
        runCatching { LibXray.resetDNS() }
    }
}
