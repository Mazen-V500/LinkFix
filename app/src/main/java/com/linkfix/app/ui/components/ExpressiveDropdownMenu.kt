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

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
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

private class ScrubTarget(
    var boundsOnScreen: Rect,
    var coordinates: LayoutCoordinates?,
    var enabled: Boolean,
    var onClick: () -> Unit
) {
    fun currentScreenBounds(): Rect {
        val coords = coordinates
        if (coords != null && coords.isAttached) {
            val topLeft = coords.positionOnScreen()
            val bottomRight = coords.localToScreen(
                Offset(coords.size.width.toFloat(), coords.size.height.toFloat())
            )
            return Rect(topLeft, bottomRight)
        }
        return boundsOnScreen
    }
}

/**
 * Coordinates tap-to-open and press-drag-release menu scrubbing between an
 * [ExpressiveMenuAnchor] and an [ExpressiveDropdownMenu] across separate Android Windows
 * using absolute screen coordinates.
 */
@Stable
class ExpressiveMenuScrubState {
    var expanded by mutableStateOf(false)
        internal set
    var isDragScrubbing by mutableStateOf(false)
        internal set
    var hoveredItemId by mutableStateOf<Any?>(null)
        internal set
    internal var anchorScreenPos: Offset = Offset.Zero

    private val targets = LinkedHashMap<Any, ScrubTarget>()

    fun openByTap() {
        isDragScrubbing = false
        hoveredItemId = null
        expanded = true
    }

    fun toggleByTap() {
        if (expanded) dismiss() else openByTap()
    }

    internal fun startDragScrub() {
        hoveredItemId = null
        isDragScrubbing = true
        expanded = true
    }

    internal fun finishDragScrub() {
        val target = hoveredItemId?.let { targets[it] }?.takeIf { it.enabled }
        hoveredItemId = null
        isDragScrubbing = false
        expanded = false
        target?.onClick?.invoke()
    }

    internal fun cancelDragScrub() {
        hoveredItemId = null
        isDragScrubbing = false
        expanded = false
    }

    fun dismiss() {
        hoveredItemId = null
        isDragScrubbing = false
        expanded = false
    }

    internal fun registerOrUpdate(
        id: Any,
        coordinates: LayoutCoordinates,
        enabled: Boolean,
        onClick: () -> Unit
    ) {
        if (!coordinates.isAttached) return
        val rect = Rect(coordinates.positionOnScreen(), coordinates.size.toSize())
        val existing = targets[id]
        if (existing != null) {
            existing.boundsOnScreen = rect
            existing.coordinates = coordinates
            existing.enabled = enabled
            existing.onClick = onClick
        } else {
            targets[id] = ScrubTarget(
                boundsOnScreen = rect,
                coordinates = coordinates,
                enabled = enabled,
                onClick = onClick
            )
        }
    }

    internal fun updateMetadata(id: Any, enabled: Boolean, onClick: () -> Unit) {
        targets[id]?.let {
            it.enabled = enabled
            it.onClick = onClick
        }
    }

    internal fun unregister(id: Any) {
        targets.remove(id)
        if (hoveredItemId == id) {
            hoveredItemId = null
        }
    }

    /**
     * Updates [hoveredItemId] from an absolute screen coordinate and returns `true`
     * only when the pointer moves onto a different enabled menu item.
     */
    internal fun updateHover(fingerScreenPos: Offset): Boolean {
        val hit = targets.entries.firstOrNull { (_, target) ->
            target.enabled && target.currentScreenBounds().contains(fingerScreenPos)
        }?.key
        val changedToNewItem = hit != null && hit != hoveredItemId
        hoveredItemId = hit
        return changedToNewItem
    }
}

@Composable
fun rememberExpressiveMenuScrubState(): ExpressiveMenuScrubState =
    remember { ExpressiveMenuScrubState() }

private val LocalExpressiveMenuScrubState = compositionLocalOf<ExpressiveMenuScrubState?> { null }

