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
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Launch
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.linkfix.app.R
import com.linkfix.app.model.AppLinkInfo
import com.linkfix.app.model.DomainConflict
import com.linkfix.app.model.DomainEntry
import com.linkfix.app.ui.components.AppIcon
import com.linkfix.app.ui.components.LtrContent
import com.linkfix.app.ui.components.StatusPill
import com.linkfix.app.ui.components.openExternalHttpUrl
import com.linkfix.app.ui.theme.SegmentedListShapes
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AppDetailScreen(
    app: AppLinkInfo,
    conflicts: List<DomainConflict>,
    isBusy: Boolean,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onOpenLogs: () -> Unit,
    onToggleLinkHandling: (Boolean) -> Unit,
    onToggleDomain: (String, Boolean) -> Unit,
    onEnableAll: () -> Unit,
    onForceApprove: () -> Unit,
    onResolveConflicts: () -> Unit,
    onReVerify: () -> Unit,
    onReset: () -> Unit,
    onLaunchFailed: () -> Unit
) {
    val context = LocalContext.current
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    var menuExpanded by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }

    val competingApps = remember(conflicts) { conflicts.groupBy { it.competingPackage } }
    val contestedDomains = remember(conflicts) {
        conflicts.mapTo(HashSet()) { it.domain.lowercase(Locale.ROOT) }
    }
    val canLaunchApp = remember(app.packageName) {
        runCatching {
            context.packageManager.getLaunchIntentForPackage(app.packageName) != null
        }.getOrDefault(false)
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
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

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surface,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
                title = {
                    Text(
                        text = app.appLabel,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                },
                actions = {
                    Box {
                        IconButton(onClick = { menuExpanded = true }) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = stringResource(R.string.action_more_options)
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_system_app_settings)) },
                                leadingIcon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    openAppSystemSettings(context, app.packageName)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_system_open_by_default)) },
                                leadingIcon = { Icon(Icons.Rounded.Link, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    openAppDefaultLinksSettings(context, app.packageName)
                                }
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_reverify)) },
                                leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                                enabled = !isBusy,
                                onClick = {
                                    menuExpanded = false
                                    onReVerify()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_reset)) },
                                leadingIcon = { Icon(Icons.Rounded.RestartAlt, contentDescription = null) },
                                enabled = !isBusy,
                                onClick = {
                                    menuExpanded = false
                                    showResetConfirm = true
                                }
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_shell_logs)) },
                                leadingIcon = { Icon(Icons.Rounded.Terminal, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onOpenLogs()
                                }
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (isBusy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            LazyColumn(
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 8.dp,
                    bottom = 28.dp
                ),
                verticalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                // Hero header card: app identity, Open App button, master link-handling switch
                item(key = "hero") {
                    Card(
                        shape = MaterialTheme.shapes.extraLarge,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                AppIcon(packageName = app.packageName, size = 56.dp)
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
                                                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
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

                            if (canLaunchApp) {
                                FilledTonalButton(
                                    onClick = {
                                        if (!launchApp(context, app.packageName)) {
                                            onLaunchFailed()
                                        }
                                    },
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(44.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Launch,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(stringResource(R.string.action_open_app))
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
                }

                // Conflict resolution banner (high emphasis when active conflicts exist)
                if (competingApps.isNotEmpty()) {
                    item(key = "conflicts") {
                        Card(
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 12.dp)
                        ) {
                            Column(modifier = Modifier.padding(18.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Rounded.WarningAmber,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = stringResource(R.string.detail_conflict_title),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                val names = competingApps.entries.joinToString(", ") { (pkg, list) ->
                                    "${list.first().competingLabel} ($pkg)"
                                }
                                Text(
                                    text = stringResource(R.string.detail_conflict_body, names),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Spacer(Modifier.height(14.dp))
                                Button(
                                    onClick = onResolveConflicts,
                                    enabled = !isBusy,
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.error,
                                        contentColor = MaterialTheme.colorScheme.onError
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(46.dp)
                                ) {
                                    Text(stringResource(R.string.action_resolve_conflicts))
                                }
                            }
                        }
                    }
                }

                // Focused primary link-control actions
                item(key = "primary_actions") {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 14.dp)
                    ) {
                        Button(
                            onClick = onForceApprove,
                            enabled = !isBusy,
                            shape = CircleShape,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Bolt,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.action_force_approve),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        FilledTonalButton(
                            onClick = onEnableAll,
                            enabled = !isBusy && app.domains.isNotEmpty(),
                            shape = CircleShape,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DoneAll,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.action_enable_all),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Supported domains section
                item(key = "domains_header") {
                    Text(
                        text = stringResource(R.string.detail_supported_domains, app.domains.size),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 6.dp, top = 4.dp, bottom = 8.dp)
                    )
                }

                if (app.domains.isEmpty()) {
                    item(key = "domains_empty") {
                        Surface(
                            shape = SegmentedListShapes.Single,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = stringResource(R.string.detail_no_domains),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(18.dp)
                            )
                        }
                    }
                } else {
                    itemsIndexed(
                        items = app.domains,
                        key = { _, entry -> entry.domain }
                    ) { index, entry ->
                        val isContested = entry.domain.lowercase(Locale.ROOT) in contestedDomains
                        DomainRowCard(
                            entry = entry,
                            isContested = isContested,
                            isBusy = isBusy,
                            shape = SegmentedListShapes.forIndex(index, app.domains.size),
                            onToggle = { checked -> onToggleDomain(entry.domain, checked) },
                            onOpenDomain = {
                                val cleanDomain = entry.domain.removePrefix("*.")
                                openExternalHttpUrl(context, "https://$cleanDomain")
                            }
                        )
                    }
                }

                // Secondary / maintenance tools section (also duplicated in top-bar overflow menu)
                item(key = "tools_header") {
                    Text(
                        text = stringResource(R.string.detail_maintenance_section),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 6.dp, top = 22.dp, bottom = 8.dp)
                    )
                }

                item(key = "tool_app_settings") {
                    MaintenanceActionRow(
                        shape = SegmentedListShapes.Top,
                        icon = Icons.Rounded.Settings,
                        title = stringResource(R.string.action_system_app_settings),
                        onClick = { openAppSystemSettings(context, app.packageName) }
                    )
                }
                item(key = "tool_open_default") {
                    MaintenanceActionRow(
                        shape = SegmentedListShapes.Middle,
                        icon = Icons.Rounded.Link,
                        title = stringResource(R.string.action_system_open_by_default),
                        onClick = { openAppDefaultLinksSettings(context, app.packageName) }
                    )
                }
                item(key = "tool_reverify") {
                    MaintenanceActionRow(
                        shape = SegmentedListShapes.Middle,
                        icon = Icons.Rounded.Refresh,
                        title = stringResource(R.string.action_reverify),
                        enabled = !isBusy,
                        onClick = onReVerify
                    )
                }
                item(key = "tool_reset") {
                    MaintenanceActionRow(
                        shape = SegmentedListShapes.Middle,
                        icon = Icons.Rounded.RestartAlt,
                        title = stringResource(R.string.action_reset),
                        enabled = !isBusy,
                        isDestructive = true,
                        onClick = { showResetConfirm = true }
                    )
                }
                item(key = "tool_logs") {
                    MaintenanceActionRow(
                        shape = SegmentedListShapes.Bottom,
                        icon = Icons.Rounded.Terminal,
                        title = stringResource(R.string.action_shell_logs),
                        onClick = onOpenLogs
                    )
                }
            }
        }
    }
}

