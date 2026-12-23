package com.dandatools.ui.theme

import android.app.Activity
import android.graphics.drawable.ColorDrawable
import android.os.Build
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

private fun blend(base: Color, overlay: Color, amount: Float): Color = Color(
    red = base.red + (overlay.red - base.red) * amount,
    green = base.green + (overlay.green - base.green) * amount,
    blue = base.blue + (overlay.blue - base.blue) * amount
)

private fun darkColors(source: ColorScheme): ColorScheme = source.copy(
    background = Color(0xFF111215),
    surface = Color(0xFF131418),
    surfaceVariant = blend(Color(0xFF22232A), source.primary, 0.06f),
    surfaceContainer = blend(Color(0xFF1C1D22), source.primary, 0.05f),
    surfaceContainerHigh = blend(Color(0xFF24252C), source.primary, 0.08f),
    surfaceContainerHighest = blend(Color(0xFF2E2F38), source.primary, 0.12f),
    surfaceContainerLow = Color(0xFF16171B),
    onBackground = Color(0xFFF1F1F5),
    onSurface = Color(0xFFF1F1F5),
    onSurfaceVariant = Color(0xFFA1A1AA),
    outline = Color(0xFF383944),
    outlineVariant = Color(0xFF262730)
)

private fun lightColors(source: ColorScheme): ColorScheme = source.copy(
    background = Color(0xFFF8F9FC),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFE8EBF2),
    surfaceContainer = Color(0xFFF0F2F7),
    surfaceContainerHigh = Color(0xFFE5E8F0),
    surfaceContainerHighest = Color(0xFFDBDFEA),
    surfaceContainerLow = Color(0xFFF5F6FA),
    onBackground = Color(0xFF14161C),
    onSurface = Color(0xFF14161C),
    onSurfaceVariant = Color(0xFF5E6472),
    outline = Color(0xFF94A3B8),
    outlineVariant = Color(0xFFCBD5E1)
)

fun appColors(source: ColorScheme, dark: Boolean): ColorScheme = if (dark) darkColors(source) else lightColors(source)

fun fallbackColors(dark: Boolean): ColorScheme {
    val accent = if (dark) Color(0xFF64B5F6) else Color(0xFF1976D2)
    val base = if (dark) Color(0xFF18181C) else Color.White
    val on = if (dark) Color.Black else Color.White
    return (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = accent,
        onPrimary = on,
        primaryContainer = blend(base, accent, if (dark) 0.35f else 0.18f),
        onPrimaryContainer = if (dark) Color.White else Color(0xFF0D3C61),
        secondary = accent,
        onSecondary = on,
        secondaryContainer = blend(base, accent, if (dark) 0.28f else 0.16f),
        onSecondaryContainer = if (dark) Color(0xFFF1F1F5) else Color(0xFF0D3C61)
    )
}

private val base = Typography()

val AppTypography = base.copy(
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 24.sp, letterSpacing = 0.sp),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp, letterSpacing = 0.sp),
    titleSmall = base.titleSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 18.sp, letterSpacing = 0.sp),
    bodyLarge = base.bodyLarge.copy(fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 20.sp, letterSpacing = 0.sp),
    bodyMedium = base.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.sp),
    bodySmall = base.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.sp),
    labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 18.sp, letterSpacing = 0.sp),
    labelMedium = base.labelMedium.copy(fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.sp),
    labelSmall = base.labelSmall.copy(fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 0.sp)
)

@Composable
fun RomToolsTheme(darkTheme: Boolean, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val colors = remember(darkTheme, context) {
        val source = when {
            Build.VERSION.SDK_INT < Build.VERSION_CODES.S -> fallbackColors(darkTheme)
            darkTheme -> dynamicDarkColorScheme(context)
            else -> dynamicLightColorScheme(context)
        }
        appColors(source, darkTheme)
    }
    val view = LocalView.current
    val background = colors.background.toArgb()
    SideEffect {
        view.isForceDarkAllowed = false
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        if ((window.decorView.background as? ColorDrawable)?.color != background) window.decorView.setBackgroundColor(background)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            if (isAppearanceLightStatusBars == darkTheme) isAppearanceLightStatusBars = !darkTheme
            if (isAppearanceLightNavigationBars == darkTheme) isAppearanceLightNavigationBars = !darkTheme
        }
    }
    CompositionLocalProvider(LocalOverscrollFactory provides null) {
        MaterialTheme(colorScheme = colors, typography = AppTypography, content = content)
    }
}