private fun performScrubTick(view: View) {
    val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
    } else {
        HapticFeedbackConstants.CLOCK_TICK
    }
    view.performHapticFeedback(constant)
}

/**
 * Interactive 48 dp icon button anchor that supports both normal tap-to-open and
 * press-hold/drag-release menu scrubbing for a sibling [ExpressiveDropdownMenu].
 */
@Composable
fun ExpressiveMenuAnchor(
    scrubState: ExpressiveMenuScrubState,
    icon: ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    val interactionSource = remember { MutableInteractionSource() }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(48.dp)
            .onGloballyPositioned { coords ->
                if (coords.isAttached) {
                    scrubState.anchorScreenPos = coords.positionOnScreen()
                }
            }
            .clip(CircleShape)
            .indication(interactionSource, ripple(bounded = false, radius = 20.dp))
            .semantics(mergeDescendants = true) {
                this.contentDescription = contentDescription
                role = Role.Button
                onClick {
                    scrubState.toggleByTap()
                    true
                }
            }
            .pointerInput(scrubState, view) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val press = PressInteraction.Press(down.position)
                    interactionSource.tryEmit(press)
                    var pressFinished = false

                    try {
                        if (scrubState.expanded) {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Main)
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    scrubState.dismiss()
                                    break
                                }
                            }
                            return@awaitEachGesture
                        }

                        var scrubbing = false
                        var releasedCleanly = false
                        var canceled = false
                        var lastPosition = down.position
                        val touchSlop = viewConfiguration.touchSlop
                        val longPressTimeout = viewConfiguration.longPressTimeoutMillis

                        val timedOut = withTimeoutOrNull(longPressTimeout) {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Main)
                                val change = event.changes.firstOrNull { it.id == down.id } ?: run {
                                    canceled = true
                                    return@withTimeoutOrNull Unit
                                }
                                lastPosition = change.position
                                if (!change.pressed) {
                                    if (change.changedToUp()) {
                                        releasedCleanly = true
                                        change.consume()
                                    } else {
                                        canceled = true
                                    }
                                    return@withTimeoutOrNull Unit
                                }
                                if (change.isConsumed) {
                                    canceled = true
                                    return@withTimeoutOrNull Unit
                                }
                                if ((change.position - down.position).getDistance() > touchSlop) {
                                    change.consume()
                                    scrubbing = true
                                    return@withTimeoutOrNull Unit
                                }
                            }
                        } == null

                        if (timedOut) {
                            scrubbing = true
                        }

                        if (scrubbing) {
                            scrubState.startDragScrub()
                            if (scrubState.updateHover(scrubState.anchorScreenPos + lastPosition)) {
                                performScrubTick(view)
                            }
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Main)
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    if (change.changedToUp()) {
                                        change.consume()
                                        interactionSource.tryEmit(PressInteraction.Release(press))
                                        pressFinished = true
                                        scrubState.finishDragScrub()
                                    } else {
                                        scrubState.cancelDragScrub()
                                    }
                                    break
                                }
                                change.consume()
                                if (scrubState.updateHover(scrubState.anchorScreenPos + change.position)) {
                                    performScrubTick(view)
                                }
                            }
                        } else if (releasedCleanly && !canceled) {
                            interactionSource.tryEmit(PressInteraction.Release(press))
                            pressFinished = true
                            scrubState.openByTap()
                        }
                    } finally {
                        if (!pressFinished) {
                            interactionSource.tryEmit(PressInteraction.Cancel(press))
                        }
                        if (scrubState.isDragScrubbing) {
                            scrubState.cancelDragScrub()
                        }
                    }
                }
            }
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = LocalContentColor.current
        )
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
 * Uses a subtle full-window dim scrim behind a [Popup] anchored to the top-end edge of
 * its anchor (16 dp end margin, 240 dp max width), with tight 2 dp spacing between
 * contiguous [ExpressiveMenuGroup] surfaces and spring motion expanding/collapsing from
 * the top-end corner (automatically mirrored in RTL).
 *
 * When [scrubState] is in drag-scrubbing mode, the popup remains non-focusable so Android
 * does not cancel the active pointer stream on the anchor window.
 */
