/*
 * SPDX-FileCopyrightText: Copyright (C) 2026 Mazen (Mazen-V500)
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This file is part of LinkFix.
 * LinkFix is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 */

package com.linkfix.app

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.linkfix.app.data.AppLanguage
import com.linkfix.app.data.AppLinksParser
import com.linkfix.app.data.ThemeMode
import com.linkfix.app.data.UserPreferences
import com.linkfix.app.model.AppLinkInfo
import com.linkfix.app.model.DomainConflict
import com.linkfix.app.model.DomainEntry
import com.linkfix.app.model.LinkHandlerCategory
import com.linkfix.app.model.LinkTestResult
import com.linkfix.app.model.ResolvedLinkHandler
import com.linkfix.app.model.TestLinkDiagnosis
import com.linkfix.app.shizuku.ShizukuStatus
import com.linkfix.app.ui.LinkFixUiState
import com.linkfix.app.ui.components.DomainAppsSheet
import com.linkfix.app.ui.components.OnboardingWalkthroughDialog
import com.linkfix.app.ui.components.TestLinkBottomSheet
import com.linkfix.app.ui.screens.AppDetailScreen
import com.linkfix.app.ui.screens.AppListScreen
import com.linkfix.app.ui.screens.SettingsScreen
import com.linkfix.app.ui.screens.ShizukuSetupScreen
import com.linkfix.app.ui.theme.LinkFixTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w360dp-h780dp-xxhdpi")
class ComposeUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private fun sampleApps(): List<AppLinkInfo> = listOf(
        AppLinkInfo(
            packageName = "com.twitter.androie",
            appLabel = "X old",
            isSystemApp = false,
            linkHandlingAllowed = true,
            domains = listOf(
                DomainEntry("x.com", "1024"),
                DomainEntry("twitter.com", "1024")
            )
        ),
        AppLinkInfo(
            packageName = "com.twitter.android",
            appLabel = "X",
            isSystemApp = false,
            linkHandlingAllowed = false,
            domains = listOf(
                DomainEntry("x.com", "approved"),
                DomainEntry("twitter.com", "verified")
            )
        ),
        AppLinkInfo(
            packageName = "com.google.android.youtube",
            appLabel = "YouTube",
            isSystemApp = true,
            linkHandlingAllowed = true,
            domains = listOf(DomainEntry("youtu.be", "verified"))
        )
    )

    @Test
    fun appListScreen_searchFilterChipsTopBarAndEmptyStateWorkCleanly() {
        val apps = sampleApps()
        val conflicts = AppLinksParser.computeConflicts(apps)
        val claims = AppLinksParser.indexDomainClaims(apps)
        var testLinkOpened = false
        var settingsOpened = false
        var inspectedDomain: String? = null

        composeRule.setContent {
            LinkFixTheme(darkTheme = false, dynamicColor = false) {
                var state by remember {
                    mutableStateOf(
                        LinkFixUiState(
                            shizukuStatus = ShizukuStatus.Ready,
                            apps = apps,
                            conflictsByPackage = conflicts,
                            claimsByDomain = claims
                        )
                    )
                }
                AppListScreen(
                    state = state,
                    snackbarHostState = remember { SnackbarHostState() },
                    onSearchChange = { q -> state = state.copy(searchQuery = q) },
                    onFilterSelect = { f -> state = state.copy(selectedFilter = f) },
                    onAppClick = {},
                    onInspectDirectPackage = {},
                    onInspectDomain = { inspectedDomain = it },
                    onRefresh = {},
                    onOpenTestLink = { testLinkOpened = true },
                    onOpenSettings = { settingsOpened = true }
                )
            }
        }

        // Default filter (My apps) shows user apps, hides system app YouTube
        composeRule.onNodeWithText("X old").assertIsDisplayed()
        composeRule.onNodeWithText("com.google.android.youtube").assertDoesNotExist()

        // Switching to All reveals system app YouTube
        composeRule.onNodeWithText("All (3)").performClick()
        composeRule.onNodeWithText("com.google.android.youtube").assertIsDisplayed()

        // Switching to Conflicts shows conflicted app
        composeRule.onNodeWithText("Conflicts (1)").performClick()
        composeRule.onNodeWithText("X old").assertIsDisplayed()

        // Switching to Unverified shows unverified app
        composeRule.onNodeWithText("Unverified (1)").performClick()
        composeRule.onNodeWithText("X old").assertIsDisplayed()

        // Global search finds system app YouTube even while on Unverified filter
        composeRule.onNodeWithText(context.getString(R.string.search_placeholder))
            .performTextInput("YouTube")
        composeRule.onNodeWithText("com.google.android.youtube").assertIsDisplayed()

        // Searching shared domain surfaces Compare banner
        composeRule.onNodeWithContentDescription(context.getString(R.string.action_clear)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.search_placeholder))
            .performTextInput("x.com")
        composeRule.onNodeWithText(context.getString(R.string.search_domain_compare_title, 2, "x.com"))
            .assertIsDisplayed()
            .performClick()
        assertEquals("x.com", inspectedDomain)

        // Top bar actions
        composeRule.onNodeWithContentDescription(context.getString(R.string.action_test_link)).performClick()
        composeRule.onNodeWithContentDescription(context.getString(R.string.settings_title)).performClick()
        assertTrue(testLinkOpened)
        assertTrue(settingsOpened)
    }

    @Test
    fun appDetailScreen_enforcesThreeStateBannerInlineEnableDisableAndOverflowMenu() {
        val conflictedApp = AppLinkInfo(
            packageName = "com.twitter.androie",
            appLabel = "X old",
            isSystemApp = false,
            linkHandlingAllowed = true,
            domains = listOf(
                DomainEntry("x.com", "1024"),
                DomainEntry("twitter.com", "1024")
            )
        )
        val cleanApp = AppLinkInfo(
            packageName = "com.twitter.androie",
            appLabel = "X old",
            isSystemApp = false,
            linkHandlingAllowed = true,
            domains = listOf(
                DomainEntry("x.com", "approved"),
                DomainEntry("twitter.com", "approved")
            )
        )

        var enableAllClicked = false
        var disableAllClicked = false
        var forceApproveClicked = false
        var resetConfirmed = false
        var currentApp by mutableStateOf(conflictedApp)
        var currentConflicts by mutableStateOf(listOf(DomainConflict("x.com", "com.twitter.android", "X")))

        composeRule.setContent {
            LinkFixTheme(darkTheme = true, dynamicColor = false) {
                AppDetailScreen(
                    app = currentApp,
                    conflicts = currentConflicts,
                    claimsByDomain = emptyMap(),
                    hasDomainToggleRejection = false,
                    isBusy = false,
                    snackbarHostState = remember { SnackbarHostState() },
                    onBack = {},
                    onToggleLinkHandling = {},
                    onToggleDomain = { _, _ -> },
                    onInspectDomain = {},
                    onEnableAll = { enableAllClicked = true },
                    onDisableAll = { disableAllClicked = true },
                    onForceApprove = { forceApproveClicked = true },
                    onResolveConflicts = {},
                    onReVerify = {},
                    onReset = { resetConfirmed = true },
                    onLaunchFailed = {}
                )
            }
        }

        // State 1 (CONFLICT): Conflict card shown, standalone Force approve hidden, inline Enable all shown
        composeRule.onNodeWithText(context.getString(R.string.detail_conflict_title)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.action_force_approve)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.action_enable_all))
            .assertIsDisplayed()
            .performClick()
        assertTrue(enableAllClicked)

        // State 2 (No conflict + 1024 domains): Full-width Force approve shown, Conflict card hidden
        composeRule.runOnIdle { currentConflicts = emptyList() }
        composeRule.onNodeWithText(context.getString(R.string.detail_conflict_title)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.action_force_approve))
            .assertIsDisplayed()
            .performClick()
        assertTrue(forceApproveClicked)

        // State 3 (Clean & all approved): BOTH hidden; inline toggle switches to Disable all
        composeRule.runOnIdle { currentApp = cleanApp }
        composeRule.onNodeWithText(context.getString(R.string.detail_conflict_title)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.action_force_approve)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.action_disable_all))
            .assertIsDisplayed()
            .performClick()
        assertTrue(disableAllClicked)

        // Overflow menu (⋮) still exposes manual Force approve and Reset with confirmation dialog
        composeRule.onNodeWithContentDescription(context.getString(R.string.action_more_options)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.action_force_approve)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.action_reset)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.reset_confirm_title)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.action_reset)).performClick()
        assertTrue(resetConfirmed)
    }

    @Test
    fun sheetsAndOnboardingWalkthrough_navigateAllStepsAndExpandGenericHandlers() {
        var onboardingFinished = false
        composeRule.setContent {
            LinkFixTheme(darkTheme = false, dynamicColor = false) {
                OnboardingWalkthroughDialog(onFinish = { onboardingFinished = true })
            }
        }

        // Navigate Page 0 -> 1 -> 2 -> 1 -> 2 -> 3 -> Get started
        composeRule.onNodeWithText(context.getString(R.string.onboarding_page_home_title)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.action_next)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.onboarding_page_filters_title)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.action_next)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.onboarding_page_detail_title)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.action_back)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.onboarding_page_filters_title)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.action_next)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.action_next)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.onboarding_page_menu_title)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.action_get_started)).performClick()
        assertTrue(onboardingFinished)
    }

    @Test
    fun testLinkAndDomainSheets_renderChooserGenericHandlersAndPrioritySwitch() {
        val result = LinkTestResult(
            normalizedUrl = "https://x.com/X/status/20",
            host = "x.com",
            resolvedComponentByPm = "com.hihonor.android.internal.app/.HwResolverActivity",
            defaultHandler = ResolvedLinkHandler(
                packageName = "com.hihonor.android.internal.app",
                activityName = ".HwResolverActivity",
                appLabel = context.getString(R.string.test_link_system_chooser),
                isDefault = true,
                isSystemChooser = true
            ),
            handlers = listOf(
                ResolvedLinkHandler(
                    packageName = "com.twitter.androie",
                    activityName = ".UrlInterpreterActivity",
                    appLabel = "X old",
                    isDefault = false,
                    category = LinkHandlerCategory.DEDICATED_APP,
                    linkHandlingAllowed = true,
                    matchedDomainEntry = DomainEntry("x.com", "1024")
                ),
                ResolvedLinkHandler(
                    packageName = "com.android.chrome",
                    activityName = ".Main",
                    appLabel = "Chrome",
                    isDefault = false,
                    category = LinkHandlerCategory.BROWSER
                ),
                ResolvedLinkHandler(
                    packageName = "com.deniscerri.ytdl",
                    activityName = ".ShareActivity",
                    appLabel = "YTDLnis",
                    isDefault = false,
                    category = LinkHandlerCategory.GENERIC_URL_HANDLER
                )
            ),
            diagnosis = TestLinkDiagnosis.COMPETING_HANDLERS
        )

        var showDomainSheet by mutableStateOf(false)
        var assignedPkg: String? = null
        val claims = AppLinksParser.indexDomainClaims(sampleApps())["x.com"]!!

        composeRule.setContent {
            LinkFixTheme(darkTheme = true, dynamicColor = false) {
                if (!showDomainSheet) {
                    TestLinkBottomSheet(
                        input = "https://x.com/X/status/20",
                        isLoading = false,
                        result = result,
                        error = null,
                        canInspectPackages = true,
                        onInputChange = {},
                        onRunTest = {},
                        onInspectPackage = {},
                        onDismiss = {}
                    )
                } else {
                    DomainAppsSheet(
                        domain = "x.com",
                        claims = claims,
                        preferredPackageName = "com.twitter.androie",
                        isBusy = false,
                        canMutate = true,
                        onOpenApp = {},
                        onAssignDomain = { pkg, _, _, _ -> assignedPkg = pkg },
                        onDismiss = {}
                    )
                }
            }
        }

        // System chooser card + dedicated app + true browser shown; generic handler collapsed until tapped
        composeRule.onNodeWithText(context.getString(R.string.test_link_system_chooser)).assertIsDisplayed()
        composeRule.onNodeWithText("X old").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Chrome").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("YTDLnis").assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.test_link_other_handlers, 1))
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithText("YTDLnis").performScrollTo().assertIsDisplayed()

        // Switch to DomainAppsSheet and verify 1-tap priority switch
        composeRule.runOnIdle { showDomainSheet = true }
        composeRule.onNodeWithText(context.getString(R.string.domain_apps_make_handler, "X old"))
            .assertIsDisplayed()
            .performClick()
        assertEquals("com.twitter.androie", assignedPkg)
    }

    @Test
    fun settingsAndSetupScreens_displayMazenCreditReplayGuideAndShizukuStates() {
        var guideReplayed = false
        var permissionRequested = false
        var showSetup by mutableStateOf(false)

        composeRule.setContent {
            LinkFixTheme(darkTheme = false, dynamicColor = false) {
                if (!showSetup) {
                    SettingsScreen(
                        preferences = UserPreferences(themeMode = ThemeMode.LIGHT, shellLogsEnabled = true),
                        currentLanguage = AppLanguage.EN,
                        canManageLinks = true,
                        hasApps = true,
                        isBusy = false,
                        logCount = 3,
                        snackbarHostState = remember { SnackbarHostState() },
                        onBack = {},
                        onSelectTheme = {},
                        onToggleDynamicColor = {},
                        onToggleShellLogs = {},
                        onSelectLanguage = {},
                        onExportBackup = {},
                        onImportBackup = {},
                        onOpenLogs = {},
                        onOpenGuide = { guideReplayed = true },
                        onShowMessage = {}
                    )
                } else {
                    ShizukuSetupScreen(
                        status = ShizukuStatus.PermissionRequired,
                        snackbarHostState = remember { SnackbarHostState() },
                        onRequestPermission = { permissionRequested = true },
                        onRecheck = {},
                        onOpenTestLink = {},
                        onOpenSettings = {}
                    )
                }
            }
        }

        // Scroll to About section and verify Mazen credit, GitHub repo, GPLv3 license, and User guide replay
        composeRule.onNodeWithText(context.getString(R.string.about_credit))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Mazen-V500/LinkFix")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.about_license_value))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.settings_user_guide_title))
            .performScrollTo()
            .performClick()
        assertTrue(guideReplayed)

        // Verify ShizukuSetupScreen PermissionRequired state
        composeRule.runOnIdle { showSetup = true }
        composeRule.onNodeWithText(context.getString(R.string.shizuku_grant_permission))
            .assertIsDisplayed()
            .performClick()
        assertTrue(permissionRequested)
    }

    @Test
    @Config(sdk = [35], qualifiers = "ar-rSA-ldrtl-w360dp-h780dp-xxhdpi")
    fun rtlArabicDarkModeCompactPhone_rendersDetailHomeAndSettingsWithoutClipping() {
        val apps = sampleApps()
        val conflicts = AppLinksParser.computeConflicts(apps)
        val claims = AppLinksParser.indexDomainClaims(apps)
        val arContext = ApplicationProvider.getApplicationContext<Context>()
        var screenMode by mutableStateOf(0)

        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                LinkFixTheme(darkTheme = true, dynamicColor = false) {
                    Box(modifier = Modifier.size(360.dp, 780.dp)) {
                        when (screenMode) {
                            0 -> AppDetailScreen(
                                app = apps.first(),
                                conflicts = conflicts[apps.first().packageName].orEmpty(),
                                claimsByDomain = claims,
                                hasDomainToggleRejection = false,
                                isBusy = false,
                                snackbarHostState = remember { SnackbarHostState() },
                                onBack = {},
                                onToggleLinkHandling = {},
                                onToggleDomain = { _, _ -> },
                                onInspectDomain = {},
                                onEnableAll = {},
                                onDisableAll = {},
                                onForceApprove = {},
                                onResolveConflicts = {},
                                onReVerify = {},
                                onReset = {},
                                onLaunchFailed = {}
                            )
                            1 -> AppListScreen(
                                state = LinkFixUiState(
                                    shizukuStatus = ShizukuStatus.Ready,
                                    apps = apps,
                                    conflictsByPackage = conflicts,
                                    claimsByDomain = claims
                                ),
                                snackbarHostState = remember { SnackbarHostState() },
                                onSearchChange = {},
                                onFilterSelect = {},
                                onAppClick = {},
                                onInspectDirectPackage = {},
                                onInspectDomain = {},
                                onRefresh = {},
                                onOpenTestLink = {},
                                onOpenSettings = {}
                            )
                            else -> SettingsScreen(
                                preferences = UserPreferences(themeMode = ThemeMode.DARK),
                                currentLanguage = AppLanguage.AR,
                                canManageLinks = true,
                                hasApps = true,
                                isBusy = false,
                                logCount = 0,
                                snackbarHostState = remember { SnackbarHostState() },
                                onBack = {},
                                onSelectTheme = {},
                                onToggleDynamicColor = {},
                                onToggleShellLogs = {},
                                onSelectLanguage = {},
                                onExportBackup = {},
                                onImportBackup = {},
                                onOpenLogs = {},
                                onOpenGuide = {},
                                onShowMessage = {}
                            )
                        }
                    }
                }
            }
        }

        // 1. Arabic RTL Detail screen on 360dp compact phone
        val conflictBounds = composeRule
            .onNodeWithText(arContext.getString(R.string.action_resolve_conflicts))
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue("Conflict CTA must fit inside 360dp width: $conflictBounds", conflictBounds.right <= 360.dp)
        assertTrue("Conflict CTA must have positive height", conflictBounds.bottom > conflictBounds.top)

        val enableAllBounds = composeRule
            .onNodeWithText(arContext.getString(R.string.action_enable_all))
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue("Enable all pill must fit inside 360dp width: $enableAllBounds", enableAllBounds.right <= 360.dp)
        assertTrue("Enable all pill must stay on screen (left >= 0): $enableAllBounds", enableAllBounds.left >= 0.dp)

        // 2. Arabic RTL Home screen on 360dp compact phone
        composeRule.runOnIdle { screenMode = 1 }
        val homeSearchBounds = composeRule
            .onNodeWithText(arContext.getString(R.string.search_placeholder))
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue("Search bar must fit inside 360dp width: $homeSearchBounds", homeSearchBounds.right <= 360.dp)

        // 3. Arabic RTL Settings screen with Mazen logo & credit on 360dp compact phone
        composeRule.runOnIdle { screenMode = 2 }
        val creditBounds = composeRule
            .onNodeWithText(arContext.getString(R.string.about_credit))
            .performScrollTo()
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue("Arabic credit must fit inside 360dp width: $creditBounds", creditBounds.right <= 360.dp)
        assertTrue("Arabic credit must stay on screen (left >= 0): $creditBounds", creditBounds.left >= 0.dp)
    }
}