@Composable
private fun MaintenanceActionRow(
    shape: Shape,
    icon: ImageVector,
    title: String,
    enabled: Boolean = true,
    isDestructive: Boolean = false,
    onClick: () -> Unit
) {
    val tint = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
        isDestructive -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.primary
    }
    val textColor = when {
        !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
        isDestructive -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurface
    }

    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = tint)
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = textColor,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DomainRowCard(
    entry: DomainEntry,
    isContested: Boolean,
    isBusy: Boolean,
    shape: Shape,
    onToggle: (Boolean) -> Unit,
    onOpenDomain: () -> Unit
) {
    val stateLabel = when {
        entry.verificationState == "verified" -> stringResource(R.string.domain_state_verified)
        entry.verificationState == "approved" -> stringResource(R.string.domain_state_approved)
        entry.verificationState == "system_configured" -> stringResource(R.string.domain_state_system)
        entry.isUserEnabled -> stringResource(R.string.domain_state_user_enabled)
        entry.isUserDisabled -> stringResource(R.string.domain_state_user_disabled)
        entry.verificationState.toIntOrNull()?.let { it >= 1024 } == true ->
            stringResource(R.string.domain_state_unverified_code, entry.verificationState)
        entry.verificationState == "none" -> stringResource(R.string.domain_state_none)
        else -> entry.verificationState
    }

    val (pillBg, pillFg) = when {
        entry.isEffectivelyActive ->
            MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        entry.isNumericFailure ->
            MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        else ->
            MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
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
                Spacer(Modifier.height(5.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    StatusPill(
                        text = stateLabel,
                        containerColor = pillBg,
                        contentColor = pillFg
                    )
                    if (isContested) {
                        StatusPill(
                            text = stringResource(R.string.badge_conflict_single),
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            showWarning = true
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
                enabled = !isBusy && !entry.isImmutableVerified && !entry.domain.startsWith("*")
            )
        }
    }
}

private fun launchApp(context: Context, packageName: String): Boolean {
    return runCatching {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    }.getOrDefault(false)
}

private fun openAppSystemSettings(context: Context, packageName: String) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", packageName, null)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}

private fun openAppDefaultLinksSettings(context: Context, packageName: String) {
    val opened = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        runCatching {
            val intent = Intent(Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.isSuccess
    } else {
        false
    }
    if (!opened) {
        openAppSystemSettings(context, packageName)
    }
}
