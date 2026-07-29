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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moonvpn.freedom.data.model.Constants
import com.moonvpn.freedom.data.remote.TelegramNotifier
import com.moonvpn.freedom.ui.theme.ElectricCyan
import com.moonvpn.freedom.ui.theme.TonGold
import kotlinx.coroutines.launch

@Composable
fun BuyVpsScreen(
    onBackClick: () -> Unit,
    onOrderSubmitted: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var selectedPaymentType by remember { mutableStateOf("USDT") }
    var userEmailInput by remember { mutableStateOf("") }
    var txHashInput by remember { mutableStateOf("") }
    var isSubmitting by remember { mutableStateOf(false) }

    val activeWalletAddress = if (selectedPaymentType == "USDT") {
        Constants.USDT_ERC20_WALLET_ADDRESS
    } else {
        Constants.TON_WALLET_ADDRESS
    }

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
                text = "Buy Foreign VPS",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = TonGold
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, TonGold.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Dedicated Foreign VPS",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Price: $20 USDT (ERC20) or TON equivalent",
                    fontSize = 14.sp,
                    color = TonGold,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Clean IP, high speed, delivered to your email within 4 hours.",
                    fontSize = 12.sp,
                    color = Color.Gray
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = selectedPaymentType == "USDT",
                onClick = { selectedPaymentType = "USDT" },
                label = { Text("Pay with USDT (ERC20)") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = TonGold,
                    selectedLabelColor = Color.Black
                ),
                modifier = Modifier.weight(1f)
            )
            FilterChip(
                selected = selectedPaymentType == "TON",
                onClick = { selectedPaymentType = "TON" },
                label = { Text("Pay with TON") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = TonGold,
                    selectedLabelColor = Color.Black
                ),
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Deposit Wallet Address ($selectedPaymentType)",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = activeWalletAddress,
                    onValueChange = {},
                    readOnly = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        val clip = ClipData.newPlainText("Wallet Address", activeWalletAddress)
                        clipboard.setPrimaryClip(clip)
                        Toast.makeText(context, "Wallet address copied!", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(text = "Copy $selectedPaymentType Address", color = ElectricCyan)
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
                    text = "Your Delivery Email",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = userEmailInput,
                    onValueChange = { userEmailInput = it },
                    placeholder = { Text("your.email@example.com") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = "Transaction Hash (TXID)",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = txHashInput,
                    onValueChange = { txHashInput = it },
                    placeholder = { Text("Paste transaction TXID...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(16.dp))

                Button(
                    onClick = {
                        if (userEmailInput.isNotBlank() && txHashInput.isNotBlank()) {
                            isSubmitting = true
                            coroutineScope.launch {
                                val success = TelegramNotifier.sendVpsOrderNotification(
                                    userEmail = userEmailInput.trim(),
                                    paymentType = selectedPaymentType,
                                    txHash = txHashInput.trim()
                                )
                                isSubmitting = false
                                if (success) {
                                    Toast.makeText(context, "Order submitted successfully!", Toast.LENGTH_LONG).show()
                                    onOrderSubmitted()
                                } else {
                                    Toast.makeText(context, "Failed to submit. Check internet connection.", Toast.LENGTH_LONG).show()
                                }
                            }
                        } else {
                            Toast.makeText(context, "Please fill in all fields", Toast.LENGTH_SHORT).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = TonGold),
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isSubmitting
                ) {
                    if (isSubmitting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = Color.Black,
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(text = "Submitting...", color = Color.Black)
                    } else {
                        Text(
                            text = "Submit Order",
                            color = Color.Black,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}