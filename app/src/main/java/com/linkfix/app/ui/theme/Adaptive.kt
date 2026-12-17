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

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Lightweight Material 3 window width breakpoints supporting phones, landscape,
 * square/unfolded foldables, tablets, and multi-window layouts with zero extra dependencies.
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
