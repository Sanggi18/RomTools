package com.dandatools.ui.settings

import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dandatools.R
import com.dandatools.core.ThemeMode
import com.dandatools.ui.AppState
import com.dandatools.ui.Screen
import com.dandatools.ui.components.ActionRow
import com.dandatools.ui.components.AppDialog
import com.dandatools.ui.components.AppSwitch
import com.dandatools.ui.components.CardGroup
import com.dandatools.ui.components.ChildScreen
import com.dandatools.ui.components.ItemPosition
import com.dandatools.ui.components.SelectRow
import com.dandatools.ui.components.positionOf
import com.dandatools.ui.theme.Dimens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(state: AppState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by state.settings.settings.collectAsStateWithLifecycle()
    var languageDialog by remember { mutableStateOf(false) }

    fun toggleRoot(enabled: Boolean) {
        if (state.runner.isRunning) return
        if (!enabled) {
            state.settings.setRootEnabled(false)
            return
        }
        scope.launch {
            val granted = withContext(Dispatchers.IO) { state.runner.requestRoot() }
            state.settings.setRootEnabled(granted)
            if (!granted) Toast.makeText(context, context.getString(R.string.root_denied), Toast.LENGTH_SHORT).show()
        }
    }

    ChildScreen(title = stringResource(R.string.settings), onBack = state::back) {
        ActionRow(
            position = ItemPosition.SINGLE,
            icon = Icons.Rounded.AdminPanelSettings,
            title = stringResource(R.string.root_mode),
            subtitle = stringResource(if (settings.rootEnabled) R.string.root_mode_on else R.string.root_mode_off),
            highlighted = settings.rootEnabled,
            onClick = { toggleRoot(!settings.rootEnabled) }
        ) { AppSwitch(settings.rootEnabled, ::toggleRoot) }

        CardGroup {
            listOf(
                Triple(ThemeMode.SYSTEM, R.string.follow_system, Icons.Rounded.BrightnessAuto),
                Triple(ThemeMode.LIGHT, R.string.light_mode, Icons.Rounded.LightMode),
                Triple(ThemeMode.DARK, R.string.dark_mode, Icons.Rounded.DarkMode)
            ).forEachIndexed { index, (mode, label, icon) ->
                SelectRow(
                    position = positionOf(index, 3),
                    label = stringResource(label),
                    icon = icon,
                    selected = settings.themeMode == mode,
                    onClick = { state.settings.setThemeMode(mode) }
                )
            }
        }

        ActionRow(
            position = ItemPosition.SINGLE,
            icon = Icons.Rounded.Language,
            title = stringResource(R.string.language),
            subtitle = languageName(settings.languageCode),
            onClick = { languageDialog = true }
        )

        ActionRow(
            position = ItemPosition.SINGLE,
            icon = Icons.Rounded.Favorite,
            title = stringResource(R.string.credit),
            subtitle = stringResource(R.string.credit_detail),
            opensScreen = true,
            onClick = { state.open(Screen.Credits) }
        )
    }

    if (languageDialog) {
        AppDialog(title = stringResource(R.string.language), onDismiss = { languageDialog = false }, dismissText = null) {
            CardGroup {
                listOf(null, "in", "en").forEachIndexed { index, code ->
                    SelectRow(
                        position = positionOf(index, 3),
                        label = languageName(code),
                        selected = settings.languageCode == code,
                        cornerRadius = Dimens.dialogCard,
                        inDialog = true,
                        onClick = {
                            state.settings.setLanguage(code)
                            languageDialog = false
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun languageName(code: String?): String = stringResource(
    when (code) {
        "in" -> R.string.indonesian
        "en" -> R.string.english
        else -> R.string.follow_system
    }
)
