package com.moonvpn.freedom.feature.subscription

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.moonvpn.freedom.data.license.LicenseRepository
import com.moonvpn.freedom.data.license.LicenseStatus

@Composable
fun LicenseStatusScreen() {

    val status = LicenseRepository.getStatus()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = when (status) {
                LicenseStatus.FREE -> "Free"
                LicenseStatus.PLUS_ACTIVE -> "Plus Active"
                LicenseStatus.PLUS_EXPIRED -> "Plus Expired"
                LicenseStatus.INACTIVE -> "Inactive"
            }
        )
    }
}