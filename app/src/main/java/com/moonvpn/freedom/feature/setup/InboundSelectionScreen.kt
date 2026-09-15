package com.moonvpn.freedom.feature.setup

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.moonvpn.freedom.navigation.Routes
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
    var selected by remember { mutableStateOf(emptySet<TunnelProtocol>()) }
    var advanced by remember { mutableStateOf(false) }
    var customPorts by remember { mutableStateOf(emptyMap<TunnelProtocol, String>()) }
    var validationError by remember { mutableStateOf<String?>(null) }

    fun goBack() {
        if (!navController.popBackStack()) {
            navController.navigate(Routes.PanelSelection) { launchSingleTop = true }
        }
    }

    BackHandler(onBack = ::goBack)

    Column(
        modifier = Modifier.fillMaxSize()
            .imePadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        WizardBackButton(::goBack)
        Text("Inbound settings — ${panel.displayName()}",
            style = MaterialTheme.typography.headlineSmall)
        Text("Only protocols supported by the selected panel are shown.")

        OutlinedButton(
            onClick = {
                validationError = null
                runCatching {
                    val recommended = IranInboundRecommender.recommend(panel)
                        .filter { it in supported }
                        .distinct()
                    check(recommended.isNotEmpty()) {
                        "No compatible inbound is available for this panel."
                    }
                    val ports = SecurePortAllocator.allocate(recommended.size, emptySet())
                    SetupFlowRepository.selectInbounds(
                        recommended.zip(ports).map { InboundChoice(it.first, it.second) },
                        automatic = true
                    )
                }.onSuccess {
                    navController.navigate(Routes.SetupReview) { launchSingleTop = true }
                }.onFailure { failure ->
                    validationError = failure.message
                        ?: "The inbound selection could not be prepared. Please try again."
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Automatic stable profile for Iran")
        }

        validationError?.let {
            Text(it, color = MaterialTheme.colorScheme.error)
        }

        OutlinedButton(
            onClick = { advanced = !advanced },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (advanced) "Hide advanced setup" else "Advanced setup")
        }

        if (advanced) {
            Text("Select protocols. Leave a port empty to generate a secure random port.")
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
                    if (protocol in selected) {
                        OutlinedTextField(
                            value = customPorts[protocol].orEmpty(),
                            onValueChange = { value ->
                                customPorts = customPorts + (
                                    protocol to LocalizedPortInput.normalize(value)
                                )
                                validationError = null
                            },
                            label = { Text("Port (empty = random)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(start = 48.dp)
                        )
                    }
                }
            }

            Button(
                enabled = selected.isNotEmpty(),
                onClick = {
                    validationError = null
                    runCatching {
                        val orderedSelection = supported.filter { it in selected }
                        check(orderedSelection.isNotEmpty()) { "Select at least one inbound." }
                        val invalidCustomPort = orderedSelection.any { protocol ->
                            val value = customPorts[protocol].orEmpty()
                            value.isNotBlank() && LocalizedPortInput.parse(value) == null
                        }
                        check(!invalidCustomPort) { "Every custom port must be a number." }
                        val explicit = orderedSelection.mapNotNull { protocol ->
                            customPorts[protocol]
                                ?.takeIf(String::isNotBlank)
                                ?.let(LocalizedPortInput::parse)
                        }
                        check(explicit.all { it in 1024..65535 } &&
                            explicit.distinct().size == explicit.size
                        ) { "Ports must be unique and between 1024 and 65535." }

                        val missingPortCount = orderedSelection.count {
                            customPorts[it].isNullOrBlank()
                        }
                        val generated = if (missingPortCount == 0) {
                            emptyList()
                        } else {
                            SecurePortAllocator.allocate(missingPortCount, explicit.toSet())
                        }.iterator()
                        val choices = orderedSelection.map { protocol ->
                            val port = customPorts[protocol]
                                ?.takeIf(String::isNotBlank)
                                ?.let(LocalizedPortInput::parse)
                                ?: if (generated.hasNext()) generated.next() else {
                                    error("A secure port could not be allocated.")
                                }
                            InboundChoice(protocol, port)
                        }
                        SetupFlowRepository.selectInbounds(choices, automatic = false)
                    }.onSuccess {
                        navController.navigate(Routes.SetupReview) { launchSingleTop = true }
                    }.onFailure { failure ->
                        validationError = failure.message
                            ?: "The inbound selection could not be saved. Please try again."
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Continue with selected inbounds") }
        }
    }
}