@Composable
fun ExpressiveDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    scrubState: ExpressiveMenuScrubState? = null,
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
    val targetScrimAlpha = if (isDark) 0.40f else 0.22f
    val scrimColor = MaterialTheme.colorScheme.scrim.copy(alpha = targetScrimAlpha * scrimAlpha.value)
    val isScrubbing = scrubState?.isDragScrubbing == true
    val popupFocusable = expanded && !isScrubbing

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

    // Subtle full-window dim scrim placed underneath the menu popup.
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

    // Segmented menu anchored tightly to the top-end of the trigger icon.
    Popup(
        popupPositionProvider = menuPositionProvider,
        onDismissRequest = onDismissRequest,
        properties = PopupProperties(
            focusable = popupFocusable,
            dismissOnBackPress = popupFocusable,
            dismissOnClickOutside = popupFocusable,
            clippingEnabled = false,
            usePlatformDefaultWidth = false
        )
    ) {
        CompositionLocalProvider(LocalExpressiveMenuScrubState provides scrubState) {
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
}

/**
 * Contiguous elevated card representing one logical group inside [ExpressiveDropdownMenu].
 */
@Composable
fun ExpressiveMenuGroup(
    modifier: Modifier = Modifier,
    position: MenuGroupPosition = MenuGroupPosition.SINGLE,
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
 * padding, 20 dp leading icon, 12 dp icon-label gap). Automatically registers its
 * screen-coordinate bounds with a parent [ExpressiveMenuScrubState] when present.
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
    val scrubState = LocalExpressiveMenuScrubState.current
    val itemId = remember { Any() }
    val currentEnabled by rememberUpdatedState(enabled)
    val currentOnClick by rememberUpdatedState(onClick)

    if (scrubState != null) {
        DisposableEffect(scrubState, itemId) {
            onDispose { scrubState.unregister(itemId) }
        }
        LaunchedEffect(scrubState, itemId, enabled) {
            scrubState.updateMetadata(itemId, enabled) { currentOnClick() }
        }
    }

    val isHovered = scrubState?.isDragScrubbing == true &&
        scrubState.hoveredItemId == itemId &&
        enabled
    val enabledAlpha = if (enabled) 1f else 0.38f

    val baseTextColor = when {
        isHovered || selected -> MaterialTheme.colorScheme.onSecondaryContainer
        isDestructive -> MaterialTheme.colorScheme.error.copy(alpha = 0.85f)
        else -> MaterialTheme.colorScheme.onSurface
    }
    val textColor = baseTextColor.copy(alpha = baseTextColor.alpha * enabledAlpha)

    val baseIconColor = when {
        isHovered || selected -> MaterialTheme.colorScheme.onSecondaryContainer
        isDestructive -> MaterialTheme.colorScheme.error.copy(alpha = 0.85f)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val iconColor = baseIconColor.copy(alpha = baseIconColor.alpha * enabledAlpha)

    val targetHighlight = if (isHovered || selected) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        Color.Transparent
    }
    val highlightColor by animateColorAsState(
        targetValue = targetHighlight,
        animationSpec = tween(durationMillis = 80),
        label = "menu_item_highlight"
    )

    val boundsModifier = if (scrubState != null) {
        Modifier.onGloballyPositioned { coords ->
            scrubState.registerOrUpdate(
                id = itemId,
                coordinates = coords,
                enabled = currentEnabled,
                onClick = { currentOnClick() }
            )
        }
    } else {
        Modifier
    }

    val rowModifier = if (selected && !isHovered) {
        modifier
            .then(boundsModifier)
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(SelectedPillCorner))
            .background(highlightColor)
            .clickable(enabled = enabled, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 10.dp, vertical = 10.dp)
    } else {
        modifier
            .then(boundsModifier)
            .fillMaxWidth()
            .background(highlightColor)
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
            fontWeight = if (selected || isHovered) FontWeight.SemiBold else FontWeight.Medium,
            color = textColor,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}
