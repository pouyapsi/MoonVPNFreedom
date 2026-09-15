package com.moonvpn.freedom.feature.vpn

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.moonvpn.freedom.localization.localText

@Composable
internal fun SmartVpnBottomBar(
    connected: Boolean,
    running: Boolean,
    canConnect: Boolean,
    onClick: () -> Unit
) {
    Surface(tonalElevation = 4.dp, color = MaterialTheme.colorScheme.surface) {
        Button(
            onClick = onClick,
            enabled = connected || (!running && canConnect),
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            if (running) {
                CircularProgressIndicator(
                    modifier = Modifier.padding(end = 10.dp).size(18.dp),
                    strokeWidth = 2.dp
                )
            }
            Text(if (connected) localText("قطع اتصال", "Disconnect")
                else localText("اتصال هوشمند", "Smart connect"))
        }
    }
}
