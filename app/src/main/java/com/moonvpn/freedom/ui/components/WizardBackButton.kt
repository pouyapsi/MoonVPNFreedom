package com.moonvpn.freedom.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moonvpn.freedom.localization.localText

@Composable
fun WizardBackButton(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth().statusBarsPadding(),
        horizontalArrangement = Arrangement.End
    ) {
        TextButton(
            onClick = onBack,
            modifier = Modifier.heightIn(min = 50.dp)
        ) {
            Text(
                text = localText(
                    fa = "‹ بازگشت",
                    en = "‹ Back",
                    ru = "‹ Назад",
                    zh = "‹ 返回"
                ),
                fontSize = 20.sp
            )
        }
    }
}
