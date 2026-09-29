package com.moonvpn.freedom.feature.vpn

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.navigation.NavController
import com.moonvpn.freedom.delivery.DeliveryRepository
import com.moonvpn.freedom.localization.localText
import com.moonvpn.freedom.ui.components.LanguageSelector
import com.moonvpn.freedom.ui.components.WizardBackButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SmartVpnScreen(navController: NavController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val subscriptionStore = remember(context) { SavedSubscriptionStore(context) }
    var subscriptions by remember { mutableStateOf(subscriptionStore.load()) }
    val preferenceStore = remember(context) { SmartVpnPreferenceStore(context) }
    val runtime by InternalVpnController.state.collectAsState()
    var selected by remember { mutableStateOf(subscriptions.firstOrNull()) }
    var source by remember {
        mutableStateOf(
            DeliveryRepository.current()?.subscriptionUrl?.takeIf(String::isNotBlank)
                ?: selected?.source.orEmpty()
        )
    }
    var sourceVisible by remember { mutableStateOf(false) }
    var running by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var report by remember { mutableStateOf<AutomaticConfigReport?>(null) }
    var pending by remember { mutableStateOf<Pair<SavedSubscription, List<XrayCandidate>>?>(null) }
    var showDisclosure by remember { mutableStateOf(false) }

    val connect: (SavedSubscription, List<XrayCandidate>) -> Unit = { entry, candidates ->
        val preferred = preferenceStore.load(entry.id)
        running = true
        errorMessage = null
        report = null
        scope.launch {
            try {
                val result = AutomaticConfigOptimizer(context).run(
                    candidates = candidates,
                    mode = VpnOptimizationMode.CONNECTION_ONLY,
                    preferredCandidateId = preferred?.candidateId,
                    preferredTuningId = preferred?.tuningId
                ) { message ->
                    withContext(Dispatchers.Main.immediate) { progress = message }
                }
                report = result
                result.selected?.candidate?.let {
                    preferenceStore.save(entry.id, candidates, it)
                }
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                errorMessage = error.message ?: "Smart VPN connection failed."
            } finally {
                running = false
                progress = null
            }
        }
    }
    val vpnPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val request = pending
        pending = null
        if (result.resultCode == Activity.RESULT_OK && request != null) {
            connect(request.first, request.second)
        } else {
            errorMessage = localText("مجوز VPN داده نشد.", "VPN permission was not granted.")
            running = false
            progress = null
        }
    }
    val requestVpnConsent = {
        val request = pending
        if (request != null) {
            val permission = VpnService.prepare(context)
            if (permission == null) {
                pending = null
                connect(request.first, request.second)
            } else {
                vpnPermission.launch(permission)
            }
        }
    }
    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { requestVpnConsent() }

    fun beginConnection(rawSource: String) {
        running = true
        errorMessage = null
        progress = localText("در حال بررسی متدهای قابل اتصال…", "Checking reachable methods…")
        scope.launch {
            try {
                val normalizedSource = rawSource.trim()
                val candidates = XrayCandidateImporter.import(SubscriptionSourceLoader.load(normalizedSource))
                check(candidates.isNotEmpty()) { "No supported configuration was found." }
                subscriptions = subscriptionStore.save(normalizedSource, candidates.first().label)
                val entry = subscriptions.first {
                    it.id == SavedSubscriptionCodec.id(normalizedSource)
                }
                selected = entry
                source = entry.source
                pending = entry to candidates
                progress = null
                showDisclosure = true
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                errorMessage = error.message ?: "Subscription import failed."
                running = false
                progress = null
            }
        }
    }

    if (showDisclosure) {
        VpnTrafficDisclosureDialog(
            onAccept = {
                showDisclosure = false
                progress = localText("در انتظار مجوز VPN…", "Waiting for VPN permission…")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                    PackageManager.PERMISSION_GRANTED
                ) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                else requestVpnConsent()
            },
            onDecline = {
                showDisclosure = false
                pending = null
                running = false
                progress = null
            }
        )
    }

    val connected = runtime is VpnRuntimeState.Connected
    val transitioning = runtime is VpnRuntimeState.Starting || runtime is VpnRuntimeState.Stopping
    Scaffold(
        bottomBar = {
            SmartVpnBottomBar(
                connected = connected,
                running = running || transitioning,
                canConnect = source.isNotBlank(),
                onClick = {
                    if (connected) InternalVpnController.stop(context)
                    else beginConnection(source)
                }
            )
        }
    ) { insets ->
        Column(
            modifier = Modifier.fillMaxSize().padding(insets).imePadding()
                .verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            LanguageSelector()
            WizardBackButton(navController::popBackStack)
            Text(localText("VPN هوشمند گوشی", "Smart device VPN"),
                style = MaterialTheme.typography.headlineSmall)
            Text(localText(
                "ابتدا متدهای ساب بررسی می‌شوند؛ متدهای تایم‌اوت‌خورده کنار گذاشته می‌شوند و بهترین مسیر قابل‌استفاده برای تمام اینترنت گوشی متصل می‌ماند. در این صفحه هیچ اتصال SSH یا تغییری روی سرور انجام نمی‌شود.",
                "Methods are checked first. Timed-out entries are skipped and the best usable path stays connected for all device traffic. This screen never uses SSH or changes the server."
            ))
            SmartVpnSourceEditor(
                entries = subscriptions,
                selectedId = selected?.id,
                source = source,
                sourceVisible = sourceVisible,
                enabled = !running && !connected,
                onSourceChange = { value ->
                    source = value
                    selected = subscriptions.firstOrNull { it.source == value.trim() }
                },
                onSelect = {
                    selected = it
                    source = it.source
                },
                onToggleVisibility = { sourceVisible = !sourceVisible }
            )
            SmartVpnStatusCard(runtime, report)
            progress?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
            errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
}
