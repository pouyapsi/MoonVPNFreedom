package com.moonvpn.freedom.feature.vpn

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.moonvpn.freedom.localization.localText

@Composable
internal fun SmartVpnSubscriptionSelector(
    entries: List<SavedSubscription>,
    selectedId: String?,
    enabled: Boolean,
    onSelect: (SavedSubscription) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(localText("ساب ذخیره‌شده", "Saved subscription"))
        if (entries.isEmpty()) {
            Text(localText(
                "ابتدا یک ساب را در بخش بررسی و بهینه‌سازی ذخیره کنید.",
                "Save a subscription in Check and optimize first."
            ))
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(entries, key = { it.id }) { entry ->
                    FilterChip(
                        selected = entry.id == selectedId,
                        onClick = { onSelect(entry) },
                        enabled = enabled,
                        label = { Text(entry.label) }
                    )
                }
            }
        }
    }
}
