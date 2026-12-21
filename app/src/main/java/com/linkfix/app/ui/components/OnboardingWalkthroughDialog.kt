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

import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Launch
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.ToggleOn
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.linkfix.app.R
import com.linkfix.app.ui.theme.AdaptiveLayoutInfo
import kotlinx.coroutines.launch

private data class WalkthroughFeatureItem(
    val icon: ImageVector,
    @StringRes val titleRes: Int,
    @StringRes val bodyRes: Int
)

private data class WalkthroughPage(
    val headerIcon: ImageVector,
    @StringRes val titleRes: Int,
    @StringRes val subtitleRes: Int,
    val items: List<WalkthroughFeatureItem>
)

private val WALKTHROUGH_PAGES = listOf(
    WalkthroughPage(
        headerIcon = Icons.Rounded.TravelExplore,
        titleRes = R.string.onboarding_page_home_title,
        subtitleRes = R.string.onboarding_page_home_subtitle,
        items = listOf(
            WalkthroughFeatureItem(
                icon = Icons.Rounded.TravelExplore,
                titleRes = R.string.action_test_link,
                bodyRes = R.string.onboarding_item_test_link
            ),
            WalkthroughFeatureItem(
                icon = Icons.Rounded.Settings,
                titleRes = R.string.settings_title,
                bodyRes = R.string.onboarding_item_settings
            ),
            WalkthroughFeatureItem(
                icon = Icons.Rounded.Search,
                titleRes = R.string.onboarding_item_search_title,
                bodyRes = R.string.onboarding_item_search_body
            )
        )
    ),
    WalkthroughPage(
        headerIcon = Icons.Rounded.FilterList,
        titleRes = R.string.onboarding_page_filters_title,
        subtitleRes = R.string.onboarding_page_filters_subtitle,
        items = listOf(
            WalkthroughFeatureItem(
                icon = Icons.Rounded.FilterList,
                titleRes = R.string.filter_my_apps,
                bodyRes = R.string.onboarding_filter_my_apps
            ),
            WalkthroughFeatureItem(
                icon = Icons.Rounded.FilterList,
                titleRes = R.string.filter_all,
                bodyRes = R.string.onboarding_filter_all
            ),
            WalkthroughFeatureItem(
                icon = Icons.Rounded.FilterList,
                titleRes = R.string.filter_unverified,
                bodyRes = R.string.onboarding_filter_unverified
            ),
            WalkthroughFeatureItem(
                icon = Icons.Rounded.FilterList,
                titleRes = R.string.filter_conflicts,
                bodyRes = R.string.onboarding_filter_conflicts
            )
        )
    ),
    WalkthroughPage(
        headerIcon = Icons.Rounded.Tune,
        titleRes = R.string.onboarding_page_detail_title,
        subtitleRes = R.string.onboarding_page_detail_subtitle,
        items = listOf(
            WalkthroughFeatureItem(
                icon = Icons.Rounded.ToggleOn,
                titleRes = R.string.detail_open_supported_links,
                bodyRes = R.string.onboarding_detail_master
            ),
            WalkthroughFeatureItem(
                icon = Icons.Rounded.Bolt,
                titleRes = R.string.onboarding_detail_smart_title,
                bodyRes = R.string.onboarding_detail_smart_body
            ),
            WalkthroughFeatureItem(
                icon = Icons.Rounded.Layers,
                titleRes = R.string.onboarding_detail_domains_title,
                bodyRes = R.string.onboarding_detail_domains_body
            )
        )
    ),
    WalkthroughPage(
        headerIcon = Icons.Rounded.MoreVert,
        titleRes = R.string.onboarding_page_menu_title,
        subtitleRes = R.string.onboarding_page_menu_subtitle,
        items = listOf(
            WalkthroughFeatureItem(
                icon = Icons.AutoMirrored.Rounded.Launch,
                titleRes = R.string.onboarding_menu_system_title,
                bodyRes = R.string.onboarding_menu_system_body
            ),
            WalkthroughFeatureItem(
                icon = Icons.Rounded.Bolt,
                titleRes = R.string.onboarding_menu_manual_title,
                bodyRes = R.string.onboarding_menu_manual_body
            ),
            WalkthroughFeatureItem(
                icon = Icons.Rounded.RestartAlt,
                titleRes = R.string.onboarding_menu_reset_title,
                bodyRes = R.string.onboarding_menu_reset_body
            )
        )
    )
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun OnboardingWalkthroughDialog(
    onFinish: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pagerState = rememberPagerState(pageCount = { WALKTHROUGH_PAGES.size })
    val scope = rememberCoroutineScope()
    val windowHeightDp = with(LocalDensity.current) {
        LocalWindowInfo.current.containerSize.height.toDp()
    }
    val maxBodyHeight = (windowHeightDp * 0.56f).coerceIn(220.dp, 460.dp)
    val isLastPage = pagerState.currentPage == WALKTHROUGH_PAGES.lastIndex

    Dialog(
        onDismissRequest = onFinish,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 24.dp)
                .widthIn(max = AdaptiveLayoutInfo.MAX_SHEET_WIDTH)
                .imePadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LinkFixBrandMark(size = 24.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.onboarding_header),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (!isLastPage) {
                        TextButton(onClick = onFinish) {
                            Text(stringResource(R.string.action_skip))
                        }
                    }
                }

                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxBodyHeight)
                ) { pageIndex ->
                    val page = WALKTHROUGH_PAGES[pageIndex]
                    WalkthroughPageContent(
                        page = page,
                        isFilterPage = pageIndex == 1
                    )
                }

                // Animated M3 Expressive step indicators
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(WALKTHROUGH_PAGES.size) { index ->
                        val active = index == pagerState.currentPage
                        val dotWidth by animateDpAsState(
                            targetValue = if (active) 24.dp else 8.dp,
                            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                            label = "onboarding_dot_width"
                        )
                        val dotColor by animateColorAsState(
                            targetValue = if (active) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outlineVariant
                            },
                            animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                            label = "onboarding_dot_color"
                        )
                        Box(
                            modifier = Modifier
                                .height(8.dp)
                                .width(dotWidth)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    if (pagerState.currentPage > 0) {
                        TextButton(
                            onClick = {
                                scope.launch {
                                    pagerState.animateScrollToPage(pagerState.currentPage - 1)
                                }
                            }
                        ) {
                            Text(stringResource(R.string.action_back))
                        }
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }

                    Button(
                        onClick = {
                            if (isLastPage) {
                                onFinish()
                            } else {
                                scope.launch {
                                    pagerState.animateScrollToPage(pagerState.currentPage + 1)
                                }
                            }
                        },
                        shape = CircleShape
                    ) {
                        Text(
                            text = stringResource(
                                if (isLastPage) {
                                    R.string.action_get_started
                                } else {
                                    R.string.action_next
                                }
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WalkthroughPageContent(
    page: WalkthroughPage,
    isFilterPage: Boolean
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = page.headerIcon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(page.titleRes),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = stringResource(page.subtitleRes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            page.items.forEachIndexed { idx, item ->
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (isFilterPage) {
                            val (chipBg, chipFg) = when (idx) {
                                0 -> MaterialTheme.colorScheme.primaryContainer to
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                1 -> MaterialTheme.colorScheme.secondaryContainer to
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                2 -> MaterialTheme.colorScheme.surfaceContainerHighest to
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                else -> MaterialTheme.colorScheme.tertiaryContainer to
                                    MaterialTheme.colorScheme.onTertiaryContainer
                            }
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                StatusPill(
                                    text = stringResource(item.titleRes),
                                    containerColor = chipBg,
                                    contentColor = chipFg
                                )
                                Text(
                                    text = stringResource(item.bodyRes),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(20.dp)
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = stringResource(item.titleRes),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = stringResource(item.bodyRes),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
