package com.moonvpn.freedom.installer

import android.content.Context
import com.moonvpn.freedom.provisioning.InboundChoice
import com.moonvpn.freedom.provisioning.TunnelProtocol
import org.json.JSONArray
import org.json.JSONObject

enum class InstallationResumePhase {
    BACKUP,
    INSTALL,
    MIGRATE,
    VERIFY
}

data class InstallationCheckpoint(
    val panel: PanelType,
    val phase: InstallationResumePhase,
    val backupPath: String?,
    val panelUrl: String?,
    val inbounds: List<InboundChoice>
)

object InstallationCheckpointRepository {
    private var context: Context? = null
    private var checkpoint: InstallationCheckpoint? = null

    fun initialize(value: Context) {
        context = value.applicationContext
        checkpoint = load()
    }

    fun current(): InstallationCheckpoint? = checkpoint

    /**
     * A resumable installation belongs to one panel only.  Keeping this check in
     * the checkpoint repository prevents a failed Marzban run, for example,
     * from changing the 3x-ui install screen into a misleading "continue" flow.
     */
    fun currentFor(panel: PanelType?): InstallationCheckpoint? =
        checkpoint?.takeIf { panel != null && it.panel == panel }

    fun discardIfOwnedByDifferentPanel(panel: PanelType?): Boolean {
        val saved = checkpoint ?: return false
        if (panel == null || saved.panel == panel) return false
        clear()
        return true
    }

    fun save(value: InstallationCheckpoint) {
        checkpoint = value
        preferences()?.edit()?.putString(KEY, value.toJson().toString())?.apply()
    }

    fun clear() {
        checkpoint = null
        preferences()?.edit()?.remove(KEY)?.apply()
    }

    private fun preferences() = context?.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    private fun load(): InstallationCheckpoint? = runCatching {
        val raw = preferences()?.getString(KEY, null) ?: return null
        JSONObject(raw).toCheckpoint()
    }.getOrNull()

    private fun InstallationCheckpoint.toJson() = JSONObject()
        .put("panel", panel.name)
        .put("phase", phase.name)
        .put("backupPath", backupPath)
        .put("panelUrl", panelUrl)
        .put("inbounds", JSONArray().apply {
            inbounds.forEach { choice ->
                put(JSONObject().put("protocol", choice.protocol.name).put("port", choice.port))
            }
        })

    private fun JSONObject.toCheckpoint(): InstallationCheckpoint {
        val choices = optJSONArray("inbounds") ?: JSONArray()
        return InstallationCheckpoint(
            panel = PanelType.valueOf(getString("panel")),
            phase = InstallationResumePhase.valueOf(getString("phase")),
            backupPath = optString("backupPath").takeIf(String::isNotBlank),
            panelUrl = optString("panelUrl").takeIf(String::isNotBlank),
            inbounds = buildList {
                for (index in 0 until choices.length()) {
                    val item = choices.getJSONObject(index)
                    add(InboundChoice(
                        TunnelProtocol.valueOf(item.getString("protocol")),
                        item.getInt("port")
                    ))
                }
            }
        )
    }

    private const val PREFERENCES = "moonvpn_installation_checkpoint"
    private const val KEY = "active"
}
