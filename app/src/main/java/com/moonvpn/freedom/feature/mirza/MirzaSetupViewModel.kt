package com.moonvpn.freedom.feature.mirza

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.moonvpn.freedom.data.security.UserIdentityStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MirzaSetupViewModel : ViewModel() {
    private var store: MirzaSetupStore? = null
    private var identityStore: UserIdentityStore? = null
    var setup by mutableStateOf(MirzaSetup())
        private set
    var result by mutableStateOf<MirzaResult?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var confirmed by mutableStateOf(false)

    fun initialize(context: Context) {
        if (store != null) return
        store = MirzaSetupStore(context.applicationContext)
        identityStore = UserIdentityStore(context.applicationContext)
        val savedSetup = store?.load()
        if (!savedSetup?.adminId.isNullOrBlank()) {
            identityStore?.save(telegramUserId = savedSetup?.adminId.orEmpty())
        }
        val savedIdentity = identityStore?.load()
        setup = savedSetup?.withAdminSuggestion(savedIdentity?.telegramUserId.orEmpty())
            ?: MirzaSetup(adminId = savedIdentity?.telegramUserId.orEmpty())
    }

    fun edit(value: MirzaSetup) {
        if (busy) return
        setup = value
        result = null
        confirmed = false
    }

    fun execute(context: Context, action: String) {
        if (busy || (action == "start" && !confirmed)) return
        initialize(context)
        store?.save(setup)
        identityStore?.save(telegramUserId = setup.adminId)
        val service = MirzaInstallerService(context)
        viewModelScope.launch {
            busy = true
            try {
                result = service.execute(action, setup)
                while (result?.state == "running") {
                    delay(5000)
                    result = service.execute("status", setup)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                result = MirzaResult("failed", "SSH_OR_RUNTIME")
            } finally {
                busy = false
            }
        }
    }

    fun clearSaved() {
        if (busy) return
        store?.clear()
        setup = MirzaSetup(adminId = identityStore?.load()?.telegramUserId.orEmpty())
        result = null
        confirmed = false
    }

    override fun onCleared() {
        setup = MirzaSetup()
        super.onCleared()
    }
}

private fun MirzaSetup.withAdminSuggestion(suggestion: String): MirzaSetup {
    if (adminId.isNotBlank() || suggestion.isBlank()) return this
    return MirzaSetup(host, port, password, domain, token, suggestion)
}
