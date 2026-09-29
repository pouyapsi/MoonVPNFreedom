package com.moonvpn.freedom.feature.server

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.moonvpn.freedom.data.repository.ServerRepository
import com.moonvpn.freedom.installer.PanelType
import com.moonvpn.freedom.localization.localText
import com.moonvpn.freedom.navigation.Routes
import com.moonvpn.freedom.provisioning.PanelCapabilityMatrix
import com.moonvpn.freedom.provisioning.SecurePortAllocator
import com.moonvpn.freedom.provisioning.TunnelProtocol
import com.moonvpn.freedom.ui.components.WizardBackButton
import kotlinx.coroutines.launch

@Composable
fun ServerSettingsScreen(navController: NavController) {
    val server = ServerRepository.getServer()
    if (server == null || server.id.isBlank()) {
        Text("Select a saved server first.")
        return
    }
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val applyService = remember { ServerSettingsApplyService() }
    val domainRoutesService = remember { ServerDomainRoutesService() }
    var name by remember(server.id) { mutableStateOf(server.name) }
    var domain by remember(server.id) { mutableStateOf(server.domain) }
    var inboundRecords by remember(server.id) { mutableStateOf(server.installedInbounds.toSet()) }
    var message by remember(server.id) { mutableStateOf<String?>(null) }
    var applying by remember(server.id) { mutableStateOf(false) }
    var domainRoutesApplying by remember(server.id) { mutableStateOf(false) }
    var domainRouteMessage by remember(server.id) { mutableStateOf<String?>(null) }
    var directDomainsText by remember(server.id) {
        mutableStateOf(server.directDomains.joinToString("\n"))
    }
    var relayDomainsText by remember(server.id) {
        mutableStateOf(server.relayDomains.joinToString("\n"))
    }
    val panel = remember(server.panelName) {
        runCatching { PanelType.valueOf(server.panelName) }.getOrNull()
    }
    val supported = remember(panel, server.installedInbounds) {
        val recorded = server.installedInbounds.mapNotNull { record ->
            runCatching {
                TunnelProtocol.valueOf(record.substringBefore(':'))
            }.getOrNull()
        }
        (panel?.let { PanelCapabilityMatrix.forPanel(it).protocols }.orEmpty() + recorded)
            .filterNot { it == TunnelProtocol.WIREGUARD }
            .toList()
    }

    fun goBack() {
        if (!navController.popBackStack()) {
            navController.navigate(Routes.SavedServers) { launchSingleTop = true }
        }
    }
    BackHandler { if (!applying && !domainRoutesApplying) goBack() }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!applying && !domainRoutesApplying) WizardBackButton(::goBack)
        Text(
            localText("تنظیمات سرور", "Server settings", "Настройки сервера", "服务器设置"),
            style = MaterialTheme.typography.headlineSmall
        )
        Text(server.ip)
        OutlinedTextField(
            value = name,
            onValueChange = { name = it; message = null },
            label = { Text(localText("نام نمایشی", "Display name", "Имя", "显示名称")) },
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = domain,
            onValueChange = { domain = it.trim().lowercase(); message = null },
            label = { Text(localText("دامنه جدید", "New domain", "Новый домен", "新域名")) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            localText(
                "ابتدا رکورد DNS دامنه جدید را به سرور اصلی یا در صورت فعال بودن Relay به سرور ریلی اشاره دهید. برنامه تغییر را واقعاً روی پنل اعمال می‌کند و فقط پس از تأیید HTTPS آن را در فهرست ذخیره می‌کند.",
                "Point the new domain's DNS to the main server, or to Relay when Relay is active. The app applies the change on the panel and saves it only after HTTPS verification.",
                "Направьте DNS нового домена на основной сервер или Relay. Изменение сохраняется только после применения и проверки HTTPS.",
                "先将新域名 DNS 指向主服务器；启用中继时指向中继。应用会在面板实际应用并验证 HTTPS 后才保存。"
            ),
            color = MaterialTheme.colorScheme.secondary
        )
        if (server.panelUrl.isNotBlank()) {
            Text(
                server.panelUrl,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable { uriHandler.openUri(server.panelUrl) }
            )
            OutlinedButton(
                onClick = { uriHandler.openUri(server.panelUrl) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(localText("باز کردن پنل", "Open panel", "Открыть панель", "打开面板"))
            }
        }

        if (panel == PanelType.THREE_X_UI && !server.isRelayServer) {
            Text(
                localText(
                    "دامنه‌های اضافی مسیرها",
                    "Additional route domains",
                    "Дополнительные домены маршрутов",
                    "其他路由域名"
                ),
                style = MaterialTheme.typography.titleMedium
            )
            Text(localText(
                "هر دامنه را در یک خط وارد کنید. دامنه مستقیم باید به IP سرور اصلی و دامنه Relay باید به IP ریلی اشاره کند. TLS/SNI امن پنل تغییر نمی‌کند.",
                "Enter one domain per line. Direct domains must point to the main server IP and Relay domains to the Relay IP. The panel's secure TLS/SNI identity is unchanged.",
                "Укажите по одному домену в строке. Прямые домены должны указывать на основной сервер, а Relay-домены — на Relay.",
                "每行输入一个域名。直连域名须指向主服务器 IP，中继域名须指向中继 IP。"
            ))
            OutlinedTextField(
                value = directDomainsText,
                onValueChange = { directDomainsText = it; domainRouteMessage = null },
                label = { Text(localText("دامنه‌های مستقیم", "Direct domains")) },
                minLines = 2,
                enabled = !domainRoutesApplying,
                modifier = Modifier.fillMaxWidth()
            )
            if (server.hasRelay) {
                OutlinedTextField(
                    value = relayDomainsText,
                    onValueChange = { relayDomainsText = it; domainRouteMessage = null },
                    label = { Text(localText("دامنه‌های Relay", "Relay domains")) },
                    minLines = 2,
                    enabled = !domainRoutesApplying,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            OutlinedButton(
                enabled = !applying && !domainRoutesApplying,
                onClick = {
                    val directRoutes = parseDomains(directDomainsText)
                    val relayRoutes = if (server.hasRelay) parseDomains(relayDomainsText) else emptyList()
                    domainRoutesApplying = true
                    domainRouteMessage = localText(
                        "اتصال SSH برقرار می‌شود؛ سپس DNS و مسیرهای دامنه بررسی می‌شوند. این کار ممکن است تا چند دقیقه طول بکشد…",
                        "Connecting over SSH, then checking DNS and domain routes. This can take a few minutes…"
                    )
                    scope.launch {
                        try {
                            val result = domainRoutesService.apply(server, directRoutes, relayRoutes)
                            if (result.success) {
                                ServerRepository.updateDomainRoutes(
                                    server.id,
                                    result.topology.orEmpty(ServerDomainRole.DIRECT),
                                    result.topology.orEmpty(ServerDomainRole.RELAY)
                                )
                                domainRouteMessage = localText(
                                    "دامنه‌های مستقیم و Relay روی 3x-ui اعمال و بررسی شدند.",
                                    "Direct and Relay domains were applied and verified on 3x-ui."
                                )
                            } else {
                                domainRouteMessage = result.message
                            }
                        } catch (error: kotlinx.coroutines.CancellationException) {
                            throw error
                        } catch (error: Exception) {
                            domainRouteMessage = error.message ?: "Applying route domains failed."
                        } finally {
                            domainRoutesApplying = false
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(localText(
                    if (domainRoutesApplying) "در حال بررسی و اعمال دامنه‌ها…" else "اعمال و بررسی دامنه‌های مسیر",
                    if (domainRoutesApplying) "Checking and applying route domains…" else "Apply and verify route domains"
                ))
            }
            if (domainRoutesApplying) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            domainRouteMessage?.let { status ->
                Text(
                    status,
                    color = if (domainRoutesApplying) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.secondary
                )
            }
        }

        if (supported.isNotEmpty()) {
            Text(
                localText("Inboundهای فعال", "Active inbounds", "Активные входящие", "活动入站"),
                style = MaterialTheme.typography.titleMedium
            )
            Text(localText(
                "موارد انتخاب‌شده روی پنل اعمال می‌شوند؛ حذف فقط برای Inboundهای مدیریت‌شده توسط MoonGate انجام می‌شود و بعد از Verify ذخیره خواهد شد.",
                "The selected items are applied on the panel; removal only affects MoonGate-managed inbounds and is saved after verification.",
                "Выбранные входящие применяются на панели; удаляются только входящие MoonGate после проверки.",
                "所选入站会应用到面板；仅删除 MoonGate 管理的入站，并在验证后保存。"
            ))
            supported.forEach { protocol ->
                val existing = inboundRecords.firstOrNull {
                    it.substringBefore(':') == protocol.name
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = existing != null,
                        enabled = !applying,
                        onCheckedChange = { checked ->
                            runCatching {
                                when {
                                    !checked -> inboundRecords.filterNot {
                                        it.substringBefore(':') == protocol.name
                                    }.toSet()
                                    panel == PanelType.HIDDIFY -> inboundRecords + protocol.name
                                    else -> {
                                        val usedPorts = inboundRecords.mapNotNull {
                                            it.substringAfter(':', "").toIntOrNull()
                                        }.toSet()
                                        val port = SecurePortAllocator.allocate(1, usedPorts).single()
                                        inboundRecords + "${protocol.name}:$port"
                                    }
                                }
                            }.onSuccess {
                                inboundRecords = it
                                message = null
                            }.onFailure {
                                message = it.message ?: "A secure port could not be allocated."
                            }
                        }
                    )
                    Column(Modifier.weight(1f)) {
                        Text(protocol.title)
                        existing?.substringAfter(':', "")?.takeIf(String::isNotBlank)?.let {
                            Text("Port: $it")
                        }
                    }
                }
            }
        }

        message?.let {
            Text(
                it,
                color = if (applying) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.secondary
            )
        }
        Button(
            onClick = {
                if (domain.isBlank() || !DOMAIN_REGEX.matches(domain)) {
                    message = localText(
                        "دامنه معتبر نیست.", "Enter a valid domain.",
                        "Введите корректный домен.", "请输入有效域名。"
                    )
                    return@Button
                }
                applying = true
                message = localText(
                    "در حال اعمال و بررسی تغییرات روی سرور…",
                    "Applying and verifying changes on the server…",
                    "Применение и проверка изменений на сервере…",
                    "正在服务器上应用并验证更改…"
                )
                scope.launch {
                    try {
                        val result = applyService.apply(server, domain, inboundRecords)
                        if (result.success) {
                            inboundRecords = result.installedInbounds.toSet()
                            runCatching {
                                ServerRepository.updateSavedServer(
                                    server.id, name, domain, result.installedInbounds
                                )
                            }.onSuccess {
                                message = localText(
                                    "تغییرات روی سرور اعمال، بررسی و در فهرست ذخیره شد.",
                                    "Changes were applied on the server, verified and saved.",
                                    "Изменения применены, проверены и сохранены.",
                                    "更改已在服务器上应用、验证并保存。"
                                )
                            }.onFailure { message = it.message }
                        } else {
                            message = result.message
                        }
                    } catch (error: kotlinx.coroutines.CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        message = error.message ?: "Applying inbound settings failed. Please retry."
                    } finally {
                        applying = false
                    }
                }
            },
            enabled = !applying && !domainRoutesApplying,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(localText(
                if (applying) "در حال اعمال…" else "اعمال واقعی و ذخیره تنظیمات",
                if (applying) "Applying…" else "Apply on server and save",
                if (applying) "Применение…" else "Применить на сервере и сохранить",
                if (applying) "正在应用…" else "应用到服务器并保存"
            ))
        }
    }
}

private val DOMAIN_REGEX =
    Regex("^(?=.{1,253}$)([a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,63}$")

private fun parseDomains(value: String): List<String> = value
    .split('\n', ',', '،', ';')
    .map { it.trim().trimEnd('.').lowercase() }
    .filter(String::isNotBlank)
    .distinct()

private fun ServerDomainTopology?.orEmpty(role: ServerDomainRole): List<String> = when (role) {
    ServerDomainRole.DIRECT -> this?.direct.orEmpty().map(ServerDomainEndpoint::domain)
    ServerDomainRole.RELAY -> this?.relay.orEmpty().map(ServerDomainEndpoint::domain)
}
