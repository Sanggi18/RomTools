package com.dandatools.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.Handyman
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dandatools.R
import com.dandatools.ui.AppState
import com.dandatools.ui.Screen
import com.dandatools.ui.components.SquareButton
import com.dandatools.ui.framework.FrameworkPage
import com.dandatools.ui.theme.Dimens
import kotlinx.coroutines.launch

@Composable
fun MainScreen(state: AppState) {
    val scope = rememberCoroutineScope()
    val pager = rememberPagerState(initialPage = state.tab) { 2 }
    LaunchedEffect(pager.currentPage) { state.tab = pager.currentPage }
    Box(modifier = Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
        Column(modifier = Modifier.widthIn(max = Dimens.maxWidth).fillMaxSize()) {
            Box(modifier = Modifier.padding(start = Dimens.screen, top = Dimens.gap, end = Dimens.screen, bottom = Dimens.item)) { Header(state) }
            HorizontalPager(state = pager, modifier = Modifier.weight(1f).fillMaxWidth()) { page ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(start = Dimens.screen, top = Dimens.item, end = Dimens.screen, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(Dimens.screen)
                ) { if (page == 0) HomePage(state) else FrameworkPage(state) }
            }
        }
        FloatingBar(
            selected = pager.targetPage,
            onSelect = { scope.launch { pager.animateScrollToPage(it) } },
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp)
        )
    }
}

@Composable
private fun Header(state: AppState) {
    val settings by state.settings.settings.collectAsStateWithLifecycle()
    val colors = MaterialTheme.colorScheme
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        HeaderPill(text = stringResource(R.string.app_title), color = colors.surfaceContainer, content = colors.onSurface, icon = Icons.Rounded.Handyman)
        Spacer(Modifier.weight(1f))
        HeaderPill(
            text = stringResource(if (settings.rootEnabled) R.string.badge_root else R.string.badge_non_root),
            color = if (settings.rootEnabled) colors.primaryContainer else colors.surfaceContainer,
            content = if (settings.rootEnabled) colors.onPrimaryContainer else colors.onSurfaceVariant
        )
        Spacer(Modifier.width(Dimens.item))
        SquareButton(Icons.Rounded.Settings, stringResource(R.string.settings), onClick = { state.open(Screen.Settings) })
    }
}

@Composable
private fun HeaderPill(text: String, color: Color, content: Color, icon: ImageVector? = null) {
    Surface(shape = RoundedCornerShape(Dimens.button), color = color, contentColor = content, modifier = Modifier.height(Dimens.control)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 20.dp)) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(Dimens.mark))
                Spacer(Modifier.width(Dimens.item))
            }
            Text(text = text, style = MaterialTheme.typography.titleMedium, maxLines = 1)
        }
    }
}

@Composable
private fun FloatingBar(selected: Int, onSelect: (Int) -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(24.dp), color = colors.surfaceContainerHighest, modifier = modifier) {
        Row(modifier = Modifier.padding(6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(
                Icons.Rounded.Home to stringResource(R.string.home),
                Icons.Rounded.DataObject to stringResource(R.string.framework_tools)
            ).forEachIndexed { index, (icon, label) ->
                val active = index == selected
                Surface(
                    onClick = { onSelect(index) },
                    shape = RoundedCornerShape(18.dp),
                    color = if (active) colors.primary else Color.Transparent,
                    contentColor = if (active) colors.onPrimary else colors.onSurfaceVariant,
                    modifier = Modifier.height(46.dp)
                ) {
                    Row(modifier = Modifier.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(icon, contentDescription = label, modifier = Modifier.size(22.dp))
                        AnimatedVisibility(visible = active) {
                            Text(text = label, style = MaterialTheme.typography.labelLarge, maxLines = 1, modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
            }
        }
    }
}
