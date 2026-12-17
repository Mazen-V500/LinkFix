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

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Lightweight Material 3 window width breakpoints with zero extra dependencies.
 */
enum class WindowWidthClass {
    /** Portrait phones and narrow split-screen panes (< 600 dp). */
    COMPACT,

    /** Landscape phones, square/unfolded foldables, and compact tablets (600–839 dp). */
    MEDIUM,

    /** Large tablets, desktop, and wide unfolded screens (>= 840 dp). */
    EXPANDED;

    val horizontalPadding: Dp
        get() = if (this == COMPACT) 16.dp else 24.dp

    companion object {
        const val MEDIUM_BREAKPOINT_DP = 600
        const val EXPANDED_BREAKPOINT_DP = 840
        val MAX_CONTENT_WIDTH: Dp = 720.dp

        fun fromWidthDp(widthDp: Int): WindowWidthClass = when {
            widthDp >= EXPANDED_BREAKPOINT_DP -> EXPANDED
            widthDp >= MEDIUM_BREAKPOINT_DP -> MEDIUM
            else -> COMPACT
        }
    }
}

/**
 * Material 3 window height breakpoints used to avoid tall collapsing headers or
 * cramped splits in phone landscape and short multi-window viewports.
 */
enum class WindowHeightClass {
    /** Phone landscape and short split-screen (< 480 dp). */
    COMPACT,

    /** Standard portrait phones, square foldables, and landscape tablets (480–899 dp). */
    MEDIUM,

    /** Tall portrait tablets and desktop monitors (>= 900 dp). */
    EXPANDED;

    companion object {
        const val MEDIUM_BREAKPOINT_DP = 480
        const val EXPANDED_BREAKPOINT_DP = 900

        fun fromHeightDp(heightDp: Int): WindowHeightClass = when {
            heightDp >= EXPANDED_BREAKPOINT_DP -> EXPANDED
            heightDp >= MEDIUM_BREAKPOINT_DP -> MEDIUM
            else -> COMPACT
        }
    }
}

/**
 * Combined width + height layout classification governing headers, two-pane splits,
 * grid thresholds, and readable max content widths across every screen shape.
 */
@Immutable
data class AdaptiveLayoutInfo(
    val widthDp: Int,
    val heightDp: Int,
    val widthClass: WindowWidthClass = WindowWidthClass.fromWidthDp(widthDp),
    val heightClass: WindowHeightClass = WindowHeightClass.fromHeightDp(heightDp)
) {
    /** True in phone landscape or short split-screen (< 480 dp). */
    val isCompactHeight: Boolean
        get() = heightClass == WindowHeightClass.COMPACT

    /** Only enable two-pane List-Detail when both width and height are genuinely spacious. */
    val canUseTwoPane: Boolean
        get() = widthDp >= TWO_PANE_MIN_WIDTH_DP && heightDp >= TWO_PANE_MIN_HEIGHT_DP

    val horizontalPadding: Dp
        get() = widthClass.horizontalPadding

    /** Comfortable centered column width for single-pane app lists. */
    val singlePaneListMaxWidth: Dp
        get() = when {
            isCompactHeight -> MAX_LANDSCAPE_CONTENT_WIDTH
            widthClass == WindowWidthClass.MEDIUM -> MAX_SQUARE_LIST_WIDTH
            else -> MAX_CONTENT_WIDTH
        }

    /**
     * Switch a single-pane list to a 2-column grid only when vertical height is not
     * cramped, the viewport is wider than a square/foldable medium pane, and inner
     * width comfortably gives each column >= 360 dp (>= 760 dp total inner width).
     */
    fun shouldUseTwoColumnGrid(innerWidthDp: Int): Boolean {
        return !isCompactHeight &&
            !canUseTwoPane &&
            widthClass == WindowWidthClass.EXPANDED &&
            innerWidthDp >= MIN_TWO_COLUMN_INNER_WIDTH_DP
    }

    companion object {
        const val TWO_PANE_MIN_WIDTH_DP = 840
        const val TWO_PANE_MIN_HEIGHT_DP = 500
        const val MIN_TWO_COLUMN_INNER_WIDTH_DP = 760
        val MIN_LIST_PANE_WIDTH: Dp = 360.dp
        val MAX_LIST_PANE_WIDTH: Dp = 440.dp
        val MAX_SQUARE_LIST_WIDTH: Dp = 640.dp
        val MAX_LANDSCAPE_CONTENT_WIDTH: Dp = 720.dp
        val MAX_CONTENT_WIDTH: Dp = 720.dp
        val MAX_SHEET_WIDTH: Dp = 560.dp

        fun from(widthDp: Int, heightDp: Int): AdaptiveLayoutInfo =
            AdaptiveLayoutInfo(widthDp = widthDp, heightDp = heightDp)
    }
}
