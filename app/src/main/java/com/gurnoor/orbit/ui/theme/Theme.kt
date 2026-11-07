package com.gurnoor.orbit.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RippleConfiguration
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.material.ripple.RippleAlpha
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf

private val LocalColors = staticCompositionLocalOf { OrbitColors() }
private val LocalType = staticCompositionLocalOf { OrbitTypography() }
private val LocalSpacing = staticCompositionLocalOf { OrbitSpacing() }
private val LocalShapes = staticCompositionLocalOf { OrbitShapes() }
private val LocalSizes = staticCompositionLocalOf { OrbitSizes() }

/** Motion tokens: 200–300 ms, fast-out-slow-in, nothing bouncy. */
object OrbitMotion {
    const val SHORT = 200
    const val MEDIUM = 240
    const val LONG = 300
    const val RING = 400
    const val REVEAL = 600
    val Standard = FastOutSlowInEasing
    val Decelerate = CubicBezierEasing(0f, 0f, 0.2f, 1f)
}

/** Access point for tokens: `OrbitTheme.colors.textPrimary`, `OrbitTheme.spacing.md`, … */
object OrbitTheme {
    val colors: OrbitColors @Composable @ReadOnlyComposable get() = LocalColors.current
    val type: OrbitTypography @Composable @ReadOnlyComposable get() = LocalType.current
    val spacing: OrbitSpacing @Composable @ReadOnlyComposable get() = LocalSpacing.current
    val shapes: OrbitShapes @Composable @ReadOnlyComposable get() = LocalShapes.current
    val sizes: OrbitSizes @Composable @ReadOnlyComposable get() = LocalSizes.current
}

/**
 * Warm paper — the only theme. Material 3 is used as plumbing only: its colour scheme is
 * mapped onto our tokens so any stray Material widget still renders in paper and umber.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrbitTheme(content: @Composable () -> Unit) {
    val colors = OrbitColors()
    val type = OrbitTypography()
    val scheme = lightColorScheme(
        primary = colors.textPowder,
        onPrimary = colors.bgCard,
        primaryContainer = colors.accentPowderWash,
        onPrimaryContainer = colors.textOnPowder,
        secondary = colors.textSecondary,
        onSecondary = colors.bgCard,
        secondaryContainer = colors.accentPowderWash,
        onSecondaryContainer = colors.textOnPowder,
        tertiary = colors.textPowder,
        background = colors.bgBase,
        onBackground = colors.textPrimary,
        surface = colors.bgCard,
        onSurface = colors.textPrimary,
        surfaceVariant = colors.bgCardRaised,
        onSurfaceVariant = colors.textSecondary,
        surfaceContainer = colors.bgCard,
        surfaceContainerLow = colors.bgCard,
        surfaceContainerHigh = colors.bgCard,
        surfaceContainerHighest = colors.bgCardRaised,
        surfaceContainerLowest = colors.bgCard,
        surfaceTint = colors.bgCard,
        outline = colors.lineHairline,
        outlineVariant = colors.lineHairline,
        error = colors.textRacing,
        scrim = colors.textPrimary,
    )
    val materialType = Typography(
        bodyLarge = type.bodyLg,
        bodyMedium = type.bodyMd,
        bodySmall = type.caption,
        labelLarge = type.label,
        labelMedium = type.label,
        labelSmall = type.caption,
        titleLarge = type.titleLg,
        titleMedium = type.titleMd,
        titleSmall = type.titleSm,
    )
    // Soft umber ripple at ~8% instead of Material's default.
    val ripple = RippleConfiguration(
        color = colors.ripple,
        rippleAlpha = RippleAlpha(
            draggedAlpha = 0.08f,
            focusedAlpha = 0.08f,
            hoveredAlpha = 0.04f,
            pressedAlpha = 0.08f,
        ),
    )
    val selection = TextSelectionColors(
        handleColor = colors.textPowder,
        backgroundColor = colors.accentPowder.copy(alpha = 0.45f),
    )
    MaterialTheme(colorScheme = scheme, typography = materialType) {
        CompositionLocalProvider(
            LocalColors provides colors,
            LocalType provides type,
            LocalSpacing provides OrbitSpacing(),
            LocalShapes provides OrbitShapes(),
            LocalSizes provides OrbitSizes(),
            LocalRippleConfiguration provides ripple,
            LocalTextSelectionColors provides selection,
            content = content,
        )
    }
}
