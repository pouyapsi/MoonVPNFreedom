package com.moonvpn.freedom.feature.billing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.moonvpn.freedom.data.license.LicenseRepository
import com.moonvpn.freedom.data.license.LicenseStatus

@Composable
fun PlusStatusScreen(
    onContinue: () -> Unit
) {
    val status = LicenseRepository.getStatus()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {

        when (status) {

            LicenseStatus.PLUS_ACTIVE -> {
                Text("Plus is active")

                Button(
                    onClick = onContinue,
                    modifier = Modifier.padding(top = 20.dp)
                ) {
                    Text("Continue")
                }
            }

            LicenseStatus.PLUS_EXPIRED -> {
                Text("Your Plus license has expired.")
            }

            LicenseStatus.FREE -> {
                Text("Free plan")
            }

            LicenseStatus.INACTIVE -> {
                Text("License is inactive")
            }
        }
    }
}