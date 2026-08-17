package com.moonvpn.freedom.localization

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import java.util.Locale

enum class AppLanguage(val tag: String) {
    ENGLISH("en"),
    PERSIAN("fa")
}

object LanguageManager {
    private const val PREFS = "moonvpn_language"
    private const val KEY = "selected_language"

    fun selected(context: Context): AppLanguage {
        val tag = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, AppLanguage.ENGLISH.tag)
        return AppLanguage.entries.firstOrNull { it.tag == tag } ?: AppLanguage.ENGLISH
    }

    fun select(context: Context, language: AppLanguage) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, language.tag).apply()
    }

    fun wrap(context: Context): ContextWrapper {
        val locale = Locale.forLanguageTag(selected(context).tag)
        Locale.setDefault(locale)
        val configuration = Configuration(context.resources.configuration)
        configuration.setLocale(locale)
        configuration.setLayoutDirection(locale)
        return ContextWrapper(context.createConfigurationContext(configuration))
    }
}

fun localText(fa: String, en: String, ru: String = en, zh: String = en): String =
    if (Locale.getDefault().language == AppLanguage.PERSIAN.tag) fa else en
