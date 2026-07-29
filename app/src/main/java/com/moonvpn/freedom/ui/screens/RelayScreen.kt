package com.moonvpn.freedom.ui.screens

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moonvpn.freedom.data.model.ServerConfig
import com.moonvpn.freedom.ui.theme.ElectricCyan
import com.moonvpn.freedom.ui.theme.TonGold

@Composable
fun RelayScreen(
    config: ServerConfig,
    onBackClick: () -> Unit
) {
    val context = LocalContext.current
    var relayIpInput by remember { mutableStateOf("") }
    var currentRelayIp by remember { mutableStateOf("192.168.1.100 (Default Node)") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(20.dp)
            .verticalScroll(rememberScrollState())
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            TextButton(onClick = onBackClick) {
                Text(text = "< Back", color = ElectricCyan, fontSize = 16.sp)
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Relay & Node Settings",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = TonGold
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        // وضعیت نود فعلی
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, TonGold.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Active Relay Node",
                    fontSize = 14.sp,
                    color = Color.Gray
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = currentRelayIp,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Status: Operational",
                        fontSize = 12.sp,
                        color = Color.Green
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Ping: ~45ms",
                        fontSize = 12.sp,
                        color = ElectricCyan
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        // فرم اضافه کردن نود جدید
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Migrate / Add Custom Relay IP",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = relayIpInput,
                    onValueChange = { relayIpInput = it },
                    label = { Text("New Relay IP / Host") },
                    placeholder = { Text("e.g. 10.0.0.1") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(16.dp))
                Button(
                    onClick = {
                        if (relayIpInput.isNotBlank()) {
                            currentRelayIp = relayIpInput
                            relayIpInput = ""
                            Toast.makeText(context, "Relay Node updated successfully!", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "Please enter a valid IP", Toast.LENGTH_SHORT).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = TonGold),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(text = "Apply New Relay Node", color = Color.Black, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}