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
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

private class ScrubTarget(
    var boundsOnScreen: Rect,
    var coordinates: LayoutCoordinates?,
    var enabled: Boolean,
    var onClick: () -> Unit
) {
    fun currentScreenBounds(): Rect {
        val coords = coordinates
        if (coords != null && coords.isAttached) {
            return Rect(
                topLeft = coords.positionOnScreen(),
                bottomRight = coords.localToScreen(
                    Offset(coords.size.width.toFloat(), coords.size.height.toFloat())
                )
            )
        }
        return boundsOnScreen
    }
}

/**
 * Coordinates tap-to-open and press-drag-release menu scrubbing between a [MenuScrubAnchor]
 * and items rendered inside an official Material 3 `DropdownMenuPopup`.
 *
 * A custom gesture helper is required here because Jetpack Compose Material 3 does not
 * natively provide press-drag-release menu scrubbing across `DropdownMenuPopup`'s separate
 * Android window. Coordinates are tracked in absolute screen space (`positionOnScreen` /
 * `localToScreen`), and callers must keep `PopupProperties(focusable = expanded && !isDragScrubbing)`
 * so Android does not cancel the anchor's active pointer stream when the popup appears.
 */
@Stable
class MenuScrubState {
    var expanded by mutableStateOf(false)
        internal set
    var isDragScrubbing by mutableStateOf(false)
        internal set
    var hoveredItemId by mutableStateOf<Any?>(null)
        internal set
    internal var anchorScreenPos: Offset = Offset.Zero

    private val targets = LinkedHashMap<Any, ScrubTarget>()

    val popupFocusable: Boolean
        get() = expanded && !isDragScrubbing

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

    fun isHovered(itemId: Any): Boolean = isDragScrubbing && hoveredItemId == itemId

    internal fun registerOrUpdate(
        id: Any,
        coordinates: LayoutCoordinates,
        enabled: Boolean,
        onClick: () -> Unit
    ) {
        if (!coordinates.isAttached) return
        val rect = Rect(
            topLeft = coordinates.positionOnScreen(),
            bottomRight = coordinates.localToScreen(
                Offset(coordinates.size.width.toFloat(), coordinates.size.height.toFloat())
            )
        )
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
fun rememberMenuScrubState(): MenuScrubState = remember { MenuScrubState() }

/**
 * Registers an official `DropdownMenuItem`'s screen-coordinate bounds with [scrubState]
 * so drag-scrubbing highlights and activates it on release.
 */
fun Modifier.menuScrubTarget(
    scrubState: MenuScrubState,
    itemId: Any,
    enabled: Boolean,
    onClick: () -> Unit
): Modifier = this then MenuScrubTargetElement(
    scrubState = scrubState,
    itemId = itemId,
    enabled = enabled,
    onClick = onClick
)

private class MenuScrubTargetElement(
    private val scrubState: MenuScrubState,
    private val itemId: Any,
    private val enabled: Boolean,
    private val onClick: () -> Unit
) : ModifierNodeElement<MenuScrubTargetNode>() {
    override fun create(): MenuScrubTargetNode =
        MenuScrubTargetNode(scrubState, itemId, enabled, onClick)

    override fun update(node: MenuScrubTargetNode) {
        node.updateTarget(scrubState, itemId, enabled, onClick)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "menuScrubTarget"
        properties["itemId"] = itemId
        properties["enabled"] = enabled
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is MenuScrubTargetElement) return false
        return scrubState === other.scrubState &&
            itemId == other.itemId &&
            enabled == other.enabled &&
            onClick === other.onClick
    }

    override fun hashCode(): Int {
        var result = System.identityHashCode(scrubState)
        result = 31 * result + itemId.hashCode()
        result = 31 * result + enabled.hashCode()
        result = 31 * result + System.identityHashCode(onClick)
        return result
    }
}

private class MenuScrubTargetNode(
    private var scrubState: MenuScrubState,
    private var itemId: Any,
    private var enabled: Boolean,
    private var onClick: () -> Unit
) : Modifier.Node(), GlobalPositionAwareModifierNode {
    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        scrubState.registerOrUpdate(itemId, coordinates, enabled, onClick)
    }

    fun updateTarget(
        newState: MenuScrubState,
        newItemId: Any,
        newEnabled: Boolean,
        newOnClick: () -> Unit
    ) {
        if (scrubState !== newState || itemId != newItemId) {
            scrubState.unregister(itemId)
        }
        scrubState = newState
        itemId = newItemId
        enabled = newEnabled
        onClick = newOnClick
        scrubState.updateMetadata(itemId, enabled, onClick)
    }

    override fun onDetach() {
        scrubState.unregister(itemId)
    }
}

private fun performScrubTick(view: View) {
    val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
    } else {
        HapticFeedbackConstants.CLOCK_TICK
    }
    view.performHapticFeedback(constant)
}

/**
 * 48 dp icon-button anchor supporting both standard tap-to-open and press-hold/drag-release
 * menu scrubbing for a sibling `DropdownMenuPopup`. Uses a custom `pointerInput` gesture
 * instead of `IconButton`'s internal `clickable` because `clickable` does not hand off an
 * in-flight press into a continuous drag without canceling or double-firing tap callbacks.
 */
@Composable
fun MenuScrubAnchor(
    scrubState: MenuScrubState,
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
