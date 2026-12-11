package com.omnishare.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

object OmniShareColors {
    val ObsidianBg = Color(0xFF0A0B0E)
    val ObsidianSurface = Color(0xFF13161E)
    val ObsidianCard = Color(0xFF161A24)
    val ObsidianElevated = Color(0xFF1D222E)
    val ObsidianBorder = Color(0xFF262B38)

    val GoldPrimary = Color(0xFFF5B700)
    val GoldDeep = Color(0xFFCA8A04)
    val GoldLightText = Color(0xFFFDE047)
    val GoldTintBg = Color(0x28F5B700)
    val GoldBorder = Color(0x52F5B700)

    val LimeSecondary = Color(0xFFA3E635)
    val LimeDeep = Color(0xFF65A30D)
    val LimeLightText = Color(0xFFBEF264)
    val LimeTintBg = Color(0x24A3E635)
    val LimeBorder = Color(0x52A3E635)

    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFF94A3B8)
    val ErrorRed = Color(0xFFF87171)

    val GoldHeroBrush = Brush.linearGradient(listOf(GoldPrimary, GoldDeep))
    val LimeHeroBrush = Brush.linearGradient(listOf(LimeSecondary, LimeDeep))
    val GoldLimeHorizontalBrush = Brush.horizontalGradient(listOf(GoldPrimary, LimeSecondary))
}

private val DarkColors = darkColorScheme(
    primary = OmniShareColors.GoldPrimary,
    onPrimary = OmniShareColors.ObsidianBg,
    primaryContainer = Color(0xFF332605),
    onPrimaryContainer = OmniShareColors.GoldLightText,
    secondary = OmniShareColors.LimeSecondary,
    onSecondary = OmniShareColors.ObsidianBg,
    secondaryContainer = Color(0xFF1E2B0A),
    onSecondaryContainer = OmniShareColors.LimeLightText,
    tertiary = OmniShareColors.GoldLightText,
    onTertiary = OmniShareColors.ObsidianBg,
    background = OmniShareColors.ObsidianBg,
    onBackground = OmniShareColors.TextPrimary,
    surface = OmniShareColors.ObsidianSurface,
    onSurface = OmniShareColors.TextPrimary,
    surfaceVariant = OmniShareColors.ObsidianCard,
    onSurfaceVariant = OmniShareColors.TextSecondary,
    outline = OmniShareColors.ObsidianBorder,
    error = OmniShareColors.ErrorRed
)

private val LightColors = lightColorScheme(
    primary = Color(0xFFB47800),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFEF08A),
    onPrimaryContainer = Color(0xFF281A00),
    secondary = Color(0xFF4D7C0F),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFECFCCB),
    onSecondaryContainer = Color(0xFF1A2E05),
    tertiary = Color(0xFFD97706),
    background = Color(0xFFF8FAFC),
    onBackground = Color(0xFF0F172A),
    surface = Color.White,
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFF1F5F9),
    onSurfaceVariant = Color(0xFF475569)
)

@Composable
fun OmniShareTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColors
        else -> LightColors
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}
