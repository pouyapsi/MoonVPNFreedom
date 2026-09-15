package com.moonvpn.freedom.feature.mirza

import android.content.Context
import com.moonvpn.freedom.data.license.LicenseRepository
import com.moonvpn.freedom.data.network.SshCommandExecutor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

class MirzaInstallerService(context: Context) {
    private val assets = context.applicationContext.assets
    private val ssh = SshCommandExecutor()

    suspend fun execute(action: String, setup: MirzaSetup): MirzaResult = withContext(Dispatchers.IO) {
        if (!LicenseRepository.isPlus()) return@withContext MirzaResult("failed", "PLUS_REQUIRED")
        MirzaValidation.error(setup)?.let { return@withContext MirzaResult("failed", it) }
        require(action in listOf("preflight", "start", "status"))
        val modules = JSONObject()
        listOf("common", "preflight", "verify", "vendor", "job", "entry").forEach { name ->
            modules.put(name, assets.open("mirza/$name.py").bufferedReader().use { it.readText() })
        }
        val request = JSONObject().put("action", action).put("modules", modules).put("data", JSONObject()
            .put("token", setup.token.trim()).put("admin", setup.adminId.trim())
            .put("domain", setup.domain.trim().lowercase()))
        // Secrets and scripts travel only through the SSH channel input, not its command string.
        val response = ssh.executeDetailed(setup.connection(), bootstrap, 180, request.toString())
        val json = response.stdout.lineSequence().lastOrNull { it.startsWith("MOON_MIRZA_RESULT=") }
            ?.substringAfter('=')
        if (!response.success || json == null) return@withContext MirzaResult("failed", "SSH_OR_RUNTIME")
        val result = JSONObject(json)
        val state = result.optString("state")
        if (state !in listOf("ready", "running", "complete", "failed")) {
            return@withContext MirzaResult("failed", "REMOTE_CHECK_FAILED")
        }
        MirzaResult(state, result.optString("code"), result.optString("stage"), result.optString("bot"))
    }

    private val bootstrap = "python3 -c '" + """
import sys, json, types
sys.dont_write_bytecode = True
payload = json.load(sys.stdin)
for name in ("common", "preflight", "verify", "vendor", "job", "entry"):
    module = types.ModuleType(name)
    sys.modules[name] = module
    exec(compile(payload["modules"][name], name + ".py", "exec"), module.__dict__)
sys.modules["entry"].main(payload)
""".trimIndent() + "'"
}
