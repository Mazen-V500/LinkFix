/*
 * SPDX-FileCopyrightText: 2026 Mazen-V500 and LinkFix contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This file is part of LinkFix.
 * LinkFix is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 */

package com.linkfix.app.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Launch
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RemoveDone
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumTopAppBar
import androidx.compose.material3.MenuAnchorPosition
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import com.linkfix.app.R
import com.linkfix.app.data.AppLinksParser
import com.linkfix.app.model.AppLinkInfo
import com.linkfix.app.model.DetailPrimaryBannerState
import com.linkfix.app.model.DomainClaim
import com.linkfix.app.model.DomainConflict
import com.linkfix.app.model.DomainEntry
import com.linkfix.app.ui.components.AppIcon
import com.linkfix.app.ui.components.DomainStatusPill
import com.linkfix.app.ui.components.LtrContent
import com.linkfix.app.ui.components.MenuScrubAnchor
import com.linkfix.app.ui.components.MenuScrubState
import com.linkfix.app.ui.components.StatusPill
import com.linkfix.app.ui.components.launchPackage
import com.linkfix.app.ui.components.menuScrubTarget
import com.linkfix.app.ui.components.openExternalHttpUrl
import com.linkfix.app.ui.components.rememberMenuScrubState
import com.linkfix.app.ui.theme.AdaptiveLayoutInfo
import com.linkfix.app.ui.theme.WindowWidthClass
import java.util.Locale

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalLayoutApi::class
)
@Composable
fun AppDetailScreen(
    app: AppLinkInfo,
    conflicts: List<DomainConflict>,
    claimsByDomain: Map<String, List<DomainClaim>>,
    hasDomainToggleRejection: Boolean,
    isBusy: Boolean,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onToggleLinkHandling: (Boolean) -> Unit,
    onToggleDomain: (String, Boolean) -> Unit,
    onInspectDomain: (String) -> Unit,
    onEnableAll: () -> Unit,
    onDisableAll: () -> Unit,
    onForceApprove: () -> Unit,
    onResolveConflicts: () -> Unit,
    onReVerify: () -> Unit,
    onReset: () -> Unit,
    onLaunchFailed: () -> Unit,
    modifier: Modifier = Modifier,
    widthClass: WindowWidthClass = WindowWidthClass.COMPACT,
    isCompactHeight: Boolean = false,
    showBackButton: Boolean = true,
    contentWindowInsets: WindowInsets = WindowInsets.safeDrawing,
    showSnackbarHost: Boolean = true
) {
    val context = LocalContext.current
    val topAppBarState = rememberTopAppBarState()
    val scrollBehavior = if (isCompactHeight) {
        TopAppBarDefaults.pinnedScrollBehavior(topAppBarState)
    } else {
        TopAppBarDefaults.exitUntilCollapsedScrollBehavior(topAppBarState)
    }
    val menuScrubState = rememberMenuScrubState()
    var showResetConfirm by rememberSaveable(app.packageName) { mutableStateOf(false) }

    LaunchedEffect(app.packageName, isCompactHeight) {
        topAppBarState.heightOffset = 0f
        topAppBarState.contentOffset = 0f
    }

    val competingApps = remember(conflicts) { conflicts.groupBy { it.competingPackage } }
    val contestedDomains = remember(conflicts) {
        conflicts.mapTo(HashSet()) { it.domain.lowercase(Locale.ROOT) }
    }
    val primaryBannerState = remember(app, conflicts, hasDomainToggleRejection) {
        AppLinksParser.computeDetailPrimaryBannerState(
            app = app,
            conflicts = conflicts,
            hasDomainToggleRejection = hasDomainToggleRejection
        )
    }
    val hasActionableDomains = remember(app.domains) { app.actionableDomains.isNotEmpty() }
    val allActionableEnabled = app.areAllActionableDomainsEnabled
    val canLaunchApp = remember(app.packageName) {
        runCatching {
            context.packageManager.getLaunchIntentForPackage(app.packageName) != null
        }.getOrDefault(false)
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            modifier = Modifier
                .widthIn(max = AdaptiveLayoutInfo.MAX_SHEET_WIDTH)
                .imePadding(),
            title = { Text(stringResource(R.string.reset_confirm_title)) },
            text = { Text(stringResource(R.string.reset_confirm_body, app.appLabel)) },
            confirmButton = {
                Button(
                    onClick = {
                        showResetConfirm = false
                        onReset()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text(stringResource(R.string.action_reset))
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    val topBarInsets = contentWindowInsets.only(
        WindowInsetsSides.Top + WindowInsetsSides.Horizontal
    )

    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = contentWindowInsets,
        snackbarHost = {
            if (showSnackbarHost) {
                SnackbarHost(snackbarHostState)
            }
        },
        topBar = {
            val navIcon: @Composable () -> Unit = {
                if (showBackButton) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                }
            }
            val titleContent: @Composable () -> Unit = {
                Text(
                    text = app.appLabel,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = FontWeight.SemiBold
                )
            }
            val actionsContent: @Composable RowScope.() -> Unit = {
                Box {
                    MenuScrubAnchor(
                        scrubState = menuScrubState,
                        icon = Icons.Rounded.MoreVert,
                        contentDescription = stringResource(R.string.action_more_options)
                    )
                    DropdownMenuPopup(
                        expanded = menuScrubState.expanded,
                        onDismissRequest = { menuScrubState.dismiss() },
                        popupPositionProvider = MenuDefaults.rememberDropdownMenuPopupPositionProvider(
                            MenuAnchorPosition.Below
                        ),
                        properties = PopupProperties(
                            focusable = menuScrubState.popupFocusable,
                            dismissOnBackPress = menuScrubState.popupFocusable,
                            dismissOnClickOutside = menuScrubState.popupFocusable
                        )
                    ) {
                        DropdownMenuGroup(shapes = MenuDefaults.groupShape(index = 0, count = 3)) {
                            if (canLaunchApp) {
                                DetailMenuItem(
                                    scrubState = menuScrubState,
                                    itemId = "open_app",
                                    text = stringResource(R.string.action_open_app),
                                    icon = Icons.AutoMirrored.Rounded.Launch,
                                    shape = MenuDefaults.leadingItemShape,
                                    onClick = {
                                        menuScrubState.dismiss()
                                        if (!launchPackage(context, app.packageName)) {
                                            onLaunchFailed()
                                        }
                                    }
                                )
                            }
                            DetailMenuItem(
                                scrubState = menuScrubState,
                                itemId = "app_settings",
                                text = stringResource(R.string.action_system_app_settings),
                                icon = Icons.Rounded.Settings,
                                shape = if (canLaunchApp) {
                                    MenuDefaults.middleItemShape
                                } else {
                                    MenuDefaults.leadingItemShape
                                },
                                onClick = {
                                    menuScrubState.dismiss()
                                    openAppSystemSettings(context, app.packageName)
                                }
                            )
                            DetailMenuItem(
                                scrubState = menuScrubState,
                                itemId = "default_links",
                                text = stringResource(R.string.action_system_open_by_default),
                                icon = Icons.Rounded.Link,
                                shape = MenuDefaults.trailingItemShape,
                                onClick = {
                                    menuScrubState.dismiss()
                                    openAppDefaultLinksSettings(context, app.packageName)
                                }
                            )
                        }
                        Spacer(Modifier.height(MenuDefaults.GroupSpacing))
                        DropdownMenuGroup(shapes = MenuDefaults.groupShape(index = 1, count = 3)) {
                            DetailMenuItem(
                                scrubState = menuScrubState,
                                itemId = "force_approve",
                                text = stringResource(R.string.action_force_approve),
                                icon = Icons.Rounded.Bolt,
                                shape = MenuDefaults.leadingItemShape,
                                enabled = !isBusy,
                                onClick = {
                                    menuScrubState.dismiss()
                                    onForceApprove()
                                }
                            )
                            DetailMenuItem(
                                scrubState = menuScrubState,
                                itemId = "reverify",
                                text = stringResource(R.string.action_reverify),
                                icon = Icons.Rounded.Refresh,
                                shape = MenuDefaults.trailingItemShape,
                                enabled = !isBusy,
                                onClick = {
                                    menuScrubState.dismiss()
                                    onReVerify()
                                }
                            )
                        }
                        Spacer(Modifier.height(MenuDefaults.GroupSpacing))
                        DropdownMenuGroup(shapes = MenuDefaults.groupShape(index = 2, count = 3)) {
                            DetailMenuItem(
                                scrubState = menuScrubState,
                                itemId = "reset",
                                text = stringResource(R.string.action_reset),
                                icon = Icons.Rounded.RestartAlt,
                                shape = MenuDefaults.standaloneItemShape,
                                enabled = !isBusy,
                                onClick = {
                                    menuScrubState.dismiss()
                                    showResetConfirm = true
                                }
                            )
                        }
                    }
                }
            }
            if (isCompactHeight) {
                TopAppBar(
                    scrollBehavior = scrollBehavior,
                    windowInsets = topBarInsets,
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer
                    ),
                    navigationIcon = navIcon,
                    title = titleContent,
                    actions = actionsContent
                )
            } else {
                MediumTopAppBar(
                    scrollBehavior = scrollBehavior,
                    windowInsets = topBarInsets,
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer
                    ),
                    navigationIcon = navIcon,
                    title = titleContent,
                    actions = actionsContent
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (isBusy) {
                LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val sidePadding = ((maxWidth - WindowWidthClass.MAX_CONTENT_WIDTH) / 2)
                    .coerceAtLeast(widthClass.horizontalPadding)
                LazyColumn(
                    contentPadding = PaddingValues(
                        start = sidePadding,
                        end = sidePadding,
                        top = 8.dp,
                        bottom = 28.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                // Hero card + 3-state mutually exclusive smart banner (Conflict OR Force approve OR hidden)
                item(key = "hero") {
                    val spatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<androidx.compose.ui.unit.IntSize>()
                    val effectsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Card(
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    AppIcon(packageName = app.packageName, size = 52.dp)
                                    Spacer(Modifier.width(14.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = app.appLabel,
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        LtrContent {
                                            Text(
                                                text = app.packageName,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Spacer(Modifier.height(6.dp))
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            StatusPill(
                                                text = if (app.linkHandlingAllowed) {
                                                    stringResource(
                                                        R.string.badge_active_ratio,
                                                        app.activeDomainCount,
                                                        app.domains.size
                                                    )
                                                } else {
                                                    stringResource(R.string.badge_disabled)
                                                },
                                                containerColor = if (app.linkHandlingAllowed) {
                                                    MaterialTheme.colorScheme.primaryContainer
                                                } else {
                                                    MaterialTheme.colorScheme.surfaceVariant
                                                },
                                                contentColor = if (app.linkHandlingAllowed) {
                                                    MaterialTheme.colorScheme.onPrimaryContainer
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                }
                                            )
                                            if (app.unverifiedCount > 0) {
                                                StatusPill(
                                                    text = stringResource(
                                                        R.string.badge_unverified_count,
                                                        app.unverifiedCount
                                                    ),
                                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            if (app.isSystemApp) {
                                                StatusPill(
                                                    text = stringResource(R.string.badge_system),
                                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }

                                Surface(
                                    shape = MaterialTheme.shapes.medium,
                                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable(enabled = !isBusy) {
                                                onToggleLinkHandling(!app.linkHandlingAllowed)
                                            }
                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = stringResource(R.string.detail_open_supported_links),
                                                style = MaterialTheme.typography.titleMedium
                                            )
                                            Text(
                                                text = stringResource(R.string.detail_open_supported_links_desc),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Spacer(Modifier.width(12.dp))
                                        Switch(
                                            checked = app.linkHandlingAllowed,
                                            onCheckedChange = onToggleLinkHandling,
                                            enabled = !isBusy
                                        )
                                    }
                                }
                            }
                        }

                        AnimatedVisibility(
                            visible = primaryBannerState != DetailPrimaryBannerState.NONE,
                            enter = expandVertically(animationSpec = spatialSpec) +
                                fadeIn(animationSpec = effectsSpec),
                            exit = shrinkVertically(animationSpec = spatialSpec) +
                                fadeOut(animationSpec = effectsSpec)
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Spacer(Modifier.height(10.dp))
                                AnimatedContent(
                                    targetState = primaryBannerState,
                                    transitionSpec = {
                                        (fadeIn(effectsSpec) togetherWith fadeOut(effectsSpec))
                                            .using(SizeTransform(clip = false))
                                    },
                                    label = "detail_primary_banner"
                                ) { banner ->
                                    when (banner) {
                                        DetailPrimaryBannerState.CONFLICT -> {
                                            Card(
                                                shape = MaterialTheme.shapes.large,
                                                colors = CardDefaults.cardColors(
                                                    containerColor = MaterialTheme.colorScheme.tertiaryContainer
                                                ),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(modifier = Modifier.padding(16.dp)) {
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.WarningAmber,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.onTertiaryContainer
                                                        )
                                                        Spacer(Modifier.width(8.dp))
                                                        Text(
                                                            text = stringResource(R.string.detail_conflict_title),
                                                            style = MaterialTheme.typography.titleMedium,
                                                            fontWeight = FontWeight.Bold,
                                                            color = MaterialTheme.colorScheme.onTertiaryContainer
                                                        )
                                                    }
                                                    Spacer(Modifier.height(6.dp))
                                                    val names = competingApps.entries.joinToString(", ") { (pkg, list) ->
                                                        "${list.first().competingLabel} ($pkg)"
                                                    }
                                                    Text(
                                                        text = stringResource(R.string.detail_conflict_body, names),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                                    )
                                                    Spacer(Modifier.height(12.dp))
                                                    Button(
                                                        onClick = onResolveConflicts,
                                                        enabled = !isBusy,
                                                        shape = CircleShape,
                                                        colors = ButtonDefaults.buttonColors(
                                                            containerColor = MaterialTheme.colorScheme.tertiary,
                                                            contentColor = MaterialTheme.colorScheme.onTertiary
                                                        ),
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .heightIn(min = 46.dp)
                                                    ) {
                                                        Text(
                                                            text = stringResource(R.string.action_resolve_conflicts),
                                                            textAlign = TextAlign.Center
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        DetailPrimaryBannerState.FORCE_APPROVE -> {
                                            Button(
                                                onClick = onForceApprove,
                                                enabled = !isBusy,
                                                shape = CircleShape,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(48.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Bolt,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(Modifier.width(8.dp))
                                                Text(
                                                    text = stringResource(R.string.action_force_approve),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }

                                        DetailPrimaryBannerState.NONE -> Unit
                                    }
                                }
                            }
                        }
                    }
                }

                // Supported domains header with inline Enable all / Disable all toggle
                item(key = "domains_header") {
                    val toggleEffectsSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 4.dp, top = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.detail_supported_domains, app.domains.size),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (hasActionableDomains) {
                            FilledTonalButton(
                                onClick = {
                                    if (allActionableEnabled) onDisableAll() else onEnableAll()
                                },
                                enabled = !isBusy,
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                modifier = Modifier.heightIn(min = 34.dp)
                            ) {
                                AnimatedContent(
                                    targetState = allActionableEnabled,
                                    transitionSpec = {
                                        (fadeIn(toggleEffectsSpec) togetherWith fadeOut(toggleEffectsSpec))
                                            .using(SizeTransform(clip = false))
                                    },
                                    label = "enable_disable_all_toggle"
                                ) { disableMode ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (disableMode) {
                                                Icons.Rounded.RemoveDone
                                            } else {
                                                Icons.Rounded.DoneAll
                                            },
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = stringResource(
                                                if (disableMode) {
                                                    R.string.action_disable_all
                                                } else {
                                                    R.string.action_enable_all
                                                }
                                            ),
                                            style = MaterialTheme.typography.labelLarge,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (app.domains.isEmpty()) {
                    item(key = "domains_empty") {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = stringResource(R.string.detail_no_domains),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                } else {
                    items(
                        items = app.domains,
                        key = { it.domain }
                    ) { entry ->
                        val domainKey = entry.domain.lowercase(Locale.ROOT)
                        val isContested = domainKey in contestedDomains
                        val sharedCount = claimsByDomain[domainKey]?.size ?: 1
                        DomainRowCard(
                            entry = entry,
                            linkHandlingAllowed = app.linkHandlingAllowed,
                            isContested = isContested,
                            sharedAppCount = sharedCount,
                            isBusy = isBusy,
                            onRowClick = { onInspectDomain(entry.domain) },
                            onToggle = { checked -> onToggleDomain(entry.domain, checked) },
                            onOpenDomain = {
                                val cleanDomain = entry.domain.removePrefix("*.")
                                openExternalHttpUrl(context, "https://$cleanDomain")
                            }
                        )
                    }
                }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DetailMenuItem(
    scrubState: MenuScrubState,
    itemId: String,
    text: String,
    icon: ImageVector,
    shape: Shape,
    onClick: () -> Unit,
    enabled: Boolean = true
) {
    val isHovered = enabled && scrubState.isHovered(itemId)
    val highlightColor by animateColorAsState(
        targetValue = if (isHovered) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            Color.Transparent
        },
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "detail_menu_hover"
    )
    val colors = if (isHovered) {
        MenuDefaults.itemColors(
            textColor = MaterialTheme.colorScheme.onSecondaryContainer,
            leadingIconColor = MaterialTheme.colorScheme.onSecondaryContainer
        )
    } else {
        MenuDefaults.itemColors()
    }
    DropdownMenuItem(
        text = { Text(text = text, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        onClick = onClick,
        shape = shape,
        enabled = enabled,
        colors = colors,
        leadingIcon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(MenuDefaults.LeadingIconSize)
            )
        },
        modifier = Modifier
            .menuScrubTarget(
                scrubState = scrubState,
                itemId = itemId,
                enabled = enabled,
                onClick = onClick
            )
            .clip(shape)
            .background(highlightColor)
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DomainRowCard(
    entry: DomainEntry,
    linkHandlingAllowed: Boolean,
    isContested: Boolean,
    sharedAppCount: Int,
    isBusy: Boolean,
    onRowClick: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onOpenDomain: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onRowClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 10.dp, top = 11.dp, bottom = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                LtrContent {
                    Text(
                        text = entry.domain,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    DomainStatusPill(
                        entry = entry,
                        linkHandlingAllowed = linkHandlingAllowed
                    )
                    if (isContested) {
                        StatusPill(
                            text = stringResource(R.string.badge_conflict_single),
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                            showWarning = true
                        )
                    }
                    if (sharedAppCount >= 2) {
                        StatusPill(
                            text = stringResource(R.string.badge_shared_count, sharedAppCount),
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            leadingIcon = Icons.Rounded.Layers
                        )
                    }
                }
            }

            IconButton(
                onClick = onOpenDomain,
                enabled = !entry.domain.contains('*')
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = stringResource(R.string.action_try_link),
                    tint = if (!entry.domain.contains('*')) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                    }
                )
            }

            Switch(
                checked = entry.isEffectivelyActive,
                onCheckedChange = onToggle,
                enabled = !isBusy && entry.isActionableToggle
            )
        }
    }
}

private fun openAppSystemSettings(context: Context, packageName: String) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", packageName, null)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}

private fun openAppDefaultLinksSettings(context: Context, packageName: String) {
    val opened = runCatching {
        val intent = Intent(Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS).apply {
            data = Uri.fromParts("package", packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }.isSuccess
    if (!opened) {
        openAppSystemSettings(context, packageName)
    }
}
