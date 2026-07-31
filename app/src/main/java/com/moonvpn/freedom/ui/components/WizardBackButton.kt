package com.moonvpn.freedom.ui.components

import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.moonvpn.freedom.localization.localText

@Composable
fun WizardBackButton(onBack: () -> Unit) {
    TextButton(
        onClick = onBack,
        modifier = Modifier.wrapContentWidth()
    ) {
        Text(
            localText(
                fa = "‹ بازگشت",
                en = "‹ Back",
                ru = "‹ Назад",
                zh = "‹ 返回"
            )
        )
    }
}
