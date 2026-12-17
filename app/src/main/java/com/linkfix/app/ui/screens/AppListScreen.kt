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

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.linkfix.app.R
import com.linkfix.app.model.AppFilter
import com.linkfix.app.model.AppLinkInfo
import com.linkfix.app.model.InstalledUserApp
import com.linkfix.app.security.InputValidator
import com.linkfix.app.ui.LinkFixUiState
import com.linkfix.app.ui.components.AppIcon
import com.linkfix.app.ui.components.LinkFixBrandMark
import com.linkfix.app.ui.components.LtrContent
import com.linkfix.app.ui.components.StatusPill
import com.linkfix.app.ui.theme.LinkFixCardShape

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppListScreen(
    state: LinkFixUiState,
    snackbarHostState: SnackbarHostState,
    onSearchChange: (String) -> Unit,
    onFilterSelect: (AppFilter) -> Unit,
    onAppClick: (String) -> Unit,
    onInspectDirectPackage: (String) -> Unit,
    onInspectDomain: (String) -> Unit,
    onRefresh: () -> Unit,
    onOpenTestLink: () -> Unit,
    onOpenSettings: () -> Unit,
    useGrid: Boolean = false,
    horizontalPadding: Dp = 16.dp,
    selectedPackageName: String? = null,
    contentWindowInsets: WindowInsets = WindowInsets.safeDrawing,
    showSnackbarHost: Boolean = true
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    val filteredApps = state.filteredApps
    val unlistedMatches = state.matchingUnlistedUserApps
    val matchedSharedDomain = state.matchedSharedDomain
    val trimmedQuery = state.searchQuery.trim()
    val canInspectQueryDirectly = InputValidator.isValidPackageName(trimmedQuery) &&
        state.apps.none { it.packageName == trimmedQuery }
    val userAppCount = state.apps.count { !it.isSystemApp }
    val conflictAppTotal = state.conflictsByPackage.size

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = contentWindowInsets,
        snackbarHost = {
            if (showSnackbarHost) {
                SnackbarHost(snackbarHostState)
            }
        },
        topBar = {
            MediumTopAppBar(
                scrollBehavior = scrollBehavior,
                windowInsets = contentWindowInsets.only(
                    WindowInsetsSides.Top + WindowInsetsSides.Horizontal
                ),
                colors = TopAppBarDefaults.mediumTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer
                ),
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        LinkFixBrandMark(size = 28.dp)
                        Text(
                            text = stringResource(R.string.app_name),
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onOpenTestLink) {
                        Icon(
                            imageVector = Icons.Rounded.TravelExplore,
                            contentDescription = stringResource(R.string.action_test_link)
                        )
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = stringResource(R.string.settings_title)
                        )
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
            if (state.isActionRunning) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            Text(
                text = if (conflictAppTotal > 0) {
                    stringResource(
                        R.string.main_subtitle_with_conflicts,
                        state.apps.size,
                        conflictAppTotal
                    )
                } else {
                    stringResource(R.string.main_subtitle_apps_count, state.apps.size)
                },
                style = MaterialTheme.typography.labelMedium,
                color = if (conflictAppTotal > 0) {
                    MaterialTheme.colorScheme.tertiary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(
                    start = horizontalPadding,
                    end = horizontalPadding,
                    top = 2.dp,
                    bottom = 2.dp
                )
            )

            // Soft pill-shaped M3 search bar (borderless)
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = horizontalPadding, vertical = 8.dp)
            ) {
                TextField(
                    value = state.searchQuery,
                    onValueChange = onSearchChange,
                    placeholder = {
                        Text(
                            text = stringResource(R.string.search_placeholder),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    trailingIcon = {
                        if (state.searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchChange("") }) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.action_clear)
                                )
                            }
                        }
                    },
                    singleLine = true,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        disabledContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Calm filter chips (default: My apps)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = horizontalPadding, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AppFilter.entries.forEach { filter ->
                    val count = when (filter) {
                        AppFilter.USER_APPS -> userAppCount
                        AppFilter.ALL -> state.apps.size
                        AppFilter.UNVERIFIED -> state.apps.count { it.hasAnyUnverified }
                        AppFilter.CONFLICTS -> conflictAppTotal
                    }
                    val selected = state.selectedFilter == filter
                    val isConflictHighlight = filter == AppFilter.CONFLICTS && count > 0
                    val chipColors = if (isConflictHighlight) {
                        FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onTertiaryContainer,
                            selectedLeadingIconColor = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    } else {
                        FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            selectedLeadingIconColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                    FilterChip(
                        selected = selected,
                        onClick = { onFilterSelect(filter) },
                        shape = CircleShape,
                        colors = chipColors,
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                        ),
                        leadingIcon = if (selected) {
                            {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(FilterChipDefaults.IconSize)
                                )
                            }
                        } else {
                            null
                        },
                        label = {
                            Text(
                                text = stringResource(
                                    R.string.filter_with_count,
                                    stringResource(filter.labelRes),
                                    count
                                ),
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                            )
                        }
                    )
                }
            }

            if (state.isLoading) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.padding(24.dp)
                    ) {
                        CircularProgressIndicator(strokeWidth = 3.dp)
                        Text(
                            text = stringResource(R.string.loading_app_links),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                PullToRefreshBox(
                    isRefreshing = state.isRefreshing,
                    onRefresh = onRefresh,
                    modifier = Modifier.fillMaxSize()
                ) {
                    val scrollModifier = Modifier
                        .fillMaxSize()
                        .nestedScroll(scrollBehavior.nestedScrollConnection)

                    if (filteredApps.isEmpty() && unlistedMatches.isEmpty()) {
                        LazyColumn(
                            contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = 10.dp),
                            modifier = scrollModifier
                        ) {
                            if (matchedSharedDomain != null) {
                                item(key = "empty_shared_domain_banner") {
                                    SharedDomainCompareBanner(
                                        domain = matchedSharedDomain.first,
                                        appCount = matchedSharedDomain.second.size,
                                        onClick = { onInspectDomain(matchedSharedDomain.first) }
                                    )
                                }
                            }
                            item(key = "empty_state") {
                                Box(
                                    modifier = Modifier
                                        .fillParentMaxWidth()
                                        .fillParentMaxHeight(if (matchedSharedDomain != null) 0.82f else 1f)
                                        .padding(16.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Link,
                                            contentDescription = null,
                                            modifier = Modifier.size(40.dp),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                        )
                                        Text(
                                            text = stringResource(R.string.empty_matching_apps),
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center
                                        )
                                        if (state.selectedFilter == AppFilter.USER_APPS &&
                                            state.searchQuery.isBlank() &&
                                            state.apps.isNotEmpty()
                                        ) {
                                            FilledTonalButton(
                                                onClick = { onFilterSelect(AppFilter.ALL) },
                                                shape = CircleShape
                                            ) {
                                                Text(stringResource(R.string.action_show_all_apps))
                                            }
                                        }
                                        if (canInspectQueryDirectly) {
                                            FilledTonalButton(
                                                onClick = { onInspectDirectPackage(trimmedQuery) },
                                                enabled = !state.isActionRunning,
                                                shape = CircleShape
                                            ) {
                                                Text(stringResource(R.string.action_inspect_package, trimmedQuery))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else if (useGrid) {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            contentPadding = PaddingValues(
                                start = horizontalPadding,
                                end = horizontalPadding,
                                top = 10.dp,
                                bottom = 24.dp
                            ),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = scrollModifier
                        ) {
                            if (matchedSharedDomain != null) {
                                item(
                                    key = "shared_domain_banner",
                                    span = { GridItemSpan(maxLineSpan) }
                                ) {
                                    SharedDomainCompareBanner(
                                        domain = matchedSharedDomain.first,
                                        appCount = matchedSharedDomain.second.size,
                                        onClick = { onInspectDomain(matchedSharedDomain.first) }
                                    )
                                }
                            }

                            gridItems(
                                items = filteredApps,
                                key = { it.packageName }
                            ) { app ->
                                val conflictCount = state.conflictsByPackage[app.packageName]
                                    ?.map { it.competingPackage }?.distinct()?.size ?: 0
                                AppLinkCard(
                                    app = app,
                                    hasConflict = conflictCount > 0,
                                    isSelected = app.packageName == selectedPackageName,
                                    onClick = { onAppClick(app.packageName) },
                                    modifier = Modifier.animateItem()
                                )
                            }

                            if (unlistedMatches.isNotEmpty()) {
                                item(
                                    key = "header_unlisted",
                                    span = { GridItemSpan(maxLineSpan) }
                                ) {
                                    Text(
                                        text = stringResource(R.string.section_direct_inspect),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(start = 4.dp, top = 8.dp)
                                    )
                                }
                                gridItems(
                                    items = unlistedMatches,
                                    key = { "direct_${it.packageName}" }
                                ) { installed ->
                                    DirectInspectRow(
                                        app = installed,
                                        enabled = !state.isActionRunning,
                                        onClick = { onInspectDirectPackage(installed.packageName) }
                                    )
                                }
                            } else if (canInspectQueryDirectly) {
                                item(
                                    key = "direct_query_btn",
                                    span = { GridItemSpan(maxLineSpan) }
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 6.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        FilledTonalButton(
                                            onClick = { onInspectDirectPackage(trimmedQuery) },
                                            enabled = !state.isActionRunning,
                                            shape = CircleShape
                                        ) {
                                            Text(stringResource(R.string.action_inspect_package, trimmedQuery))
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(
                                start = horizontalPadding,
                                end = horizontalPadding,
                                top = 10.dp,
                                bottom = 24.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = scrollModifier
                        ) {
                            if (matchedSharedDomain != null) {
                                item(key = "shared_domain_banner") {
                                    SharedDomainCompareBanner(
                                        domain = matchedSharedDomain.first,
                                        appCount = matchedSharedDomain.second.size,
                                        onClick = { onInspectDomain(matchedSharedDomain.first) }
                                    )
                                }
                            }

                            items(
                                items = filteredApps,
                                key = { it.packageName }
                            ) { app ->
                                val conflictCount = state.conflictsByPackage[app.packageName]
                                    ?.map { it.competingPackage }?.distinct()?.size ?: 0
                                AppLinkCard(
                                    app = app,
                                    hasConflict = conflictCount > 0,
                                    isSelected = app.packageName == selectedPackageName,
                                    onClick = { onAppClick(app.packageName) },
                                    modifier = Modifier.animateItem()
                                )
                            }

                            if (unlistedMatches.isNotEmpty()) {
                                item(key = "header_unlisted") {
                                    Text(
                                        text = stringResource(R.string.section_direct_inspect),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(start = 4.dp, top = 8.dp)
                                    )
                                }
                                items(
                                    items = unlistedMatches,
                                    key = { "direct_${it.packageName}" }
                                ) { installed ->
                                    DirectInspectRow(
                                        app = installed,
                                        enabled = !state.isActionRunning,
                                        onClick = { onInspectDirectPackage(installed.packageName) }
                                    )
                                }
                            } else if (canInspectQueryDirectly) {
                                item(key = "direct_query_btn") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 6.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        FilledTonalButton(
                                            onClick = { onInspectDirectPackage(trimmedQuery) },
                                            enabled = !state.isActionRunning,
                                            shape = CircleShape
                                        ) {
                                            Text(stringResource(R.string.action_inspect_package, trimmedQuery))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SharedDomainCompareBanner(
    domain: String,
    appCount: Int,
    onClick: () -> Unit
) {
    Surface(
        shape = LinkFixCardShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Layers,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.search_domain_compare_title, appCount, domain),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = stringResource(R.string.action_compare),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppLinkCard(
    app: AppLinkInfo,
    hasConflict: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = LinkFixCardShape,
        color = if (isSelected) {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppIcon(packageName = app.packageName, size = 44.dp)
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = app.appLabel,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(1.dp))
                LtrContent {
                    Text(
                        text = app.packageName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(8.dp))
                // At most 2 subtle pills: ratio/disabled + optional single status indicator
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (app.linkHandlingAllowed) {
                        LtrContent {
                            StatusPill(
                                text = "${app.activeDomainCount}/${app.domains.size}",
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        StatusPill(
                            text = stringResource(R.string.badge_disabled),
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (hasConflict) {
                        StatusPill(
                            text = stringResource(R.string.badge_conflict_single),
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                            showWarning = true
                        )
                    } else if (app.unverifiedCount > 0) {
                        StatusPill(
                            text = stringResource(R.string.badge_unverified_single),
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = if (isSelected) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                }
            )
        }
    }
}

@Composable
private fun DirectInspectRow(
    app: InstalledUserApp,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = LinkFixCardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppIcon(packageName = app.packageName, size = 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = app.appLabel,
                    style = MaterialTheme.typography.titleSmall,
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
                Text(
                    text = stringResource(R.string.direct_inspect_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Icon(
                imageVector = Icons.Rounded.Link,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        }
    }
}
