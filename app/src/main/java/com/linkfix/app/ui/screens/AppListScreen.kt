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

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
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
import com.linkfix.app.ui.theme.AdaptiveLayoutInfo

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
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
    modifier: Modifier = Modifier,
    isCompactHeight: Boolean = false,
    allowGrid: Boolean = false,
    maxContentWidth: Dp = AdaptiveLayoutInfo.MAX_CONTENT_WIDTH,
    horizontalPadding: Dp = 16.dp,
    selectedPackageName: String? = null,
    contentWindowInsets: WindowInsets = WindowInsets.safeDrawing,
    showSnackbarHost: Boolean = true
) {
    val topAppBarState = rememberTopAppBarState()
    val pullToRefreshState = rememberPullToRefreshState()
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    var isCompactSearchOpen by rememberSaveable { mutableStateOf(state.searchQuery.isNotEmpty()) }
    val compactSearchFocusRequester = remember { FocusRequester() }

    LaunchedEffect(state.searchQuery) {
        if (state.searchQuery.isNotEmpty()) {
            isCompactSearchOpen = true
        }
    }

    // Reset scroll position to the top whenever searchQuery or selectedFilter changes
    // so filtered results are never left scrolled off-screen.
    LaunchedEffect(state.searchQuery, state.selectedFilter) {
        listState.scrollToItem(0)
        gridState.scrollToItem(0)
        topAppBarState.contentOffset = 0f
    }

    LaunchedEffect(isCompactHeight, isCompactSearchOpen) {
        if (isCompactHeight && isCompactSearchOpen) {
            compactSearchFocusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    BackHandler(enabled = isCompactHeight && isCompactSearchOpen) {
        if (state.searchQuery.isNotEmpty()) {
            onSearchChange("")
        }
        isCompactSearchOpen = false
    }

    val scrollBehavior = if (isCompactHeight) {
        TopAppBarDefaults.pinnedScrollBehavior(topAppBarState)
    } else {
        TopAppBarDefaults.exitUntilCollapsedScrollBehavior(
            state = topAppBarState,
            canScroll = { pullToRefreshState.distanceFraction <= 0.01f || state.isRefreshing }
        )
    }

    // Only activate pull-to-refresh once the collapsing bar has returned to expanded height
    // so dragging down from the top expands the header first without triggering a refresh.
    val isTopBarExpanded by remember(isCompactHeight, topAppBarState) {
        derivedStateOf { isCompactHeight || topAppBarState.collapsedFraction < 0.01f }
    }

    val isListAtTop by remember(listState, gridState) {
        derivedStateOf {
            listState.firstVisibleItemIndex == 0 &&
                listState.firstVisibleItemScrollOffset == 0 &&
                gridState.firstVisibleItemIndex == 0 &&
                gridState.firstVisibleItemScrollOffset == 0
        }
    }

    val isPullingToRefresh by remember(pullToRefreshState) {
        derivedStateOf { pullToRefreshState.distanceFraction > 0.01f }
    }

    // Reset stale TopAppBarState.contentOffset whenever the list rests at the top or
    // during a downward pull-to-refresh drag so the header never sticks in scrolled state.
    LaunchedEffect(isListAtTop, isPullingToRefresh) {
        if (isListAtTop || isPullingToRefresh) {
            topAppBarState.contentOffset = 0f
        }
    }

    // Drive BOTH the TopAppBar and the pinned Search Bar wrapper from a single shared
    // elevated-header state so the two surfaces can never diverge in color.
    val isHeaderElevated by remember(isCompactHeight, topAppBarState) {
        derivedStateOf {
            if (isPullingToRefresh) {
                false
            } else if (isCompactHeight) {
                !isListAtTop
            } else {
                topAppBarState.collapsedFraction > 0.01f || !isListAtTop
            }
        }
    }
    val headerContainerColor by animateColorAsState(
        targetValue = if (isHeaderElevated) {
            MaterialTheme.colorScheme.surfaceContainer
        } else {
            MaterialTheme.colorScheme.surface
        },
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "header_container_color"
    )

    LaunchedEffect(isCompactHeight) {
        if (isCompactHeight) {
            topAppBarState.heightOffset = 0f
            topAppBarState.contentOffset = 0f
        }
    }

    val filteredApps = state.filteredApps
    val unlistedMatches = state.matchingUnlistedUserApps
    val matchedSharedDomain = state.matchedSharedDomain
    val trimmedQuery = state.searchQuery.trim()
    val showSystemBadges = trimmedQuery.isNotEmpty() || state.selectedFilter == AppFilter.ALL
    val canInspectQueryDirectly = InputValidator.isValidPackageName(trimmedQuery) &&
        state.apps.none { it.packageName == trimmedQuery }
    val userAppCount = state.apps.count { !it.isSystemApp }
    val unverifiedCount = state.apps.count { it.hasAnyUnverified }
    val conflictAppTotal = state.conflictsByPackage.size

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
            val titleContent: @Composable () -> Unit = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    LinkFixBrandMark(size = if (isCompactHeight) 24.dp else 28.dp)
                    Text(
                        text = stringResource(R.string.app_name),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            val actionsContent: @Composable RowScope.() -> Unit = {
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
            if (isCompactHeight) {
                if (isCompactSearchOpen && !state.isLoading) {
                    TopAppBar(
                        scrollBehavior = scrollBehavior,
                        windowInsets = topBarInsets,
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer
                        ),
                        navigationIcon = {
                            IconButton(
                                onClick = {
                                    if (state.searchQuery.isNotEmpty()) {
                                        onSearchChange("")
                                    }
                                    isCompactSearchOpen = false
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = stringResource(R.string.action_back)
                                )
                            }
                        },
                        title = {
                            TextField(
                                value = state.searchQuery,
                                onValueChange = onSearchChange,
                                placeholder = {
                                    Text(
                                        text = stringResource(R.string.search_placeholder),
                                        style = MaterialTheme.typography.bodyLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(
                                    onSearch = {
                                        focusManager.clearFocus()
                                        keyboardController?.hide()
                                    }
                                ),
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor = Color.Transparent,
                                    unfocusedContainerColor = Color.Transparent,
                                    disabledContainerColor = Color.Transparent,
                                    focusedIndicatorColor = Color.Transparent,
                                    unfocusedIndicatorColor = Color.Transparent,
                                    disabledIndicatorColor = Color.Transparent
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(compactSearchFocusRequester)
                            )
                        },
                        actions = {
                            if (state.searchQuery.isNotEmpty()) {
                                IconButton(onClick = { onSearchChange("") }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = stringResource(R.string.action_clear)
                                    )
                                }
                            }
                        }
                    )
                } else {
                    TopAppBar(
                        scrollBehavior = scrollBehavior,
                        windowInsets = topBarInsets,
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = headerContainerColor,
                            scrolledContainerColor = headerContainerColor
                        ),
                        title = titleContent,
                        actions = {
                            if (!state.isLoading) {
                                IconButton(onClick = { isCompactSearchOpen = true }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Search,
                                        contentDescription = stringResource(R.string.action_search)
                                    )
                                }
                            }
                            actionsContent()
                        }
                    )
                }
            } else {
                MediumTopAppBar(
                    scrollBehavior = scrollBehavior,
                    windowInsets = topBarInsets,
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = headerContainerColor,
                        scrolledContainerColor = headerContainerColor
                    ),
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
            if (state.isLoading) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.padding(24.dp)
                    ) {
                        ContainedLoadingIndicator()
                        Text(
                            text = stringResource(R.string.loading_app_links),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val innerWidthDp = (maxWidth - horizontalPadding * 2).value
                        .toInt()
                        .coerceAtLeast(0)
                    val useGrid = allowGrid &&
                        innerWidthDp >= AdaptiveLayoutInfo.MIN_TWO_COLUMN_INNER_WIDTH_DP
                    val sidePadding = if (useGrid) {
                        horizontalPadding
                    } else {
                        ((maxWidth - maxContentWidth) / 2).coerceAtLeast(horizontalPadding)
                    }
                    val emptyMinHeight = (maxHeight - 220.dp).coerceAtLeast(160.dp)
                    val isEmpty = filteredApps.isEmpty() && unlistedMatches.isEmpty()

                    LaunchedEffect(useGrid) {
                        if (useGrid) {
                            listState.scrollToItem(0)
                        } else {
                            gridState.scrollToItem(0)
                        }
                    }

                    Column(modifier = Modifier.fillMaxSize()) {
                        if (!isCompactHeight) {
                            Surface(
                                color = headerContainerColor,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                TextField(
                                    value = state.searchQuery,
                                    onValueChange = onSearchChange,
                                    placeholder = {
                                        Text(
                                            text = stringResource(R.string.search_placeholder),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.Search,
                                            contentDescription = null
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
                                    shape = SearchBarDefaults.inputFieldShape,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(
                                        onSearch = {
                                            focusManager.clearFocus()
                                            keyboardController?.hide()
                                        }
                                    ),
                                    colors = TextFieldDefaults.colors(
                                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        focusedIndicatorColor = Color.Transparent,
                                        unfocusedIndicatorColor = Color.Transparent,
                                        disabledIndicatorColor = Color.Transparent,
                                        focusedLeadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unfocusedLeadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        focusedTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unfocusedTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        focusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unfocusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(
                                            start = sidePadding,
                                            end = sidePadding,
                                            top = 4.dp,
                                            bottom = 8.dp
                                        )
                                )
                            }
                        }

                        if (state.isActionRunning) {
                            LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }

                        PullToRefreshBox(
                            isRefreshing = state.isRefreshing,
                            onRefresh = onRefresh,
                            state = pullToRefreshState,
                            enabled = isTopBarExpanded,
                            indicator = {
                                PullToRefreshDefaults.LoadingIndicator(
                                    state = pullToRefreshState,
                                    isRefreshing = state.isRefreshing,
                                    modifier = Modifier.align(Alignment.TopCenter)
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        ) {
                        if (useGrid) {
                            LazyVerticalGrid(
                                state = gridState,
                                columns = GridCells.Fixed(2),
                                contentPadding = PaddingValues(
                                    start = sidePadding,
                                    end = sidePadding,
                                    top = 4.dp,
                                    bottom = 24.dp
                                ),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                item(
                                    key = "filters_header",
                                    span = { GridItemSpan(maxLineSpan) }
                                ) {
                                    FiltersHeader(
                                        totalApps = state.apps.size,
                                        userAppCount = userAppCount,
                                        unverifiedCount = unverifiedCount,
                                        conflictAppTotal = conflictAppTotal,
                                        selectedFilter = state.selectedFilter,
                                        onFilterSelect = onFilterSelect
                                    )
                                }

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

                                if (isEmpty) {
                                    item(
                                        key = "empty_state",
                                        span = { GridItemSpan(maxLineSpan) }
                                    ) {
                                        EmptyAppsState(
                                            showAllButton = state.selectedFilter == AppFilter.USER_APPS &&
                                                state.searchQuery.isBlank() &&
                                                state.apps.isNotEmpty(),
                                            canInspectQueryDirectly = canInspectQueryDirectly,
                                            trimmedQuery = trimmedQuery,
                                            isActionRunning = state.isActionRunning,
                                            minHeight = emptyMinHeight,
                                            onShowAll = { onFilterSelect(AppFilter.ALL) },
                                            onInspectDirectPackage = { onInspectDirectPackage(trimmedQuery) }
                                        )
                                    }
                                } else {
                                    gridItems(
                                        items = filteredApps,
                                        key = { it.packageName }
                                    ) { app ->
                                        val hasConflict = !state.conflictsByPackage[app.packageName]
                                            .isNullOrEmpty()
                                        AppLinkCard(
                                            app = app,
                                            hasConflict = hasConflict,
                                            showSystemBadge = showSystemBadges,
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
                                            DirectQueryButton(
                                                trimmedQuery = trimmedQuery,
                                                enabled = !state.isActionRunning,
                                                onClick = { onInspectDirectPackage(trimmedQuery) }
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            // Single LazyColumn keeps the search TextField focused when filter
                            // results transition between empty and non-empty while typing.
                            LazyColumn(
                                state = listState,
                                contentPadding = PaddingValues(
                                    start = sidePadding,
                                    end = sidePadding,
                                    top = 4.dp,
                                    bottom = 24.dp
                                ),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                item(key = "filters_header") {
                                    FiltersHeader(
                                        totalApps = state.apps.size,
                                        userAppCount = userAppCount,
                                        unverifiedCount = unverifiedCount,
                                        conflictAppTotal = conflictAppTotal,
                                        selectedFilter = state.selectedFilter,
                                        onFilterSelect = onFilterSelect
                                    )
                                }

                                if (matchedSharedDomain != null) {
                                    item(key = "shared_domain_banner") {
                                        SharedDomainCompareBanner(
                                            domain = matchedSharedDomain.first,
                                            appCount = matchedSharedDomain.second.size,
                                            onClick = { onInspectDomain(matchedSharedDomain.first) }
                                        )
                                    }
                                }

                                if (isEmpty) {
                                    item(key = "empty_state") {
                                        EmptyAppsState(
                                            showAllButton = state.selectedFilter == AppFilter.USER_APPS &&
                                                state.searchQuery.isBlank() &&
                                                state.apps.isNotEmpty(),
                                            canInspectQueryDirectly = canInspectQueryDirectly,
                                            trimmedQuery = trimmedQuery,
                                            isActionRunning = state.isActionRunning,
                                            minHeight = emptyMinHeight,
                                            onShowAll = { onFilterSelect(AppFilter.ALL) },
                                            onInspectDirectPackage = { onInspectDirectPackage(trimmedQuery) }
                                        )
                                    }
                                } else {
                                    items(
                                        items = filteredApps,
                                        key = { it.packageName }
                                    ) { app ->
                                        val hasConflict = !state.conflictsByPackage[app.packageName]
                                            .isNullOrEmpty()
                                        AppLinkCard(
                                            app = app,
                                            hasConflict = hasConflict,
                                            showSystemBadge = showSystemBadges,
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
                                            DirectQueryButton(
                                                trimmedQuery = trimmedQuery,
                                                enabled = !state.isActionRunning,
                                                onClick = { onInspectDirectPackage(trimmedQuery) }
                                            )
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
}

@Composable
private fun FiltersHeader(
    totalApps: Int,
    userAppCount: Int,
    unverifiedCount: Int,
    conflictAppTotal: Int,
    selectedFilter: AppFilter,
    onFilterSelect: (AppFilter) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 2.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = if (conflictAppTotal > 0) {
                stringResource(
                    R.string.main_subtitle_with_conflicts,
                    totalApps,
                    conflictAppTotal
                )
            } else {
                stringResource(R.string.main_subtitle_apps_count, totalApps)
            },
            style = MaterialTheme.typography.labelMedium,
            color = if (conflictAppTotal > 0) {
                MaterialTheme.colorScheme.tertiary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp)
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AppFilter.entries.forEach { filter ->
                val count = when (filter) {
                    AppFilter.USER_APPS -> userAppCount
                    AppFilter.ALL -> totalApps
                    AppFilter.UNVERIFIED -> unverifiedCount
                    AppFilter.CONFLICTS -> conflictAppTotal
                }
                val selected = selectedFilter == filter
                val isConflictHighlight = filter == AppFilter.CONFLICTS && count > 0
                val chipColors = if (isConflictHighlight) {
                    FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        selectedLeadingIconColor = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                } else {
                    FilterChipDefaults.filterChipColors()
                }
                FilterChip(
                    selected = selected,
                    onClick = { onFilterSelect(filter) },
                    shape = CircleShape,
                    colors = chipColors,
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
    }
}

@Composable
private fun EmptyAppsState(
    showAllButton: Boolean,
    canInspectQueryDirectly: Boolean,
    trimmedQuery: String,
    isActionRunning: Boolean,
    minHeight: Dp,
    onShowAll: () -> Unit,
    onInspectDirectPackage: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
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
            if (showAllButton) {
                FilledTonalButton(
                    onClick = onShowAll,
                    shape = CircleShape
                ) {
                    Text(stringResource(R.string.action_show_all_apps))
                }
            }
            if (canInspectQueryDirectly) {
                FilledTonalButton(
                    onClick = onInspectDirectPackage,
                    enabled = !isActionRunning,
                    shape = CircleShape
                ) {
                    Text(stringResource(R.string.action_inspect_package, trimmedQuery))
                }
            }
        }
    }
}

@Composable
private fun DirectQueryButton(
    trimmedQuery: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        FilledTonalButton(
            onClick = onClick,
            enabled = enabled,
            shape = CircleShape
        ) {
            Text(stringResource(R.string.action_inspect_package, trimmedQuery))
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
        shape = MaterialTheme.shapes.medium,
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
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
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
    showSystemBadge: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor = if (isSelected) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val titleColor = if (isSelected) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val subtitleColor = if (isSelected) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = containerColor,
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
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(1.dp))
                LtrContent {
                    Text(
                        text = app.packageName,
                        style = MaterialTheme.typography.bodySmall,
                        color = subtitleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (app.linkHandlingAllowed) {
                        LtrContent {
                            StatusPill(
                                text = "${app.activeDomainCount}/${app.domains.size}",
                                containerColor = if (isSelected) {
                                    MaterialTheme.colorScheme.surfaceContainerLowest
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHighest
                                },
                                contentColor = if (isSelected) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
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
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else if (showSystemBadge && app.isSystemApp) {
                        StatusPill(
                            text = stringResource(R.string.badge_system),
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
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
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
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
        shape = MaterialTheme.shapes.medium,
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
