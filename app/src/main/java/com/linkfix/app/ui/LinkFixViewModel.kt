/*
 * SPDX-FileCopyrightText: Copyright (C) 2026 Mazen (Mazen-V500)
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This file is part of LinkFix.
 * LinkFix is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 */

package com.linkfix.app.ui

import android.app.Application
import android.net.Uri
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.linkfix.app.BuildConfig
import com.linkfix.app.LinkFixApplication
import com.linkfix.app.R
import com.linkfix.app.data.AppLinksParser
import com.linkfix.app.data.AppLinksRepository
import com.linkfix.app.data.AppPreferences
import com.linkfix.app.data.BackupCodec
import com.linkfix.app.data.ThemeMode
import com.linkfix.app.data.UserPreferences
import com.linkfix.app.model.AppFilter
import com.linkfix.app.model.AppLinkInfo
import com.linkfix.app.model.BackupImportSummary
import com.linkfix.app.model.DomainClaim
import com.linkfix.app.model.DomainConflict
import com.linkfix.app.model.InstalledUserApp
import com.linkfix.app.model.LinkTestResult
import com.linkfix.app.shizuku.ShellExecutor
import com.linkfix.app.shizuku.ShizukuManager
import com.linkfix.app.shizuku.ShizukuStatus
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

data class LinkFixUiState(
    val shizukuStatus: ShizukuStatus = ShizukuStatus.Checking,
    val preferences: UserPreferences = UserPreferences(),
    val apps: List<AppLinkInfo> = emptyList(),
    val installedUserApps: List<InstalledUserApp> = emptyList(),
    val conflictsByPackage: Map<String, List<DomainConflict>> = emptyMap(),
    val claimsByDomain: Map<String, List<DomainClaim>> = emptyMap(),
    val searchQuery: String = "",
    val selectedFilter: AppFilter = AppFilter.USER_APPS,
    val selectedPackageName: String? = null,
    val showSettings: Boolean = false,
    val showOnboarding: Boolean = false,
    val inspectedDomain: String? = null,
    val rejectedTogglePackages: Set<String> = emptySet(),
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val isActionRunning: Boolean = false,
    val snackbarMessage: String? = null,
    val commandLogs: List<String> = emptyList(),
    val showLogsDialog: Boolean = false,
    val showTestLinkSheet: Boolean = false,
    val testLinkInput: String = "",
    val isTestingLink: Boolean = false,
    val testLinkResult: LinkTestResult? = null,
    val testLinkError: String? = null,
    val importSummary: BackupImportSummary? = null,
    val lastCrashTrace: String? = null
) {
    val selectedApp: AppLinkInfo?
        get() = selectedPackageName?.let { pkg -> apps.find { it.packageName == pkg } }

    val matchedSharedDomain: Pair<String, List<DomainClaim>>?
        get() = AppLinksParser.findMatchedSharedDomain(searchQuery, claimsByDomain)

    val filteredApps: List<AppLinkInfo>
        get() = AppLinksParser.filterAndSortApps(
            apps = apps,
            conflictsByPackage = conflictsByPackage,
            selectedFilter = selectedFilter,
            rawQuery = searchQuery
        )

    val matchingUnlistedUserApps: List<InstalledUserApp>
        get() = AppLinksParser.filterUnlistedApps(
            installedUserApps = installedUserApps,
            knownPackages = apps.mapTo(HashSet()) { it.packageName },
            rawQuery = searchQuery
        )
}

