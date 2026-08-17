package com.moonvpn.freedom.localization

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext

@Composable
fun LanguageSelector(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val selected = LanguageManager.selected(context)
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        LanguageButton("English", selected == AppLanguage.ENGLISH) {
            changeLanguage(context, AppLanguage.ENGLISH)
        }
        LanguageButton("فارسی", selected == AppLanguage.PERSIAN) {
            changeLanguage(context, AppLanguage.PERSIAN)
        }
    }
}

@Composable
private fun LanguageButton(label: String, selected: Boolean, onClick: () -> Unit) {
    TextButton(onClick = onClick, enabled = !selected) {
        Text(if (selected) "• $label" else label)
    }
}

private fun changeLanguage(context: Context, language: AppLanguage) {
    if (LanguageManager.selected(context) == language) return
    LanguageManager.select(context, language)
    var current: Context? = context
    while (current is ContextWrapper) {
        if (current is Activity) {
            current.recreate()
            return
        }
        current = current.baseContext
    }
}
