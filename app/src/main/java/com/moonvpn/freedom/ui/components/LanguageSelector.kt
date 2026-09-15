package com.moonvpn.freedom.ui.components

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
import com.moonvpn.freedom.localization.LanguageManager

@Composable
fun LanguageSelector(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val selected = LanguageManager.selectedLanguage(context) ?: "en"

    fun select(language: String) {
        if (language == selected) return
        LanguageManager.select(context, language)
        context.findActivity()?.recreate()
    }

    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        TextButton(onClick = { select("fa") }, enabled = selected != "fa") {
            Text("فارسی")
        }
        TextButton(onClick = { select("en") }, enabled = selected != "en") {
            Text("English")
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
