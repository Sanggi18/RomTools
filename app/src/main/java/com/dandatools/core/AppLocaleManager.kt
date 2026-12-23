package com.dandatools.core

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import java.util.Locale

object AppLocaleManager {
    private fun systemLanguage(): String =
        Resources.getSystem().configuration.locales.let { if (it.isEmpty) "en" else it.get(0).language }

    private fun locale(code: String?): Locale {
        val language = code?.takeIf { it.isNotBlank() } ?: systemLanguage()
        return Locale.forLanguageTag(if (language == "in" || language == "id") "id" else "en")
    }

    fun localize(base: Context, code: String?, configuration: Configuration): Context {
        val config = Configuration(configuration)
        config.setLocale(locale(code))
        return base.createConfigurationContext(config)
    }

    fun withNight(configuration: Configuration, dark: Boolean): Configuration = Configuration(configuration).apply {
        val night = if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        uiMode = uiMode and Configuration.UI_MODE_NIGHT_MASK.inv() or night
    }

    fun wrap(base: Context): Context {
        val code = base.getSharedPreferences(SettingsStore.PREFS, Context.MODE_PRIVATE).getString(SettingsStore.KEY_LANGUAGE, null)
        val delta = Configuration()
        delta.setLocale(locale(code))
        return base.createConfigurationContext(delta)
    }
}
