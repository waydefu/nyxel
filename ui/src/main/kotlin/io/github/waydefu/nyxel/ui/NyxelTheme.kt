package io.github.waydefu.nyxel.ui

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/** SPEC §9 palette ("夜之儀表"). Fixed colours: no dynamic colour, dark only (SPEC §1, §10). */
object NyxelColors {
    val Background = Color(0xFF0C0916)
    val Fog = Color(0xFF34196A)
    val Panel = Color(0xFF120E1F)
    val PanelRaised = Color(0xFF1B1530)
    val PanelBorder = Color(0xFF3A2F5C)
    val Text = Color(0xFFE4DEF7)
    val TextMuted = Color(0xFFA79FC9)
    val Star = Color(0xFFE9D9A6)
    val Paused = Color(0xFF5B4A8A)
    val MainGradient = Brush.linearGradient(0f to Color(0xFF4A2BD8), 0.55f to Color(0xFF7E3FEF), 1f to Color(0xFFA445D2))
    val LightGradient = Brush.linearGradient(listOf(Color(0xFFC4B2FF), Color(0xFFE8B4FF)))
    val Ring = listOf(Color(0xFF6A4BFF), Color(0xFFA86BFF), Color(0xFFE58BFF))
    val RingGradient = Brush.linearGradient(Ring)
}

private val scheme = darkColorScheme(
    // The light end of the palette: Material also uses primary as text on dark panels (dialog buttons), where the main
    // gradient's violet is only about 3:1. Filled buttons are PrimaryButton, not Material's.
    primary = Color(0xFFC4B2FF),
    onPrimary = NyxelColors.Background,
    background = NyxelColors.Background,
    onBackground = NyxelColors.Text,
    surface = NyxelColors.Panel,
    onSurface = NyxelColors.Text,
    surfaceVariant = NyxelColors.PanelRaised,
    onSurfaceVariant = NyxelColors.TextMuted,
    surfaceContainerLow = NyxelColors.Panel, // bottom sheet
    surfaceContainerHigh = NyxelColors.PanelRaised, // dialogs
    outline = NyxelColors.PanelBorder,
)

@Composable
fun NyxelTheme(content: @Composable () -> Unit) {
    val res = LocalResources.current // configuration-aware, unlike LocalContext.current.resources (lint)
    val typography = remember(res) { Typography().withFamily(NyxelFonts.family(res)) }
    // MaterialTheme also provides typography.bodyLarge as LocalTextStyle, so unstyled Text gets the family too.
    MaterialTheme(colorScheme = scheme, typography = typography) {
        // The default is black, and a container colour outside the scheme keeps it: unreadable on these backgrounds.
        CompositionLocalProvider(LocalContentColor provides NyxelColors.Text, content = content)
    }
}
