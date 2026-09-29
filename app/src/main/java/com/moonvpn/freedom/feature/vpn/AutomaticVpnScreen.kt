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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.core.content.ContextCompat
import com.moonvpn.freedom.data.repository.ServerRepository
import com.moonvpn.freedom.delivery.DeliveryRepository
import com.moonvpn.freedom.localization.localText
import com.moonvpn.freedom.ui.components.WizardBackButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun AutomaticVpnScreen(navController: NavController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val server = ServerRepository.getServer()
    val runtime by InternalVpnController.state.collectAsState()
    val subscriptionStore = remember(context) { SavedSubscriptionStore(context) }
    var savedSubscriptions by remember { mutableStateOf(subscriptionStore.load()) }
    var source by remember {
        mutableStateOf(
            DeliveryRepository.current()?.subscriptionUrl?.takeIf(String::isNotBlank)
                ?: savedSubscriptions.firstOrNull()?.source.orEmpty()
        )
    }
    var sourceVisible by remember { mutableStateOf(true) }
    var running by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<String?>(null) }
    var report by remember { mutableStateOf<AutomaticConfigReport?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<List<XrayCandidate>?>(null) }
    var showDisclosure by remember { mutableStateOf(false) }

    val runOptimization: (List<XrayCandidate>) -> Unit = { candidates ->
        val selectedServer = server
        if (selectedServer == null) {
            errorMessage = localText("سرور ذخیره‌شده پیدا نشد.", "No saved server was found.")
            running = false
        } else {
            running = true
            report = null
            errorMessage = null
            scope.launch {
                try {
                    val result = AutomaticConfigOptimizer(context, selectedServer)
                        .run(candidates) { message ->
                            withContext(Dispatchers.Main.immediate) { progress = message }
                        }
                    report = result
                } catch (error: Throwable) {
                    if (error is CancellationException) throw error
                    errorMessage = error.message ?: "Automatic VPN optimization failed."
                } finally {
                    progress = null
                    running = false
                }
            }
        }
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val candidates = pending
        pending = null
        if (result.resultCode == Activity.RESULT_OK && candidates != null) runOptimization(candidates)
        else errorMessage = localText("مجوز VPN داده نشد.", "VPN permission was not granted.")
    }
    val requestVpnConsent = {
        val candidates = pending
        if (candidates != null) {
            val permission = VpnService.prepare(context)
            if (permission == null) {
                pending = null
                runOptimization(candidates)
            } else permissionLauncher.launch(permission)
        }
    }
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { requestVpnConsent() }

    if (showDisclosure) {
        VpnTrafficDisclosureDialog(
            onAccept = {
                showDisclosure = false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                    PackageManager.PERMISSION_GRANTED
                ) notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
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

    Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()
        .verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        WizardBackButton(navController::popBackStack)
        Text(localText("VPN داخلی و انتخاب خودکار", "Built-in VPN and automatic selection"),
            style = MaterialTheme.typography.headlineSmall)
        Text(localText(
            "لینک ساب را یک‌بار وارد کنید؛ برنامه روش‌های Inbound و تنظیمات MTU/MUX را با اولویت پایداری بررسی می‌کند. اگر مسیر با تنظیم کلاینت پایدار نشود، VPN را برای هر تغییر سرور قطع می‌کند، تنظیم BBR/FQ را با SSH و بکاپ امن اعمال می‌کند، دوباره همان VPN را وصل و آزمایش می‌کند و در صورت نبود بهبود بازمی‌گرداند. این چرخه حداکثر سه بار انجام می‌شود.",
            "Enter the subscription once. MoonGate tests inbound and MTU/MUX options with stability first. If client tuning cannot stabilize the path, it disconnects the VPN for each rollback-protected BBR/FQ server change, reconnects the same path, and measures again, for at most three isolated trials."
        ))
        SavedSubscriptionPicker(
            entries = savedSubscriptions,
            selectedSource = source,
            enabled = !running,
            onSelect = { source = it.source },
            onRemove = { entry ->
                savedSubscriptions = subscriptionStore.remove(entry.id)
                if (source.trim() == entry.source) {
                    source = savedSubscriptions.firstOrNull()?.source.orEmpty()
                }
            }
        )
        OutlinedTextField(value = source, onValueChange = { source = it },
            enabled = !running, modifier = Modifier.fillMaxWidth(), maxLines = 3,
            label = { Text(localText("لینک HTTPS یا متن ساب", "HTTPS URL or subscription content")) },
            visualTransformation = if (sourceVisible) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
        OutlinedButton(onClick = { sourceVisible = !sourceVisible }, enabled = !running,
            modifier = Modifier.fillMaxWidth()) {
            Text(if (sourceVisible) localText("مخفی‌کردن ساب", "Hide subscription")
                else localText("نمایش ساب", "Show subscription"))
        }
        Button(enabled = !running && source.isNotBlank(), modifier = Modifier.fillMaxWidth(),
            onClick = {
                running = true
                report = null
                errorMessage = null
                progress = localText("در حال واردکردن امن کانفیگ‌ها…", "Securely importing configurations…")
                scope.launch {
                    try {
                        val raw = PasarGuardSubscriptionLoader.load(source, server)
                        val candidates = XrayCandidateImporter.import(raw)
                        check(candidates.isNotEmpty()) { "No supported configuration was found." }
                        savedSubscriptions = subscriptionStore.save(source, candidates.first().label)
                        running = false
                        progress = null
                        pending = candidates
                        showDisclosure = true
                    } catch (error: Throwable) {
                        if (error is CancellationException) throw error
                        errorMessage = error.message ?: "Subscription import failed."
                        running = false
                        progress = null
                    }
                }
            }) {
            Text(localText("اتصال بهترین و بهینه‌سازی سرور", "Connect the best and optimize the server"))
        }
        if (running) CircularProgressIndicator()
        progress?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        report?.let { AutomaticVpnReportView(it) }
        if (runtime is VpnRuntimeState.Connected) {
            OutlinedButton(onClick = { InternalVpnController.stop(context) },
                modifier = Modifier.fillMaxWidth()) {
                Text(localText("قطع VPN داخلی", "Disconnect built-in VPN"))
            }
        }
    }
}
