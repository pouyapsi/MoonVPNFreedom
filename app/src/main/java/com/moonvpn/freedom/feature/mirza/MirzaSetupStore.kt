package com.moonvpn.freedom.feature.mirza

import android.content.Context
import com.moonvpn.freedom.data.security.SecurePreferenceBlob
import org.json.JSONObject

internal class MirzaSetupStore(context: Context) {
    private val storage = SecurePreferenceBlob(context, PREFERENCES, KEY_ALIAS)

    fun load(): MirzaSetup? = storage.read()?.let(MirzaSetupCodec::decode)
    fun save(value: MirzaSetup) = storage.write(MirzaSetupCodec.encode(value))
    fun clear() = storage.clear()

    private companion object {
        const val PREFERENCES = "mirza_setup_secure"
        const val KEY_ALIAS = "moongate_mirza_setup_v1"
    }
}

internal object MirzaSetupCodec {
    fun encode(value: MirzaSetup): String = JSONObject()
        .put("host", value.host.trim()).put("port", value.port.trim())
        .put("password", value.password).put("domain", value.domain.trim().lowercase())
        .put("token", value.token.trim()).put("admin", value.adminId.trim()).toString()

    fun decode(raw: String): MirzaSetup? = runCatching {
        val value = JSONObject(raw)
        MirzaSetup(
            value.optString("host").take(64), value.optString("port", "22").take(5),
            value.optString("password").take(512), value.optString("domain").take(253),
            value.optString("token").take(64), value.optString("admin").take(16)
        )
    }.getOrNull()
}
