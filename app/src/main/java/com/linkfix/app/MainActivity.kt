/*
 * SPDX-FileCopyrightText: 2026 Mazen-V500 and LinkFix contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This file is part of LinkFix.
 * LinkFix is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 */

package com.linkfix.app

import android.graphics.Color
import android.os.Bundle
import androidx.activity.BackEventCompat
import androidx.activity.SystemBarStyle
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.ViewModelProvider
import com.linkfix.app.data.AppLanguage
import com.linkfix.app.data.ThemeMode
import com.linkfix.app.shizuku.ShizukuStatus
import com.linkfix.app.ui.LinkFixUiState
import com.linkfix.app.ui.LinkFixViewModel
import com.linkfix.app.ui.components.CrashReportDialog
import com.linkfix.app.ui.components.DomainAppsSheet
import com.linkfix.app.ui.components.ImportSummaryDialog
import com.linkfix.app.ui.components.ShellLogsDialog
import com.linkfix.app.ui.components.TestLinkBottomSheet
import com.linkfix.app.ui.components.copyToClipboard
import com.linkfix.app.ui.screens.AppDetailScreen
import com.linkfix.app.ui.screens.AppListScreen
import com.linkfix.app.ui.screens.SettingsScreen
import com.linkfix.app.ui.screens.ShizukuSetupScreen
import com.linkfix.app.ui.theme.LinkFixTheme
import kotlinx.coroutines.CancellationException
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private sealed interface AppRoute {
    data object Setup : AppRoute
    data object Home : AppRoute
    data class Detail(val packageName: String) : AppRoute
    data object Settings : AppRoute
}

class MainActivity : AppCompatActivity() {

    private lateinit var viewModel: LinkFixViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        viewModel = ViewModelProvider(
            this,
            ViewModelProvider.AndroidViewModelFactory.getInstance(application)
        )[LinkFixViewModel::class.java]

        setContent {
            val state by viewModel.uiState.collectAsState()
            val systemDark = isSystemInDarkTheme()
            val darkTheme = when (state.preferences.themeMode) {
                ThemeMode.SYSTEM -> systemDark
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            DisposableEffect(darkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(
                        Color.TRANSPARENT,
                        Color.TRANSPARENT
                    ) { darkTheme },
                    navigationBarStyle = SystemBarStyle.auto(
                        Color.TRANSPARENT,
                        Color.TRANSPARENT
                    ) { darkTheme }
                )
                onDispose {}
            }

            LinkFixTheme(
                darkTheme = darkTheme,
                dynamicColor = state.preferences.dynamicColor
            ) {
                LinkFixApp(
                    state = state,
                    viewModel = viewModel
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.onResume()
    }
}

@Composable
private fun LinkFixApp(
    state: LinkFixUiState,
    viewModel: LinkFixViewModel
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    val currentLanguage = remember(configuration) {
        AppLanguage.fromLanguageTags(AppCompatDelegate.getApplicationLocales().toLanguageTags())
    }

    val copiedLogsMsg = stringResource(R.string.msg_logs_copied)
    val launchFailedMsg = stringResource(R.string.error_launch_app_failed)

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            viewModel.exportBackupToUri(uri)
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importBackupFromUri(uri)
        }
    }

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    val shizukuReady = state.shizukuStatus is ShizukuStatus.Ready
    val selectedPkg = state.selectedApp?.packageName
    val route = when {
        state.showSettings -> AppRoute.Settings
        !shizukuReady -> AppRoute.Setup
        selectedPkg != null -> AppRoute.Detail(selectedPkg)
        else -> AppRoute.Home
    }
    val canNavigateBack = route is AppRoute.Settings || route is AppRoute.Detail

