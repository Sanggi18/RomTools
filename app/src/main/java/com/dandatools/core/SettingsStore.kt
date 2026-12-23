package com.dandatools.core

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode { SYSTEM, LIGHT, DARK }

data class SettingsState(
    val themeMode: ThemeMode,
    val languageCode: String?,
    val rootEnabled: Boolean,
    val project: String?,
    val recentFiles: List<String>
)

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(
        SettingsState(
            themeMode = runCatching { ThemeMode.valueOf(prefs.getString("theme_mode", null) ?: "SYSTEM") }.getOrDefault(ThemeMode.SYSTEM),
            languageCode = prefs.getString(KEY_LANGUAGE, null),
            rootEnabled = prefs.getBoolean("root_enabled", false),
            project = prefs.getString("project", null),
            recentFiles = prefs.getString("recent_files", null).orEmpty().split("\n").filter { it.isNotEmpty() }
        )
    )
    val settings: StateFlow<SettingsState> = _settings.asStateFlow()

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString("theme_mode", mode.name).apply()
        _settings.value = _settings.value.copy(themeMode = mode)
    }

    fun setLanguage(code: String?) {
        prefs.edit().putString(KEY_LANGUAGE, code).apply()
        _settings.value = _settings.value.copy(languageCode = code)
    }

    fun setRootEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("root_enabled", enabled).apply()
        _settings.value = _settings.value.copy(rootEnabled = enabled)
    }

    fun setProject(name: String?) {
        prefs.edit().putString("project", name).apply()
        _settings.value = _settings.value.copy(project = name)
    }

    fun setRecentFiles(files: List<String>) {
        prefs.edit().putString("recent_files", files.joinToString("\n")).apply()
        _settings.value = _settings.value.copy(recentFiles = files)
    }

    companion object {
        const val PREFS = "settings"
        const val KEY_LANGUAGE = "app_language"
    }
}
