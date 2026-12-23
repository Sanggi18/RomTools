package com.dandatools.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.dandatools.R
import com.dandatools.ui.components.AppDialog
import com.dandatools.ui.components.TerminalSheet
import com.dandatools.ui.framework.ClassEditorScreen
import com.dandatools.ui.framework.DexScreen
import com.dandatools.ui.home.MainScreen
import com.dandatools.ui.settings.CreditsScreen
import com.dandatools.ui.settings.SettingsScreen
import com.dandatools.ui.theme.screenTransition
import com.dandatools.ui.tools.RepackImageScreen
import com.dandatools.ui.tools.RepackSuperScreen
import com.dandatools.ui.tools.ToolsScreen

@Composable
fun AppRoot(state: AppState, onGrantAccess: () -> Unit) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        AnimatedContent(targetState = state.stack.last(), transitionSpec = { screenTransition() }, label = "screen") { screen ->
            when (screen) {
                Screen.Main -> MainScreen(state)
                Screen.Settings -> SettingsScreen(state)
                Screen.Credits -> CreditsScreen(state)
                Screen.Tools -> ToolsScreen(state)
                Screen.RepackImage -> RepackImageScreen(state)
                Screen.RepackSuper -> RepackSuperScreen(state)
                Screen.Dex -> state.dex?.let { DexScreen(state, it) }
                is Screen.ClassEditor -> state.dex?.let { ClassEditorScreen(state, it, screen) }
            }
        }
        TerminalSheet(state.runner, state.project?.dir)
        if (!state.hasAccess) {
            AppDialog(
                title = stringResource(R.string.storage_access),
                onDismiss = {},
                confirm = stringResource(R.string.grant),
                onConfirm = onGrantAccess,
                dismissText = null
            ) { Text(stringResource(R.string.storage_access_message)) }
        }
    }
}
