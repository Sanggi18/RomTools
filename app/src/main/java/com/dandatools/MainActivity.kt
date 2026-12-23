package com.dandatools

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ComponentCallbacks
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dandatools.core.AppLocaleManager
import com.dandatools.core.ThemeMode
import com.dandatools.ui.AppRoot
import com.dandatools.ui.AppState
import com.dandatools.ui.theme.RomToolsTheme

class MainActivity : ComponentActivity() {
    private val state: AppState get() = (application as RomToolsApp).state
    private var asked = false
    private var notified = false
    private var systemDark by mutableStateOf(false)

    private val configCallbacks = object : ComponentCallbacks {
        override fun onConfigurationChanged(newConfig: Configuration) = updateSystemDark(newConfig)

        @Deprecated("Deprecated in Java")
        override fun onLowMemory() = Unit
    }

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(AppLocaleManager.wrap(base))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        asked = savedInstanceState != null
        notified = asked
        val transparent = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = transparent, navigationBarStyle = transparent)
        applyTransparentBars()
        updateSystemDark(resources.configuration)
        application.registerComponentCallbacks(configCallbacks)
        setContent {
            val settings by state.settings.settings.collectAsStateWithLifecycle()
            val dark = when (settings.themeMode) {
                ThemeMode.SYSTEM -> systemDark
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            val configuration = LocalConfiguration.current
            val stable = AppLocaleManager.withNight(configuration, false)
            val localized = remember(settings.languageCode, stable) { AppLocaleManager.localize(this, settings.languageCode, stable) }
            val themed = remember(localized, dark) { AppLocaleManager.withNight(localized.resources.configuration, dark) }
            CompositionLocalProvider(
                LocalContext provides localized,
                LocalConfiguration provides themed,
                LocalActivityResultRegistryOwner provides this,
                LocalOnBackPressedDispatcherOwner provides this
            ) {
                RomToolsTheme(dark) {
                    AppRoot(state, onGrantAccess = ::requestAccess)
                }
            }
        }
    }

    private fun updateSystemDark(config: Configuration) {
        val night = config.uiMode and Configuration.UI_MODE_NIGHT_MASK
        if (night != Configuration.UI_MODE_NIGHT_UNDEFINED) systemDark = night == Configuration.UI_MODE_NIGHT_YES
    }

    @Suppress("DEPRECATION")
    private fun applyTransparentBars() {
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        window.isStatusBarContrastEnforced = false
        window.isNavigationBarContrastEnforced = false
        window.decorView.isForceDarkAllowed = false
        findViewById<View>(android.R.id.content)?.isForceDarkAllowed = false
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        updateSystemDark(newConfig)
        super.onConfigurationChanged(newConfig)
        applyTransparentBars()
        window.decorView.post { applyTransparentBars() }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyTransparentBars()
    }

    override fun onDestroy() {
        application.unregisterComponentCallbacks(configCallbacks)
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        updateSystemDark(resources.configuration)
        applyTransparentBars()
        state.refresh()
        if (!state.hasAccess && !asked) {
            asked = true
            requestAccess()
        } else if (state.hasAccess && !notified && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notified = true
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
        }
    }

    private fun requestAccess() {
        val direct = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName"))
        try {
            startActivity(direct)
        } catch (e: ActivityNotFoundException) {
            runCatching { startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
        }
    }
}