    var predictiveBackProgress by remember { mutableFloatStateOf(0f) }
    var predictiveBackEdge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }

    LaunchedEffect(route) {
        predictiveBackProgress = 0f
    }

    PredictiveBackHandler(enabled = canNavigateBack) { progressFlow ->
        try {
            progressFlow.collect { event ->
                predictiveBackProgress = event.progress.coerceIn(0f, 1f)
                predictiveBackEdge = event.swipeEdge
            }
            predictiveBackProgress = 0f
            when (route) {
                is AppRoute.Settings -> viewModel.closeSettings()
                is AppRoute.Detail -> viewModel.closeAppDetail()
                AppRoute.Home, AppRoute.Setup -> Unit
            }
        } catch (_: CancellationException) {
            predictiveBackProgress = 0f
        }
    }

    state.lastCrashTrace?.let { trace ->
        CrashReportDialog(
            trace = trace,
            onCopyAndDismiss = {
                copyToClipboard(context, "LinkFix Crash", trace)
                viewModel.dismissCrashReport()
            },
            onDismiss = viewModel::dismissCrashReport
        )
    }

    if (state.showLogsDialog) {
        ShellLogsDialog(
            logs = state.commandLogs,
            onCopy = { allLogs ->
                copyToClipboard(context, "LinkFix Logs", allLogs)
                viewModel.setShowLogsDialog(false)
                viewModel.showMessage(copiedLogsMsg)
            },
            onClear = {
                viewModel.clearLogs()
                viewModel.setShowLogsDialog(false)
            },
            onDismiss = { viewModel.setShowLogsDialog(false) }
        )
    }

    if (state.showTestLinkSheet) {
        TestLinkBottomSheet(
            input = state.testLinkInput,
            isLoading = state.isTestingLink,
            result = state.testLinkResult,
            error = state.testLinkError,
            canInspectPackages = shizukuReady,
            onInputChange = viewModel::updateTestLinkInput,
            onRunTest = { viewModel.runTestLink() },
            onInspectPackage = { pkg -> viewModel.inspectAndOpenPackage(pkg) },
            onDismiss = viewModel::closeTestLinkSheet
        )
    }

    state.inspectedDomain?.let { domainKey ->
        val claims = state.claimsByDomain[domainKey].orEmpty()
        if (claims.isNotEmpty()) {
            DomainAppsSheet(
                domain = claims.first().domain,
                claims = claims,
                preferredPackageName = (route as? AppRoute.Detail)?.packageName,
                isBusy = state.isActionRunning,
                canMutate = shizukuReady,
                onOpenApp = viewModel::openApp,
                onAssignDomain = viewModel::assignDomainToApp,
                onDismiss = viewModel::closeDomainSheet
            )
        }
    }

    state.importSummary?.let { summary ->
        ImportSummaryDialog(
            summary = summary,
            onDismiss = viewModel::dismissImportSummary
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        AnimatedContent(
            targetState = route,
            transitionSpec = {
                val isRootToChild = (initialState is AppRoute.Home || initialState is AppRoute.Setup) &&
                    (targetState is AppRoute.Detail || targetState is AppRoute.Settings)
                val isChildToRoot = (initialState is AppRoute.Detail || initialState is AppRoute.Settings) &&
                    (targetState is AppRoute.Home || targetState is AppRoute.Setup)
                val dir = if (isRtl) -1 else 1
                when {
                    isRootToChild -> {
                        (slideInHorizontally(tween(260, easing = FastOutSlowInEasing)) { it / 4 * dir } +
                            fadeIn(tween(200))) togetherWith
                            (slideOutHorizontally(tween(260, easing = FastOutSlowInEasing)) { -it / 8 * dir } +
                                fadeOut(tween(150)))
                    }
                    isChildToRoot -> {
                        (slideInHorizontally(tween(260, easing = FastOutSlowInEasing)) { -it / 6 * dir } +
                            fadeIn(tween(200))) togetherWith
                            (slideOutHorizontally(tween(220, easing = FastOutSlowInEasing)) { it / 4 * dir } +
                                fadeOut(tween(150)))
                    }
                    else -> fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                }
            },
            label = "app_route_transition"
        ) { target ->
            val applyPredictiveBack = target is AppRoute.Detail || target is AppRoute.Settings
            val progress = if (applyPredictiveBack) predictiveBackProgress else 0f
            val shiftSign = if (predictiveBackEdge == BackEventCompat.EDGE_RIGHT) -1f else 1f
            val containerModifier = if (applyPredictiveBack) {
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val scale = 1f - (progress * 0.08f)
                        scaleX = scale
                        scaleY = scale
                        translationX = progress * size.width * 0.08f * shiftSign
                        if (progress > 0f) {
                            clip = true
                            shape = RoundedCornerShape((progress * 24f).dp)
                        }
                    }
            } else {
                Modifier.fillMaxSize()
            }

            Box(modifier = containerModifier) {
                when (target) {
                    AppRoute.Setup -> ShizukuSetupScreen(
                        status = state.shizukuStatus,
                        snackbarHostState = snackbarHostState,
                        onRequestPermission = viewModel::requestShizukuPermission,
                        onRecheck = viewModel::recheckShizuku,
                        onOpenTestLink = { viewModel.openTestLinkSheet() },
                        onOpenSettings = viewModel::openSettings
                    )

                    AppRoute.Home -> AppListScreen(
                        state = state,
                        snackbarHostState = snackbarHostState,
                        onSearchChange = viewModel::updateSearch,
                        onFilterSelect = viewModel::selectFilter,
                        onAppClick = viewModel::openApp,
                        onInspectDirectPackage = viewModel::inspectAndOpenPackage,
                        onInspectDomain = viewModel::openDomainSheet,
                        onRefresh = { viewModel.refreshApps(isPullToRefresh = true) },
                        onOpenTestLink = { viewModel.openTestLinkSheet() },
                        onOpenSettings = viewModel::openSettings
                    )

                    is AppRoute.Detail -> {
                        val selected = state.apps.find { it.packageName == target.packageName }
                        if (selected != null) {
                            AppDetailScreen(
                                app = selected,
                                conflicts = state.conflictsByPackage[selected.packageName].orEmpty(),
                                claimsByDomain = state.claimsByDomain,
                                isBusy = state.isActionRunning,
                                snackbarHostState = snackbarHostState,
                                onBack = viewModel::closeAppDetail,
                                onToggleLinkHandling = { viewModel.toggleLinkHandling(selected, it) },
                                onToggleDomain = { domain, checked ->
                                    viewModel.toggleSingleDomain(selected, domain, checked)
                                },
                                onInspectDomain = viewModel::openDomainSheet,
                                onEnableAll = { viewModel.enableAllDomains(selected) },
                                onForceApprove = { viewModel.forceApprove(selected) },
                                onResolveConflicts = { viewModel.resolveConflictsAndApprove(selected) },
                                onReVerify = { viewModel.reVerifyLinks(selected) },
                                onReset = { viewModel.resetLinks(selected) },
                                onLaunchFailed = { viewModel.showMessage(launchFailedMsg) }
                            )
                        }
                    }

                    AppRoute.Settings -> SettingsScreen(
                        preferences = state.preferences,
                        currentLanguage = currentLanguage,
                        canManageLinks = shizukuReady,
                        hasApps = state.apps.isNotEmpty(),
                        isBusy = state.isActionRunning,
                        logCount = state.commandLogs.size,
                        snackbarHostState = snackbarHostState,
                        onBack = viewModel::closeSettings,
                        onSelectTheme = viewModel::setThemeMode,
                        onToggleDynamicColor = viewModel::setDynamicColor,
                        onSelectLanguage = { language ->
                            val locales = if (language == AppLanguage.SYSTEM) {
                                LocaleListCompat.getEmptyLocaleList()
                            } else {
                                LocaleListCompat.forLanguageTags(language.tag)
                            }
                            AppCompatDelegate.setApplicationLocales(locales)
                        },
                        onExportBackup = {
                            val date = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)
                            exportLauncher.launch("linkfix-backup-$date.json")
                        },
                        onImportBackup = {
                            importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                        },
                        onOpenLogs = { viewModel.setShowLogsDialog(true) }
                    )
                }
            }
        }
    }
}
