/*
 * SPDX-FileCopyrightText: 2026 Mazen-V500 and LinkFix contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This file is part of LinkFix.
 * LinkFix is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 */

package com.linkfix.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

private val OuterCorner = 24.dp
private val InnerCorner = 6.dp
private val SelectedPillCorner = 12.dp
private val ShadowPadding = 12.dp
private val EndMargin = 16.dp
private val VerticalGapFromAnchor = 4.dp

/**
 * Position of a group within a contiguous segmented overflow menu.
 * Outer edges stay rounded at 24 dp while facing edges tighten to 6 dp.
 */
enum class MenuGroupPosition {
    SINGLE,
    FIRST,
    MIDDLE,
    LAST;

    fun shape(): RoundedCornerShape = when (this) {
        SINGLE -> RoundedCornerShape(OuterCorner)
        FIRST -> RoundedCornerShape(
            topStart = OuterCorner,
            topEnd = OuterCorner,
            bottomStart = InnerCorner,
            bottomEnd = InnerCorner
        )
        MIDDLE -> RoundedCornerShape(InnerCorner)
        LAST -> RoundedCornerShape(
            topStart = InnerCorner,
            topEnd = InnerCorner,
            bottomStart = OuterCorner,
            bottomEnd = OuterCorner
        )
    }

    companion object {
        fun forIndex(index: Int, count: Int): MenuGroupPosition = when {
            count <= 1 -> SINGLE
            index <= 0 -> FIRST
            index >= count - 1 -> LAST
            else -> MIDDLE
        }
    }
}

private class FullWindowPositionProvider : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize
    ): IntOffset = IntOffset.Zero
}

private class TopEndMenuPositionProvider(
    private val endMarginPx: Int,
    private val verticalGapPx: Int,
    private val shadowPadPx: Int
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize
    ): IntOffset {
        val visibleWidth = (popupContentSize.width - shadowPadPx * 2).coerceAtLeast(1)
        val visibleHeight = (popupContentSize.height - shadowPadPx * 2).coerceAtLeast(1)

        val desiredVisibleX = if (layoutDirection == LayoutDirection.Rtl) {
            maxOf(endMarginPx, anchorBounds.left)
        } else {
            minOf(anchorBounds.right - visibleWidth, windowSize.width - visibleWidth - endMarginPx)
        }
        val maxX = (windowSize.width - visibleWidth - endMarginPx).coerceAtLeast(endMarginPx)
        val clampedVisibleX = desiredVisibleX.coerceIn(endMarginPx, maxX)

        val belowY = anchorBounds.bottom + verticalGapPx
        val aboveY = anchorBounds.top - visibleHeight - verticalGapPx
        val desiredVisibleY = if (belowY + visibleHeight <= windowSize.height - endMarginPx) {
            belowY
        } else {
            aboveY.coerceAtLeast(endMarginPx)
        }
        val maxY = (windowSize.height - visibleHeight - endMarginPx).coerceAtLeast(0)
        val clampedVisibleY = desiredVisibleY.coerceIn(0, maxY)

        return IntOffset(
            x = clampedVisibleX - shadowPadPx,
            y = clampedVisibleY - shadowPadPx
        )
    }
}

/**
 * Authentic Pixel Launcher / Material 3 Expressive segmented overflow menu.
 *
 * Uses a subtle full-window dim scrim behind a focusable [Popup] anchored to the
 * top-end edge of its anchor (16 dp end margin, 240 dp max width), with tight
 * 2 dp spacing between contiguous [ExpressiveMenuGroup] surfaces and spring motion
 * expanding/collapsing from the top-end corner (automatically mirrored in RTL).
 */
