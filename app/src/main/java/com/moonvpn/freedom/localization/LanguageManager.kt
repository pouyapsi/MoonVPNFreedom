package com.moonvpn.freedom.localization

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import java.util.Locale

object LanguageManager {
    private const val PREFERENCES = "moonvpn_language"
    private const val LANGUAGE_KEY = "language"

    fun selectedLanguage(context: Context): String? =
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .getString(LANGUAGE_KEY, null)
            ?.takeIf { it in supportedLanguages }

    fun select(context: Context, language: String) {
        require(language in supportedLanguages)
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .edit()
            .putString(LANGUAGE_KEY, language)
            .commit()
        Locale.setDefault(Locale.forLanguageTag(language))
    }

    fun wrap(context: Context): ContextWrapper {
        val language = selectedLanguage(context) ?: return ContextWrapper(context)
        val locale = Locale.forLanguageTag(language)
        Locale.setDefault(locale)
        val configuration = Configuration(context.resources.configuration)
        configuration.setLocale(locale)
        configuration.setLayoutDirection(locale)
        return ContextWrapper(context.createConfigurationContext(configuration))
    }
}

fun localText(
    fa: String,
    en: String,
    ru: String = en,
    zh: String = en
): String =
    when (Locale.getDefault().language) {
        "fa" -> fa
        else -> en
    }
val supportedLanguages = setOf("fa", "en")
