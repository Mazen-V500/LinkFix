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
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import com.linkfix.app.shizuku.ShizukuStatus
import com.linkfix.app.ui.LinkFixViewModel
import com.linkfix.app.ui.components.AboutBottomSheet
import com.linkfix.app.ui.components.CrashReportDialog
import com.linkfix.app.ui.components.ImportSummaryDialog
import com.linkfix.app.ui.components.ShellLogsDialog
import com.linkfix.app.ui.components.TestLinkBottomSheet
import com.linkfix.app.ui.components.copyToClipboard
import com.linkfix.app.ui.screens.AppDetailScreen
import com.linkfix.app.ui.screens.AppListScreen
import com.linkfix.app.ui.screens.ShizukuSetupScreen
import com.linkfix.app.ui.theme.LinkFixTheme
import kotlinx.coroutines.CancellationException
import java.time.LocalDate
import java.time.format.DateTimeFormatter

class MainActivity : ComponentActivity() {

    private lateinit var viewModel: LinkFixViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        viewModel = ViewModelProvider(
            this,
            ViewModelProvider.AndroidViewModelFactory.getInstance(application)
        )[LinkFixViewModel::class.java]

        setContent {
            val darkTheme = isSystemInDarkTheme()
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

            LinkFixTheme(darkTheme = darkTheme) {
                LinkFixApp(viewModel = viewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.onResume()
    }
}

@Composable
private fun LinkFixApp(viewModel: LinkFixViewModel) {
    val state by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val layoutDirection = LocalLayoutDirection.current
    val isRtl = layoutDirection == LayoutDirection.Rtl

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

    var predictiveBackProgress by remember { mutableFloatStateOf(0f) }
    var predictiveBackEdge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }
    val hasSelectedApp = state.selectedApp != null

    LaunchedEffect(hasSelectedApp) {
        if (!hasSelectedApp) {
            predictiveBackProgress = 0f
        }
    }

    PredictiveBackHandler(enabled = hasSelectedApp) { progressFlow ->
        try {
            progressFlow.collect { event ->
                predictiveBackProgress = event.progress.coerceIn(0f, 1f)
                predictiveBackEdge = event.swipeEdge
            }
            predictiveBackProgress = 0f
            viewModel.closeAppDetail()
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

    if (state.showAboutSheet) {
        AboutBottomSheet(onDismiss = { viewModel.setShowAboutSheet(false) })
    }

    if (state.showTestLinkSheet) {
        TestLinkBottomSheet(
            input = state.testLinkInput,
            isLoading = state.isTestingLink,
            result = state.testLinkResult,
            error = state.testLinkError,
            canInspectPackages = state.shizukuStatus is ShizukuStatus.Ready,
            onInputChange = viewModel::updateTestLinkInput,
            onRunTest = { viewModel.runTestLink() },
            onInspectPackage = { pkg -> viewModel.inspectAndOpenPackage(pkg) },
            onDismiss = viewModel::closeTestLinkSheet
        )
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
        if (state.shizukuStatus !is ShizukuStatus.Ready) {
            ShizukuSetupScreen(
                status = state.shizukuStatus,
                snackbarHostState = snackbarHostState,
                onRequestPermission = viewModel::requestShizukuPermission,
                onRecheck = viewModel::recheckShizuku,
                onOpenTestLink = { viewModel.openTestLinkSheet() },
                onOpenAbout = { viewModel.setShowAboutSheet(true) }
            )
        } else {
            AnimatedContent(
                targetState = state.selectedPackageName,
                transitionSpec = {
                    val forward = targetState != null && initialState == null
                    val dir = if (isRtl) -1 else 1
                    if (forward) {
                        (slideInHorizontally(tween(280, easing = FastOutSlowInEasing)) { it / 4 * dir } +
                            fadeIn(tween(220))) togetherWith
                            (slideOutHorizontally(tween(280, easing = FastOutSlowInEasing)) { -it / 8 * dir } +
                                fadeOut(tween(160)))
                    } else {
                        (slideInHorizontally(tween(280, easing = FastOutSlowInEasing)) { -it / 6 * dir } +
                            fadeIn(tween(220))) togetherWith
                            (slideOutHorizontally(tween(240, easing = FastOutSlowInEasing)) { it / 4 * dir } +
                                fadeOut(tween(160)))
                    }
                },
                label = "main_detail_transition"
            ) { targetPkg ->
                val selected = targetPkg?.let { pkg -> state.apps.find { it.packageName == pkg } }
                if (selected != null) {
                    val progress = predictiveBackProgress
                    val shiftSign = if (predictiveBackEdge == BackEventCompat.EDGE_RIGHT) -1f else 1f
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val scale = 1f - (progress * 0.08f)
                                scaleX = scale
                                scaleY = scale
                                translationX = progress * size.width * 0.08f * shiftSign
                                if (progress > 0f) {
                                    clip = true
                                    shape = RoundedCornerShape((progress * 28f).dp)
                                }
                            }
                    ) {
                        AppDetailScreen(
                            app = selected,
                            conflicts = state.conflictsByPackage[selected.packageName].orEmpty(),
                            isBusy = state.isActionRunning,
                            snackbarHostState = snackbarHostState,
                            onBack = viewModel::closeAppDetail,
                            onOpenLogs = { viewModel.setShowLogsDialog(true) },
                            onToggleLinkHandling = { viewModel.toggleLinkHandling(selected, it) },
                            onToggleDomain = { domain, checked ->
                                viewModel.toggleSingleDomain(selected, domain, checked)
                            },
                            onEnableAll = { viewModel.enableAllDomains(selected) },
                            onForceApprove = { viewModel.forceApprove(selected) },
                            onResolveConflicts = { viewModel.resolveConflictsAndApprove(selected) },
                            onReVerify = { viewModel.reVerifyLinks(selected) },
                            onReset = { viewModel.resetLinks(selected) },
                            onLaunchFailed = { viewModel.showMessage(launchFailedMsg) }
                        )
                    }
                } else {
                    AppListScreen(
                        state = state,
                        snackbarHostState = snackbarHostState,
                        onSearchChange = viewModel::updateSearch,
                        onFilterSelect = viewModel::selectFilter,
                        onAppClick = viewModel::openApp,
                        onInspectDirectPackage = viewModel::inspectAndOpenPackage,
                        onRefresh = viewModel::refreshApps,
                        onOpenTestLink = { viewModel.openTestLinkSheet() },
                        onExportBackup = {
                            val date = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)
                            exportLauncher.launch("linkfix-backup-$date.json")
                        },
                        onImportBackup = {
                            importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                        },
                        onOpenLogs = { viewModel.setShowLogsDialog(true) },
                        onOpenAbout = { viewModel.setShowAboutSheet(true) }
                    )
                }
            }
        }
    }
}
