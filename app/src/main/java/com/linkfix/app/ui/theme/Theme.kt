/*
 * SPDX-FileCopyrightText: 2026 Mazen-V500 and LinkFix contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This file is part of LinkFix.
 * LinkFix is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 */

package com.linkfix.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import kotlin.math.max
import kotlin.math.min

internal val FallbackLightColors = lightColorScheme(
    primary = Color(0xFF0B57D0),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDCE6FA),
    onPrimaryContainer = Color(0xFF0B2559),
    secondary = Color(0xFF465D78),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDCE4EF),
    onSecondaryContainer = Color(0xFF1B2D42),
    tertiary = Color(0xFF7A5418),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFF6E6CA),
    onTertiaryContainer = Color(0xFF332005),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFF8F9FD),
    onBackground = Color(0xFF191C20),
    surface = Color(0xFFF8F9FD),
    onSurface = Color(0xFF191C20),
    surfaceVariant = Color(0xFFE0E2EC),
    onSurfaceVariant = Color(0xFF43474E),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF2F3F8),
    surfaceContainer = Color(0xFFECEEF3),
    surfaceContainerHigh = Color(0xFFE6E8EE),
    surfaceContainerHighest = Color(0xFFE0E2E8),
    outline = Color(0xFF74777F),
    outlineVariant = Color(0xFFC4C6D0),
    inverseSurface = Color(0xFF2E3035),
    inverseOnSurface = Color(0xFFF0F0F5),
    inversePrimary = Color(0xFFA8C7FA)
)

internal val FallbackDarkColors = darkColorScheme(
    primary = Color(0xFFA8C7FA),
    onPrimary = Color(0xFF062E6F),
    primaryContainer = Color(0xFF1B3A6B),
    onPrimaryContainer = Color(0xFFDCE8FF),
    secondary = Color(0xFFB2C5DC),
    onSecondary = Color(0xFF1E3147),
    secondaryContainer = Color(0xFF2C3A4B),
    onSecondaryContainer = Color(0xFFDAE4F2),
    tertiary = Color(0xFFDFB87A),
    onTertiary = Color(0xFF362304),
    tertiaryContainer = Color(0xFF3D311E),
    onTertiaryContainer = Color(0xFFF3DFBE),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF111318),
    onBackground = Color(0xFFE2E2E9),
    surface = Color(0xFF111318),
    onSurface = Color(0xFFE2E2E9),
    surfaceVariant = Color(0xFF43474E),
    onSurfaceVariant = Color(0xFFC4C6D0),
    surfaceContainerLowest = Color(0xFF0C0E13),
    surfaceContainerLow = Color(0xFF191C20),
    surfaceContainer = Color(0xFF1D2024),
    surfaceContainerHigh = Color(0xFF282A2F),
    surfaceContainerHighest = Color(0xFF33353A),
    outline = Color(0xFF8E9099),
    outlineVariant = Color(0xFF43474E),
    inverseSurface = Color(0xFFE2E2E9),
    inverseOnSurface = Color(0xFF2E3035),
    inversePrimary = Color(0xFF0B57D0)
)

/**
 * Restrained, high-contrast semantic caution palette for domain conflicts and
 * non-fatal warnings. Derived from the active [ColorScheme]'s surface tone so it
 * stays legible and low-glare in both Light and Dark modes regardless of whether
 * Dynamic Color is enabled or what wallpaper hue the system picks.
 */
@Immutable
data class LinkFixConflictColors(
    val bannerContainer: Color,
    val bannerBorder: Color,
    val pillContainer: Color,
    val pillBorder: Color,
    val onPill: Color,
    val accent: Color
)

private val DarkAmberSeed = Color(0xFFE3B974)
private val DarkAmberAccent = Color(0xFFE5BE7C)
private val DarkAmberOnPill = Color(0xFFF4D9A6)

private val LightAmberSeed = Color(0xFF9C6B1E)
private val LightAmberAccent = Color(0xFF7D4F0C)
private val LightAmberOnPill = Color(0xFF653E06)

fun conflictColorsFor(colorScheme: ColorScheme): LinkFixConflictColors {
    val isDark = colorScheme.surface.luminance() < 0.5f
    return if (isDark) {
        LinkFixConflictColors(
            bannerContainer = colorScheme.surfaceContainerHigh,
            bannerBorder = DarkAmberSeed.copy(alpha = 0.34f),
            pillContainer = DarkAmberSeed.copy(alpha = 0.16f)
                .compositeOver(colorScheme.surfaceContainerHigh),
            pillBorder = DarkAmberSeed.copy(alpha = 0.32f),
            onPill = DarkAmberOnPill,
            accent = DarkAmberAccent
        )
    } else {
        LinkFixConflictColors(
            bannerContainer = colorScheme.surfaceContainerLow,
            bannerBorder = LightAmberSeed.copy(alpha = 0.30f),
            pillContainer = LightAmberSeed.copy(alpha = 0.14f)
                .compositeOver(colorScheme.surfaceContainerLow),
            pillBorder = LightAmberSeed.copy(alpha = 0.28f),
            onPill = LightAmberOnPill,
            accent = LightAmberAccent
        )
    }
}

@Composable
fun rememberConflictColors(): LinkFixConflictColors =
    conflictColorsFor(MaterialTheme.colorScheme)

internal fun wcagContrastRatio(foreground: Color, background: Color): Double {
    val effectiveFg = if (foreground.alpha < 1f) foreground.compositeOver(background) else foreground
    val l1 = effectiveFg.luminance().toDouble()
    val l2 = background.luminance().toDouble()
    return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
}

@Composable
fun LinkFixTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> FallbackDarkColors
        else -> FallbackLightColors
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = LinkFixTypography,
        shapes = LinkFixShapes,
        content = content
    )
}
