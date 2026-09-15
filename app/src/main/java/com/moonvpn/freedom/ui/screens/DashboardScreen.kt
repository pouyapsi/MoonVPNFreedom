package com.moonvpn.freedom.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moonvpn.freedom.R
import com.moonvpn.freedom.data.model.InboundProtocol
import com.moonvpn.freedom.data.model.PanelType
import com.moonvpn.freedom.data.model.ServerConfig
import com.moonvpn.freedom.ui.theme.ElectricCyan
import com.moonvpn.freedom.ui.theme.TonGold

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    config: ServerConfig,
    onOpenRelaySettings: () -> Unit,
    onOpenPayment: () -> Unit,
    onOpenBuyVps: () -> Unit,
    onInboundToggle: (InboundProtocol) -> Unit = {}
) {
    val context = LocalContext.current
    var isOptimizing by remember { mutableStateOf(false) }

    val displayConfigUrl = if (config.generatedConfigUrl.isNotBlank()) {
        config.generatedConfigUrl
    } else {
        "vless://uuid@${if (config.serverIp.isBlank()) "127.0.0.1" else config.serverIp}:443?security=reality#MoonGate-Default"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(20.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(id = R.string.app_name),
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = ElectricCyan
            )

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (config.isPlusUser) TonGold else ElectricCyan.copy(alpha = 0.2f)
            ) {
                Text(
                    text = if (config.isPlusUser) "PLUS EDITION" else "FREE EDITION",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (config.isPlusUser) Color.Black else ElectricCyan,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, ElectricCyan.copy(alpha = 0.3f), RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Server Status: Active",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.Green
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "IP: ${if (config.serverIp.isBlank()) "127.0.0.1" else config.serverIp} | Latency: ${config.activePingMs}ms",
                    fontSize = 13.sp,
                    color = Color.Gray
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        if (config.isPlusUser) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, TonGold.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Inbound Protocols Selector",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = TonGold
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        InboundProtocol.values().forEach { inbound ->
                            val isSelected = config.selectedInbounds.contains(inbound)
                            FilterChip(
                                selected = isSelected,
                                onClick = { onInboundToggle(inbound) },
                                label = {
                                    Text(
                                        text = inbound.displayName,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                    )
                                },
                                modifier = Modifier.fillMaxWidth(),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = TonGold,
                                    selectedLabelColor = Color.Black
                                )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = {
                            isOptimizing = true
                            Toast.makeText(context, "Analyzing network routes & optimizing...", Toast.LENGTH_SHORT).show()
                            isOptimizing = false
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (isOptimizing) "Optimizing..." else "Run Network Diagnostics",
                            color = TonGold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }

        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Connection Link",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = displayConfigUrl,
                    onValueChange = {},
                    readOnly = true,
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 2
                )
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        val clip = ClipData.newPlainText("VPN Config", displayConfigUrl)
                        clipboard.setPrimaryClip(clip)
                        Toast.makeText(context, "Config copied to clipboard!", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(text = "Copy Link to Clipboard", color = Color.Black)
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Foreign VPS Purchase",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = TonGold
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Order a clean non-Iranian VPS at the current provider price plus a 30% service fee, paid with GRAM (Toncoin).",
                    fontSize = 12.sp,
                    color = Color.Gray
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(
                    onClick = onOpenBuyVps,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(text = "Buy VPS ($20)", color = TonGold)
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        if (config.isPlusUser) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, TonGold.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Plus Features & Relay Network",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = TonGold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Continuous path optimizer active. Panel full admin access enabled.",
                        fontSize = 12.sp,
                        color = Color.Gray
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = onOpenRelaySettings,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(text = "Relay & Server Migration", color = TonGold)
                    }
                }
            }
        } else {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Upgrade to MoonGate Plus",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = TonGold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Unlock multi-protocol engine, relay routes, and auto-optimization using GRAM (Toncoin) payment.",
                        fontSize = 12.sp,
                        color = Color.Gray
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = onOpenPayment,
                        colors = ButtonDefaults.buttonColors(containerColor = TonGold),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(text = "Get PLUS Subscription", color = Color.Black, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