@Composable
fun ExpressiveDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    var mounted by remember { mutableStateOf(expanded) }
    val scale = remember { Animatable(0.84f) }
    val contentAlpha = remember { Animatable(0f) }
    val scrimAlpha = remember { Animatable(0f) }

    LaunchedEffect(expanded) {
        if (expanded) {
            mounted = true
            val expandSpring = spring<Float>(
                dampingRatio = Spring.DampingRatioLowBouncy,
                stiffness = Spring.StiffnessMediumLow
            )
            coroutineScope {
                launch { scale.animateTo(1f, animationSpec = expandSpring) }
                launch { contentAlpha.animateTo(1f, animationSpec = tween(durationMillis = 120)) }
                launch { scrimAlpha.animateTo(1f, animationSpec = tween(durationMillis = 160)) }
            }
        } else if (mounted) {
            val collapseSpring = spring<Float>(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMedium
            )
            coroutineScope {
                launch { scale.animateTo(0.88f, animationSpec = collapseSpring) }
                launch { contentAlpha.animateTo(0f, animationSpec = tween(durationMillis = 110)) }
                launch { scrimAlpha.animateTo(0f, animationSpec = tween(durationMillis = 120)) }
            }
            mounted = false
        }
    }

    if (!mounted) return

    val density = LocalDensity.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val targetScrimAlpha = if (isDark) 0.38f else 0.22f
    val scrimColor = MaterialTheme.colorScheme.scrim.copy(alpha = targetScrimAlpha * scrimAlpha.value)

    val scrimPositionProvider = remember { FullWindowPositionProvider() }
    val menuPositionProvider = remember(density) {
        with(density) {
            TopEndMenuPositionProvider(
                endMarginPx = EndMargin.roundToPx(),
                verticalGapPx = VerticalGapFromAnchor.roundToPx(),
                shadowPadPx = ShadowPadding.roundToPx()
            )
        }
    }

    // Subtle full-window dim scrim placed underneath the focusable menu popup.
    Popup(
        popupPositionProvider = scrimPositionProvider,
        properties = PopupProperties(
            focusable = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            clippingEnabled = false,
            usePlatformDefaultWidth = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(scrimColor)
        )
    }

    // Focusable segmented menu anchored tightly to the top-end of the trigger icon.
    Popup(
        popupPositionProvider = menuPositionProvider,
        onDismissRequest = onDismissRequest,
        properties = PopupProperties(
            focusable = true,
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            clippingEnabled = false,
            usePlatformDefaultWidth = false
        )
    ) {
        Column(
            modifier = modifier
                .padding(ShadowPadding)
                .widthIn(min = 196.dp, max = 240.dp)
                .width(IntrinsicSize.Max)
                .graphicsLayer {
                    scaleX = scale.value
                    scaleY = scale.value
                    alpha = contentAlpha.value.coerceIn(0f, 1f)
                    transformOrigin = TransformOrigin(
                        pivotFractionX = if (isRtl) 0f else 1f,
                        pivotFractionY = 0f
                    )
                },
            verticalArrangement = Arrangement.spacedBy(2.dp),
            content = content
        )
    }
}

/**
 * Contiguous elevated card representing one logical group inside [ExpressiveDropdownMenu].
 */
@Composable
fun ExpressiveMenuGroup(
    position: MenuGroupPosition = MenuGroupPosition.SINGLE,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        shape = position.shape(),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        tonalElevation = 6.dp,
        shadowElevation = 8.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            content = content
        )
    }
}

/**
 * Compact action row inside an [ExpressiveMenuGroup] (48–52 dp height, 16 dp horizontal
 * padding, 20 dp leading icon, 12 dp icon-label gap).
 */
@Composable
fun ExpressiveMenuItem(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    selected: Boolean = false,
    isDestructive: Boolean = false
) {
    val enabledAlpha = if (enabled) 1f else 0.38f
    val baseTextColor = when {
        selected -> MaterialTheme.colorScheme.onTertiaryContainer
        isDestructive -> MaterialTheme.colorScheme.error.copy(alpha = 0.85f)
        else -> MaterialTheme.colorScheme.onSurface
    }
    val textColor = baseTextColor.copy(alpha = baseTextColor.alpha * enabledAlpha)
    val baseIconColor = when {
        selected -> MaterialTheme.colorScheme.onTertiaryContainer
        isDestructive -> MaterialTheme.colorScheme.error.copy(alpha = 0.85f)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val iconColor = baseIconColor.copy(alpha = baseIconColor.alpha * enabledAlpha)

    val rowModifier = if (selected) {
        modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(SelectedPillCorner))
            .background(MaterialTheme.colorScheme.tertiaryContainer)
            .clickable(enabled = enabled, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 10.dp, vertical = 10.dp)
    } else {
        modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp)
    }

    Row(
        modifier = rowModifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconColor,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = textColor,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}
