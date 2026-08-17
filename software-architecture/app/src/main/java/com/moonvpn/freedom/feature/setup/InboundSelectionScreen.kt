package com.moonvpn.freedom.feature.setup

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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.moonvpn.freedom.navigation.Routes
import com.moonvpn.freedom.installer.PanelType
import com.moonvpn.freedom.provisioning.InboundChoice
import com.moonvpn.freedom.provisioning.IranInboundRecommender
import com.moonvpn.freedom.provisioning.PanelCapabilityMatrix
import com.moonvpn.freedom.provisioning.SecurePortAllocator
import com.moonvpn.freedom.provisioning.TunnelProtocol
import com.moonvpn.freedom.ui.components.WizardBackButton

@Composable
fun InboundSelectionScreen(navController: NavController) {
    val panel = SetupFlowRepository.current().targetPanel
    if (panel == null) {
        Text("Panel selection is missing.")
        return
    }
    val supported = remember(panel) {
        PanelCapabilityMatrix.forPanel(panel).protocols
            .filterNot { it == TunnelProtocol.WIREGUARD }
    }
    val usesManagedSharedPort = panel == PanelType.HIDDIFY
    var selected by remember { mutableStateOf(emptySet<TunnelProtocol>()) }
    var advanced by remember { mutableStateOf(false) }
    var customPorts by remember { mutableStateOf(emptyMap<TunnelProtocol, String>()) }
    var validationError by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        WizardBackButton(navController::popBackStack)
        Text("Inbound settings — ${panel.displayName()}",
            style = MaterialTheme.typography.headlineSmall)
        Text("Only protocols supported by the selected panel are shown.")

        OutlinedButton(
            onClick = {
                val recommended = IranInboundRecommender.recommend(panel)
                val ports = if (usesManagedSharedPort) {
                    List(recommended.size) { 443 }
                } else {
                    SecurePortAllocator.allocate(recommended.size, emptySet())
                }
                SetupFlowRepository.selectInbounds(
                    recommended.zip(ports).map { InboundChoice(it.first, it.second) },
                    automatic = true
                )
                navController.navigate(Routes.SetupReview)
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Automatic stable profile for Iran")
        }

        OutlinedButton(
            onClick = { advanced = !advanced },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (advanced) "Hide advanced setup" else "Advanced setup")
        }

        if (advanced) {
            Text(
                if (usesManagedSharedPort) {
                    "Select protocols. Hiddify publishes selected protocols through its managed shared HTTPS port 443."
                } else {
                    "Select protocols. Leave a port empty to generate a secure random port."
                }
            )
            supported.forEach { protocol ->
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = protocol in selected,
                            onCheckedChange = { checked ->
                                selected = if (checked) selected + protocol else selected - protocol
                                validationError = null
                            }
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(protocol.title)
                            Text(
                                "${protocol.transport}${if (protocol.needsTls) " • SSL" else ""}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    if (protocol in selected && !usesManagedSharedPort) {
                        OutlinedTextField(
                            value = customPorts[protocol].orEmpty(),
                            onValueChange = { value ->
                                customPorts = customPorts + (
                                    protocol to value.filter(Char::isDigit).take(5)
                                )
                                validationError = null
                            },
                            label = { Text("Port (empty = random)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(start = 48.dp)
                        )
                    }
                }
            }

            validationError?.let {
                Text(it, color = MaterialTheme.colorScheme.error)
            }

            Button(
                enabled = selected.isNotEmpty(),
                onClick = {
                    val explicit = if (usesManagedSharedPort) emptyList() else selected.mapNotNull { protocol ->
                        customPorts[protocol]?.takeIf(String::isNotBlank)?.toIntOrNull()
                    }
                    if (explicit.any { it !in 1024..65535 } ||
                        explicit.distinct().size != explicit.size
                    ) {
                        validationError = "Ports must be unique and between 1024 and 65535."
                        return@Button
                    }
                    val generated = if (usesManagedSharedPort) {
                        emptyList<Int>().iterator()
                    } else {
                        SecurePortAllocator.allocate(
                            selected.count { customPorts[it].isNullOrBlank() },
                            explicit.toSet()
                        ).iterator()
                    }
                    val choices = selected.map { protocol ->
                        val port = if (usesManagedSharedPort) 443 else customPorts[protocol]
                            ?.takeIf(String::isNotBlank)?.toIntOrNull() ?: generated.next()
                        InboundChoice(protocol, port)
                    }
                    SetupFlowRepository.selectInbounds(choices, automatic = false)
                    navController.navigate(Routes.SetupReview)
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Continue with selected inbounds") }
        }

        if (TunnelProtocol.OPENVPN !in supported) {
            Text(
                "OpenVPN is not advertised because this panel has no verified native support.",
                color = MaterialTheme.colorScheme.secondary
            )
        }
    }
}
