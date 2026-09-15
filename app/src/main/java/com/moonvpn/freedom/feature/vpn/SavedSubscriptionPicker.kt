package com.moonvpn.freedom.feature.vpn

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.moonvpn.freedom.localization.localText

@Composable
internal fun SavedSubscriptionPicker(
    entries: List<SavedSubscription>,
    selectedSource: String,
    enabled: Boolean,
    onSelect: (SavedSubscription) -> Unit,
    onRemove: (SavedSubscription) -> Unit
) {
    if (entries.isEmpty()) return
    val selected = entries.firstOrNull { it.source == selectedSource.trim() }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            localText("ساب‌های ذخیره‌شده", "Saved subscriptions"),
            style = MaterialTheme.typography.titleMedium
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(entries, key = SavedSubscription::id) { entry ->
                val button: @Composable () -> Unit = {
                    Text(entry.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (entry.id == selected?.id) {
                    Button(
                        onClick = { onSelect(entry) },
                        enabled = enabled,
                        modifier = Modifier.widthIn(min = 130.dp, max = 220.dp),
                        content = { button() }
                    )
                } else {
                    OutlinedButton(
                        onClick = { onSelect(entry) },
                        enabled = enabled,
                        modifier = Modifier.widthIn(min = 130.dp, max = 220.dp),
                        content = { button() }
                    )
                }
            }
        }
        if (selected != null) {
            TextButton(
                onClick = { onRemove(selected) },
                enabled = enabled,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(localText("حذف ساب انتخاب‌شده", "Remove selected subscription"))
            }
        }
    }
}