class LinkFixViewModel internal constructor(
    application: Application,
    private val shizukuManager: ShellExecutor,
    private val preferences: AppPreferences = AppPreferences(application.applicationContext),
    private val repository: AppLinksRepository = AppLinksRepository(application.applicationContext, shizukuManager)
) : AndroidViewModel(application) {

    constructor(application: Application) : this(
        application = application,
        shizukuManager = ShizukuManager(
            application.applicationContext,
            AppPreferences(application.applicationContext).read().shellLogsEnabled
        )
    )

    private val appContext = application.applicationContext
    private val initialPrefs = preferences.read()
    private val refreshGeneration = AtomicLong(0L)
    private val testLinkGeneration = AtomicLong(0L)
    private val activeActionCount = AtomicInteger(0)
    private val actionMutex = Mutex()
    private var refreshJob: Job? = null
    private var testLinkJob: Job? = null

    private val internalState = MutableStateFlow(
        LinkFixUiState(
            preferences = initialPrefs,
            lastCrashTrace = LinkFixApplication.getLastCrash(application)
        )
    )

    private fun str(@StringRes id: Int, vararg args: Any): String {
        val localized = ContextCompat.getContextForLanguage(appContext)
        return if (args.isEmpty()) localized.getString(id) else localized.getString(id, *args)
    }

    private val safeHandler = CoroutineExceptionHandler { _, throwable ->
        shizukuManager.appendLog("[UNCAUGHT] ${throwable.javaClass.simpleName}: ${throwable.message}")
        val detail = throwable.message ?: throwable.javaClass.simpleName
        internalState.update {
            it.copy(
                isLoading = false,
                isRefreshing = false,
                isActionRunning = activeActionCount.get() > 0,
                isTestingLink = false,
                snackbarMessage = str(R.string.error_unexpected, detail)
            )
        }
    }

    val uiState: StateFlow<LinkFixUiState> = combine(
        shizukuManager.status,
        shizukuManager.commandLogs,
        internalState
    ) { shizukuStatus, logs, state ->
        state.copy(
            shizukuStatus = shizukuStatus,
            commandLogs = logs
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = internalState.value
    )

    init {
        shizukuManager.start()
        viewModelScope.launch(safeHandler) {
            shizukuManager.status.collect { status ->
                if (status is ShizukuStatus.Ready &&
                    internalState.value.apps.isEmpty() &&
                    refreshJob?.isActive != true
                ) {
                    refreshApps()
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        shizukuManager.stop()
    }

    fun onResume() = shizukuManager.refreshStatus()
    fun requestShizukuPermission() = shizukuManager.requestPermission()
    fun recheckShizuku() = shizukuManager.refreshStatus()

    fun setThemeMode(mode: ThemeMode) {
        preferences.setThemeMode(mode)
        internalState.update { it.copy(preferences = it.preferences.copy(themeMode = mode)) }
    }

    fun setDynamicColor(enabled: Boolean) {
        preferences.setDynamicColor(enabled)
        internalState.update { it.copy(preferences = it.preferences.copy(dynamicColor = enabled)) }
    }

    fun setShellLogsEnabled(enabled: Boolean) {
        preferences.setShellLogsEnabled(enabled)
        shizukuManager.setLoggingEnabled(enabled)
        internalState.update {
            it.copy(
                preferences = it.preferences.copy(shellLogsEnabled = enabled),
                showLogsDialog = if (enabled) it.showLogsDialog else false
            )
        }
    }

    fun openSettings() {
        internalState.update { it.copy(showSettings = true) }
    }

    fun closeSettings() {
        internalState.update { it.copy(showSettings = false) }
    }

    fun openOnboarding() {
        internalState.update { it.copy(showOnboarding = true) }
    }

    fun completeOnboarding() {
        preferences.setOnboardingCompleted(true)
        internalState.update {
            it.copy(
                showOnboarding = false,
                preferences = it.preferences.copy(hasCompletedOnboarding = true)
            )
        }
    }

    fun openDomainSheet(domain: String) {
        internalState.update { it.copy(inspectedDomain = domain.lowercase(Locale.ROOT)) }
    }

    fun closeDomainSheet() {
        internalState.update { it.copy(inspectedDomain = null) }
    }

    fun dismissCrashReport() {
        LinkFixApplication.clearLastCrash(appContext)
        internalState.update { it.copy(lastCrashTrace = null) }
    }

    fun setShowLogsDialog(show: Boolean) {
        if (show && !internalState.value.preferences.shellLogsEnabled) return
        internalState.update { it.copy(showLogsDialog = show) }
    }

    fun openTestLinkSheet(initialUrl: String = "") {
        internalState.update {
            it.copy(
                showTestLinkSheet = true,
                testLinkInput = initialUrl.ifEmpty { it.testLinkInput },
                testLinkError = null,
                testLinkResult = if (initialUrl.isNotEmpty()) null else it.testLinkResult
            )
        }
        if (initialUrl.isNotBlank()) {
            runTestLink(initialUrl)
        }
    }

    fun closeTestLinkSheet() {
        internalState.update { it.copy(showTestLinkSheet = false) }
    }

    fun updateTestLinkInput(input: String) {
        internalState.update { it.copy(testLinkInput = input, testLinkError = null) }
    }

    fun runTestLink(overrideUrl: String? = null) {
        val raw = (overrideUrl ?: internalState.value.testLinkInput).trim()
        val generation = testLinkGeneration.incrementAndGet()
        testLinkJob?.cancel()
        if (raw.isEmpty()) {
            internalState.update {
                it.copy(
                    isTestingLink = false,
                    testLinkResult = null,
                    testLinkError = str(R.string.error_invalid_url)
                )
            }
            return
        }
        testLinkJob = viewModelScope.launch(safeHandler) {
            internalState.update { it.copy(isTestingLink = true, testLinkError = null) }
            val knownApps = internalState.value.apps
            val result = runCatching { repository.testLink(raw, knownApps) }
                .getOrElse { Result.failure(it) }
            if (generation != testLinkGeneration.get()) return@launch
            result
                .onSuccess { res ->
                    internalState.update {
                        it.copy(
                            isTestingLink = false,
                            testLinkResult = res,
                            testLinkError = null
                        )
                    }
                }
                .onFailure { err ->
                    internalState.update {
                        it.copy(
                            isTestingLink = false,
                            testLinkResult = null,
                            testLinkError = err.message ?: str(R.string.error_invalid_url)
                        )
                    }
                }
        }
    }

    fun dismissImportSummary() {
        internalState.update { it.copy(importSummary = null) }
    }

    fun showMessage(message: String) {
        internalState.update { it.copy(snackbarMessage = message) }
    }

    fun clearLogs() = shizukuManager.clearLogs()

    fun updateSearch(query: String) {
        internalState.update { it.copy(searchQuery = query) }
    }

    fun selectFilter(filter: AppFilter) {
        internalState.update { it.copy(selectedFilter = filter) }
    }

    fun openApp(packageName: String) {
        internalState.update {
            it.copy(
                selectedPackageName = packageName,
                inspectedDomain = null,
                showSettings = false
            )
        }
    }

    private suspend inline fun <T> withSerializedAction(crossinline block: suspend () -> T): T {
        activeActionCount.incrementAndGet()
        internalState.update { it.copy(isActionRunning = true) }
        return try {
            actionMutex.withLock { block() }
        } finally {
            val remaining = activeActionCount.decrementAndGet().coerceAtLeast(0)
            if (remaining == 0) {
                internalState.update { it.copy(isActionRunning = false) }
            }
        }
    }

    fun inspectAndOpenPackage(packageName: String) {
        viewModelScope.launch(safeHandler) {
            internalState.update {
                it.copy(
                    showTestLinkSheet = false,
                    inspectedDomain = null
                )
            }
            withSerializedAction {
                val result = runCatching {
                    repository.inspectPackageDirectly(packageName, allowDumpsysFallback = true)
                }.getOrElse { Result.failure(it) }

                result
                    .onSuccess { info ->
                        internalState.update { state ->
                            val merged = state.apps.filterNot { it.packageName == info.packageName } + info
                            val conflicts = AppLinksParser.computeConflicts(merged)
                            val claims = AppLinksParser.indexDomainClaims(merged)
                            val sorted = AppLinksParser.sortAppsByPriority(
                                apps = merged,
                                conflictsByPackage = conflicts,
                                prioritizeUserApps = true
                            )
                            state.copy(
                                apps = sorted,
                                conflictsByPackage = conflicts,
                                claimsByDomain = claims,
                                selectedPackageName = info.packageName,
                                showSettings = false
                            )
                        }
                    }
                    .onFailure { err ->
                        internalState.update {
                            it.copy(
                                snackbarMessage = str(
                                    R.string.error_inspect_package_failed,
                                    err.message ?: err.javaClass.simpleName
                                )
                            )
                        }
                    }
            }
        }
    }

    fun closeAppDetail() {
        internalState.update { it.copy(selectedPackageName = null) }
    }

    fun clearSnackbar() {
        internalState.update { it.copy(snackbarMessage = null) }
    }

    fun refreshApps(isPullToRefresh: Boolean = false) {
        val generation = refreshGeneration.incrementAndGet()
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch(safeHandler) {
            internalState.update {
                if (isPullToRefresh && it.apps.isNotEmpty()) {
                    it.copy(isRefreshing = true)
                } else {
                    it.copy(isLoading = true)
                }
            }
            val result = runCatching { repository.loadAllAppLinks() }.getOrElse { Result.failure(it) }
            if (generation != refreshGeneration.get()) return@launch

            result
                .onSuccess { bundle ->
                    val conflicts = AppLinksParser.computeConflicts(bundle.apps)
                    val claims = AppLinksParser.indexDomainClaims(bundle.apps)
                    internalState.update {
                        val shouldAutoShowOnboarding = !it.preferences.hasCompletedOnboarding &&
                            !it.showSettings &&
                            it.lastCrashTrace == null &&
                            it.selectedPackageName == null
                        it.copy(
                            apps = bundle.apps,
                            installedUserApps = bundle.installedUserApps,
                            conflictsByPackage = conflicts,
                            claimsByDomain = claims,
                            showOnboarding = it.showOnboarding || shouldAutoShowOnboarding,
                            isLoading = false,
                            isRefreshing = false,
                            isActionRunning = activeActionCount.get() > 0
                        )
                    }
                }
                .onFailure { err ->
                    internalState.update {
                        it.copy(
                            isLoading = false,
                            isRefreshing = false,
                            isActionRunning = activeActionCount.get() > 0,
                            snackbarMessage = str(
                                R.string.error_load_links_failed,
                                err.message ?: err.javaClass.simpleName
                            )
                        )
                    }
                }
        }
    }

    fun exportBackupToUri(uri: Uri) {
        viewModelScope.launch(safeHandler) {
            withSerializedAction {
                val currentApps = internalState.value.apps
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val json = BackupCodec.encode(
                            apps = currentApps,
                            appVersion = BuildConfig.VERSION_NAME
                        )
                        val out = appContext.contentResolver.openOutputStream(uri, "wt")
                            ?: throw IllegalStateException(str(R.string.error_open_file_failed))
                        out.use { stream ->
                            stream.write(json.toByteArray(Charsets.UTF_8))
                            stream.flush()
                        }
                    }
                }
                result
                    .onSuccess {
                        internalState.update {
                            it.copy(snackbarMessage = str(R.string.msg_export_success))
                        }
                    }
                    .onFailure { err ->
                        internalState.update {
                            it.copy(
                                snackbarMessage = str(
                                    R.string.error_export_failed,
                                    err.message ?: err.javaClass.simpleName
                                )
                            )
                        }
                    }
            }
        }
    }

    fun importBackupFromUri(uri: Uri) {
        viewModelScope.launch(safeHandler) {
            var shouldRefresh = false
            withSerializedAction {
                val readResult = withContext(Dispatchers.IO) {
                    runCatching {
                        val input = appContext.contentResolver.openInputStream(uri)
                            ?: throw IllegalStateException(str(R.string.error_open_file_failed))
                        input.use { stream ->
                            val buffer = ByteArray(8192)
                            val baos = ByteArrayOutputStream()
                            var total = 0
                            while (true) {
                                val read = stream.read(buffer)
                                if (read <= 0) break
                                total += read
                                if (total > BackupCodec.MAX_BACKUP_BYTES) {
                                    throw IllegalArgumentException(str(R.string.error_backup_too_large))
                                }
                                baos.write(buffer, 0, read)
                            }
                            baos.toString(Charsets.UTF_8.name())
                        }
                    }
                }

                val rawJson = readResult.getOrElse { err ->
                    internalState.update {
                        it.copy(
                            snackbarMessage = str(
                                R.string.error_import_failed,
                                err.message ?: err.javaClass.simpleName
                            )
                        )
                    }
                    return@withSerializedAction
                }

                val importRes = repository.importBackup(rawJson)
                importRes
                    .onSuccess { summary ->
                        shouldRefresh = true
                        internalState.update {
                            it.copy(importSummary = summary)
                        }
                    }
                    .onFailure { err ->
                        internalState.update {
                            it.copy(
                                snackbarMessage = str(
                                    R.string.error_import_failed,
                                    err.message ?: err.javaClass.simpleName
                                )
                            )
                        }
                    }
            }
            if (shouldRefresh) {
                refreshApps(isPullToRefresh = true)
            }
        }
    }

    fun toggleLinkHandling(app: AppLinkInfo, allowed: Boolean) {
        val fallback = if (allowed) {
            str(R.string.msg_link_handling_enabled, app.appLabel)
        } else {
            str(R.string.msg_link_handling_disabled, app.appLabel)
        }
        runAction(packagesToReload = listOf(app.packageName), fallbackSuccess = fallback) {
            repository.setLinkHandlingAllowed(app.packageName, allowed)
        }
    }

    fun toggleSingleDomain(app: AppLinkInfo, domain: String, enabled: Boolean) {
        val fallback = if (enabled) {
            str(R.string.msg_domain_enabled, domain)
        } else {
            str(R.string.msg_domain_disabled, domain)
        }
        val competingMap = if (enabled) {
            AppLinksParser.findCompetingPackagesByDomain(
                targetPackage = app.packageName,
                targetDomains = listOf(domain),
                allApps = internalState.value.apps
            )
        } else {
            emptyMap()
        }
        val competingPkgs = competingMap.keys.toList()
        runAction(
            packagesToReload = listOf(app.packageName) + competingPkgs,
            fallbackSuccess = fallback,
            markRejectedOnFailurePackage = if (enabled) app.packageName else null,
            clearRejectedOnSuccessPackage = if (enabled) app.packageName else null
        ) {
            repository.setSingleDomainState(
                packageName = app.packageName,
                domain = domain,
                enabled = enabled,
                competingPackages = competingPkgs
            )
        }
    }

    fun assignDomainToApp(
        targetPackage: String,
        targetLabel: String,
        domain: String,
        competingPackages: List<String>
    ) {
        val inferredCompeting = AppLinksParser.findCompetingPackagesByDomain(
            targetPackage = targetPackage,
            targetDomains = listOf(domain),
            allApps = internalState.value.apps
        ).keys
        val allCompeting = (competingPackages + inferredCompeting).distinct().filter { it != targetPackage }
        runAction(
            packagesToReload = listOf(targetPackage) + allCompeting,
            fallbackSuccess = str(R.string.msg_domain_assigned, domain, targetLabel),
            clearRejectedOnSuccessPackage = targetPackage
        ) {
            repository.assignDomainToApp(
                targetPackage = targetPackage,
                targetLabel = targetLabel,
                domain = domain,
                competingPackages = allCompeting
            )
        }
    }

    fun enableAllDomains(app: AppLinkInfo) {
        val selectableDomains = app.actionableDomains.map { it.domain }
        val competingMap = AppLinksParser.findCompetingPackagesByDomain(
            targetPackage = app.packageName,
            targetDomains = selectableDomains,
            allApps = internalState.value.apps
        )
        runAction(
            packagesToReload = listOf(app.packageName) + competingMap.keys,
            fallbackSuccess = str(R.string.msg_all_domains_enabled, app.appLabel),
            markRejectedOnFailurePackage = app.packageName,
            clearRejectedOnSuccessPackage = app.packageName
        ) {
            val allowRes = repository.setLinkHandlingAllowed(app.packageName, true)
            if (allowRes.isFailure) {
                allowRes
            } else if (selectableDomains.isEmpty()) {
                Result.success("")
            } else {
                repository.setDomainsUserSelection(
                    packageName = app.packageName,
                    domains = selectableDomains,
                    enabled = true,
                    competingDomainsByPackage = competingMap
                )
            }
        }
    }

    fun disableAllDomains(app: AppLinkInfo) {
        runAction(
            packagesToReload = listOf(app.packageName),
            fallbackSuccess = str(R.string.msg_all_domains_disabled, app.appLabel)
        ) {
            repository.disableDomainsForApp(
                packageName = app.packageName,
                appLabel = app.appLabel,
                domains = app.domains
            )
        }
    }

    fun forceApprove(app: AppLinkInfo) {
        val allDomains = app.domains.map { it.domain }
        val competingMap = AppLinksParser.findCompetingPackagesByDomain(
            targetPackage = app.packageName,
            targetDomains = allDomains,
            allApps = internalState.value.apps
        )
        runAction(
            packagesToReload = listOf(app.packageName) + competingMap.keys,
            fallbackSuccess = str(R.string.msg_force_approved_app, app.appLabel),
            clearRejectedOnSuccessPackage = app.packageName
        ) {
            repository.forceApproveApp(
                packageName = app.packageName,
                domains = allDomains,
                competingDomainsByPackage = competingMap
            )
        }
    }

    fun resolveConflictsAndApprove(app: AppLinkInfo) {
        val conflicts = internalState.value.conflictsByPackage[app.packageName].orEmpty()
        val allDomains = app.domains.map { it.domain }
        val competingMap = AppLinksParser.findCompetingPackagesByDomain(
            targetPackage = app.packageName,
            targetDomains = allDomains,
            allApps = internalState.value.apps
        )
        val competingPkgs = (conflicts.map { it.competingPackage } + competingMap.keys)
            .distinct()
            .filter { it != app.packageName }
        runAction(
            packagesToReload = listOf(app.packageName) + competingPkgs,
            fallbackSuccess = str(R.string.msg_conflicts_resolved, app.appLabel),
            clearRejectedOnSuccessPackage = app.packageName
        ) {
            repository.resolveConflictsAndApprove(
                targetPackage = app.packageName,
                targetDomains = allDomains,
                conflictingPackages = competingPkgs,
                competingDomainsByPackage = competingMap
            )
        }
    }

    fun resetLinks(app: AppLinkInfo) {
        runAction(
            packagesToReload = listOf(app.packageName),
            fallbackSuccess = str(R.string.msg_reset_app, app.appLabel),
            clearRejectedOnSuccessPackage = app.packageName
        ) {
            repository.resetAppLinks(app.packageName)
        }
    }

    fun reVerifyLinks(app: AppLinkInfo) {
        runAction(
            packagesToReload = listOf(app.packageName),
            fallbackSuccess = str(R.string.msg_reverify_sent)
        ) {
            repository.reVerifyAppLinks(app.packageName)
        }
    }

    private fun runAction(
        packagesToReload: List<String>,
        fallbackSuccess: String,
        markRejectedOnFailurePackage: String? = null,
        clearRejectedOnSuccessPackage: String? = null,
        block: suspend () -> Result<String>
    ) {
        viewModelScope.launch(safeHandler) {
            withSerializedAction {
                val result = runCatching { block() }.getOrElse { Result.failure(it) }

                result
                    .onSuccess { detail ->
                        val refreshedMap = linkedMapOf<String, AppLinkInfo>()
                        for (pkg in packagesToReload.distinct()) {
                            val updatedInfo = runCatching {
                                repository.inspectPackageDirectly(pkg, allowDumpsysFallback = true).getOrNull()
                            }.getOrNull()
                            if (updatedInfo != null) {
                                refreshedMap[pkg] = updatedInfo
                            }
                        }

                        val msg = detail.trim().ifEmpty { fallbackSuccess }
                        internalState.update { state ->
                            val updatedApps = if (refreshedMap.isEmpty()) {
                                state.apps
                            } else {
                                val kept = state.apps.filterNot { it.packageName in refreshedMap }
                                val merged = kept + refreshedMap.values
                                val conflicts = AppLinksParser.computeConflicts(merged)
                                AppLinksParser.sortAppsByPriority(
                                    apps = merged,
                                    conflictsByPackage = conflicts,
                                    prioritizeUserApps = true
                                )
                            }
                            val conflicts = AppLinksParser.computeConflicts(updatedApps)
                            val claims = AppLinksParser.indexDomainClaims(updatedApps)
                            val updatedRejected = if (clearRejectedOnSuccessPackage != null) {
                                state.rejectedTogglePackages - clearRejectedOnSuccessPackage
                            } else {
                                state.rejectedTogglePackages
                            }
                            state.copy(
                                apps = updatedApps,
                                conflictsByPackage = conflicts,
                                claimsByDomain = claims,
                                rejectedTogglePackages = updatedRejected,
                                snackbarMessage = msg
                            )
                        }
                    }
                    .onFailure { err ->
                        internalState.update { state ->
                            val updatedRejected = if (markRejectedOnFailurePackage != null) {
                                state.rejectedTogglePackages + markRejectedOnFailurePackage
                            } else {
                                state.rejectedTogglePackages
                            }
                            state.copy(
                                rejectedTogglePackages = updatedRejected,
                                snackbarMessage = str(
                                    R.string.error_action_failed,
                                    err.message ?: err.javaClass.simpleName
                                )
                            )
                        }
                    }
            }
        }
    }
}
