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

import android.app.Application
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.ResolveInfo
import android.net.Uri
import android.os.DeadObjectException
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import com.linkfix.app.data.AppLinksRepository
import com.linkfix.app.data.AppPreferences
import com.linkfix.app.data.BackupCodec
import com.linkfix.app.model.LinkHandlerCategory
import com.linkfix.app.model.TestLinkDiagnosis
import com.linkfix.app.security.InputValidator
import com.linkfix.app.shizuku.ShellExecutor
import com.linkfix.app.shizuku.ShellResult
import com.linkfix.app.shizuku.ShizukuStatus
import com.linkfix.app.ui.LinkFixViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Stateful fake `pm` / `dumpsys` shell executor supporting multi-OEM outputs
 * (AOSP, MagicOS headerless, MIUI/HyperOS multi-user, OneUI) and fault injection
 * while enforcing `InputValidator.isAllowedCommand` on every call.
 */
private class FakeOemShellExecutor(
    initialStatus: ShizukuStatus = ShizukuStatus.Ready
) : ShellExecutor {

    data class FakePackageState(
        val packageName: String,
        var linkHandlingAllowed: Boolean = true,
        val verificationStates: LinkedHashMap<String, String> = linkedMapOf(),
        val userEnabled: LinkedHashSet<String> = linkedSetOf(),
        val userDisabled: LinkedHashSet<String> = linkedSetOf(),
        val immutableVerifiedDomains: MutableSet<String> = mutableSetOf(),
        val secondaryUser999Allowed: Boolean? = null
    )

    private val _status = MutableStateFlow(initialStatus)
    override val status: StateFlow<ShizukuStatus> = _status.asStateFlow()

    private val _commandLogs = MutableStateFlow<List<String>>(emptyList())
    override val commandLogs: StateFlow<List<String>> = _commandLogs.asStateFlow()

    val packages = linkedMapOf<String, FakePackageState>()
    val thirdPartyPackages = linkedSetOf<String>()
    val executedCommands = CopyOnWriteArrayList<List<String>>()
    var resolversOutput: String = ""
    var dumpsysByPackage = mutableMapOf<String, String>()
    var resolveActivityByUrl = mutableMapOf<String, String>()
    var queryActivitiesByUrl = mutableMapOf<String, String>()
    var headerlessSinglePackageMode: Boolean = false
    var silentRejectUserSelectionDomains = mutableSetOf<String>()
    var commandDelayMs: Long = 0L
    var nextCommandFailure: Throwable? = null
    var failAllMutationsWith: Throwable? = null
    var failAfterNCommands: Int? = null
    private var loggingEnabled = false

    override fun start() = Unit
    override fun stop() = Unit
    override fun refreshStatus() = Unit
    override fun requestPermission() = Unit
    override fun setLoggingEnabled(enabled: Boolean) {
        loggingEnabled = enabled
        if (!enabled) _commandLogs.value = emptyList()
    }
    override fun clearLogs() { _commandLogs.value = emptyList() }
    override fun appendLog(entry: String) {
        if (loggingEnabled) _commandLogs.value = listOf(entry) + _commandLogs.value
    }

    private fun renderPackageBlock(state: FakePackageState, includeHeader: Boolean): String = buildString {
        if (includeHeader) {
            appendLine("${state.packageName}:")
            appendLine("  ID: 12345")
        }
        val indent = if (includeHeader) "  " else ""
        if (state.verificationStates.isNotEmpty()) {
            appendLine("${indent}Domain verification state:")
            state.verificationStates.forEach { (dom, st) ->
                appendLine("$indent  $dom: $st")
            }
        }
        appendLine("${indent}User 0:")
        appendLine("$indent  Verification link handling allowed: ${state.linkHandlingAllowed}")
        appendLine("$indent  Selection state:")
        if (state.userEnabled.isNotEmpty()) {
            appendLine("$indent    Enabled:")
            state.userEnabled.forEach { appendLine("$indent      $it") }
        }
        if (state.userDisabled.isNotEmpty()) {
            appendLine("$indent    Disabled:")
            state.userDisabled.forEach { appendLine("$indent      $it") }
        }
        if (state.secondaryUser999Allowed != null) {
            appendLine("${indent}User 999:")
            appendLine("$indent  Verification link handling allowed: ${state.secondaryUser999Allowed}")
            appendLine("$indent  Selection state:")
            appendLine("$indent    Disabled:")
            state.verificationStates.keys.forEach { appendLine("$indent      $it") }
        }
    }

    override suspend fun runCommand(
        args: Array<String>,
        recordLog: Boolean
    ): Result<ShellResult> = withContext(Dispatchers.IO) {
        check(InputValidator.isAllowedCommand(args)) {
            "Disallowed command attempted: ${args.joinToString(" ")}"
        }
        executedCommands.add(args.toList())
        if (commandDelayMs > 0) delay(commandDelayMs)

        failAfterNCommands?.let { limit ->
            if (executedCommands.size > limit) {
                return@withContext Result.failure(DeadObjectException("Simulated binder death"))
            }
        }
        nextCommandFailure?.let { err ->
            nextCommandFailure = null
            return@withContext Result.failure(err)
        }

        val cmdStr = args.joinToString(" ")
        if (args[0] == "dumpsys") {
            val body = if (args[2] == "resolvers") resolversOutput else dumpsysByPackage[args[2]].orEmpty()
            return@withContext Result.success(ShellResult(cmdStr, 0, body))
        }

        val sub = args[1]
        val isMutation = sub in setOf(
            "set-app-links-allowed",
            "set-app-links",
            "set-app-links-user-selection",
            "reset-app-links",
            "verify-app-links"
        )
        if (isMutation && failAllMutationsWith != null) {
            return@withContext Result.failure(failAllMutationsWith!!)
        }

        when (sub) {
            "list" -> {
                val out = thirdPartyPackages.joinToString("\n") { "package:$it" }
                Result.success(ShellResult(cmdStr, 0, out))
            }
            "get-app-links" -> {
                if (args.size == 4) {
                    val out = packages.values.joinToString("\n") { renderPackageBlock(it, includeHeader = true) }
                    Result.success(ShellResult(cmdStr, 0, out))
                } else {
                    val pkg = args[4]
                    val state = packages[pkg]
                    val out = if (state != null) {
                        renderPackageBlock(state, includeHeader = !headerlessSinglePackageMode)
                    } else {
                        ""
                    }
                    Result.success(ShellResult(cmdStr, 0, out))
                }
            }
            "set-app-links-allowed" -> {
                val pkg = args[5]
                val allowed = args[6].toBoolean()
                packages[pkg]?.linkHandlingAllowed = allowed
                Result.success(ShellResult(cmdStr, 0, ""))
            }
            "set-app-links" -> {
                val pkg = args[3]
                val stateCode = args[4]
                val domainOrAll = args[5]
                val targetState = when (stateCode) {
                    "0" -> "1024"
                    "1" -> "verified"
                    "2" -> "approved"
                    "3" -> "denied"
                    else -> "1024"
                }
                val p = packages[pkg]
                if (p != null) {
                    val domainsToUpdate = if (domainOrAll == "all") {
                        p.verificationStates.keys.toList()
                    } else {
                        listOf(domainOrAll)
                    }
                    for (d in domainsToUpdate) {
                        // Simulate AOSP refusing to clear immutable `verified` via state `0`,
                        // requiring escalation to state `3` (`denied`).
                        if (stateCode == "0" && d in p.immutableVerifiedDomains) {
                            continue
                        }
                        if (d in silentRejectUserSelectionDomains && stateCode in setOf("1", "2")) {
                            continue
                        }
                        p.verificationStates[d] = targetState
                    }
                }
                Result.success(ShellResult(cmdStr, 0, ""))
            }
            "set-app-links-user-selection" -> {
                val pkg = args[5]
                val enabled = args[6].toBoolean()
                val domain = args[7]
                val p = packages[pkg]
                if (p != null && domain !in silentRejectUserSelectionDomains) {
                    if (enabled) {
                        p.userDisabled.remove(domain)
                        p.userEnabled.add(domain)
                    } else {
                        p.userEnabled.remove(domain)
                        p.userDisabled.add(domain)
                    }
                }
                Result.success(ShellResult(cmdStr, 0, ""))
            }
            "reset-app-links" -> {
                val p = packages[args[2]]
                if (p != null) {
                    p.linkHandlingAllowed = true
                    p.userEnabled.clear()
                    p.userDisabled.clear()
                    p.verificationStates.keys.toList().forEach { d ->
                        if (d !in p.immutableVerifiedDomains) {
                            p.verificationStates[d] = "1024"
                        }
                    }
                }
                Result.success(ShellResult(cmdStr, 0, ""))
            }
            "verify-app-links" -> Result.success(ShellResult(cmdStr, 0, ""))
            "resolve-activity" -> {
                val url = args[10]
                Result.success(ShellResult(cmdStr, 0, resolveActivityByUrl[url] ?: "No activity found"))
            }
            "query-activities" -> {
                val url = args[10]
                Result.success(ShellResult(cmdStr, 0, queryActivitiesByUrl[url] ?: "No activity found"))
            }
            else -> Result.failure(IllegalArgumentException("Unhandled command: $cmdStr"))
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RepositoryAndViewModelIntegrationTest {

    private lateinit var app: Application
    private lateinit var fakeShell: FakeOemShellExecutor
    private lateinit var repository: AppLinksRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        app = ApplicationProvider.getApplicationContext()
        // Clear SharedPreferences cleanly between tests
        app.getSharedPreferences("linkfix_prefs", Application.MODE_PRIVATE).edit().clear().commit()
        app.getSharedPreferences("linkfix_crash_prefs", Application.MODE_PRIVATE).edit().clear().commit()
        fakeShell = FakeOemShellExecutor()
        repository = AppLinksRepository(app, fakeShell)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun installFakePackage(
        pkg: String,
        label: String,
        isSystem: Boolean = false,
        activityName: String = "$pkg.MainActivity",
        isBrowser: Boolean = false,
        isCatchAllHttps: Boolean = false
    ) {
        val spm = shadowOf(app.packageManager)
        val appInfo = ApplicationInfo().apply {
            packageName = pkg
            nonLocalizedLabel = label
            flags = if (isSystem) ApplicationInfo.FLAG_SYSTEM else 0
        }
        val actInfo = ActivityInfo().apply {
            packageName = pkg
            name = activityName
            applicationInfo = appInfo
            exported = true
            enabled = true
        }
        val pkgInfo = PackageInfo().apply {
            packageName = pkg
            applicationInfo = appInfo
            activities = arrayOf(actInfo)
        }
        spm.installPackage(pkgInfo)
        val component = android.content.ComponentName(pkg, activityName)
        spm.addActivityIfNotPresent(component)
        spm.addOrUpdateActivity(actInfo)

        // Robolectric 4.18 requires manifest-registered activities for addIntentFilterForActivity,
        // so addResolveInfoForIntent is used for synthetic probe intents in unit tests.
        @Suppress("DEPRECATION")
        fun registerProbe(intent: Intent) {
            spm.addResolveInfoForIntent(
                intent,
                ResolveInfo().apply {
                    activityInfo = actInfo
                }
            )
        }

        if (isBrowser) {
            registerProbe(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_BROWSER))
            registerProbe(
                Intent(Intent.ACTION_VIEW, "https://".toUri()).addCategory(Intent.CATEGORY_APP_BROWSER)
            )
            registerProbe(
                Intent(Intent.ACTION_VIEW, "http://".toUri()).addCategory(Intent.CATEGORY_APP_BROWSER)
            )
        }
        if (isBrowser || isCatchAllHttps) {
            registerProbe(
                Intent(Intent.ACTION_VIEW, Uri.fromParts("http", "", null)).apply {
                    addCategory(Intent.CATEGORY_BROWSABLE)
                }
            )
            registerProbe(
                Intent(Intent.ACTION_VIEW, "https://linkfix-browser-probe.invalid/".toUri()).apply {
                    addCategory(Intent.CATEGORY_BROWSABLE)
                }
            )
        }
    }

    @Test
    fun clonedCompetingPackages_exclusiveOneTapPriorityDemotesStaleApprovedAndImmutableVerified() = runBlocking {
        installFakePackage("com.twitter.android", "X")
        installFakePackage("com.twitter.androie", "X old")
        fakeShell.thirdPartyPackages.addAll(listOf("com.twitter.android", "com.twitter.androie"))
        fakeShell.packages["com.twitter.android"] = FakeOemShellExecutor.FakePackageState(
            packageName = "com.twitter.android",
            linkHandlingAllowed = false, // Links OFF, yet stale `approved` + immutable `verified` remain!
            verificationStates = linkedMapOf(
                "x.com" to "approved",
                "twitter.com" to "verified"
            ),
            immutableVerifiedDomains = mutableSetOf("twitter.com")
        )
        fakeShell.packages["com.twitter.androie"] = FakeOemShellExecutor.FakePackageState(
            packageName = "com.twitter.androie",
            linkHandlingAllowed = true,
            verificationStates = linkedMapOf(
                "x.com" to "1024",
                "twitter.com" to "1024"
            )
        )

        val vm = LinkFixViewModel(app, fakeShell, AppPreferences(app), repository)
        val loaded = withTimeout(5_000) {
            vm.uiState.first { !it.isLoading && it.apps.size == 2 }
        }

        // First-run onboarding triggers automatically once initial load finishes
        assertTrue(loaded.showOnboarding)
        vm.completeOnboarding()
        assertFalse(vm.uiState.value.showOnboarding)
        assertTrue(AppPreferences(app).read().hasCompletedOnboarding)

        // Conflict detected on X old even though X has linkHandlingAllowed == false!
        val conflicts = loaded.conflictsByPackage["com.twitter.androie"].orEmpty()
        assertEquals(setOf("x.com", "twitter.com"), conflicts.map { it.domain }.toSet())

        // 1-tap exclusive priority transfer for `x.com` (demotes via `0`, no `3` escalation needed)
        vm.assignDomainToApp(
            targetPackage = "com.twitter.androie",
            targetLabel = "X old",
            domain = "x.com",
            competingPackages = listOf("com.twitter.android")
        )
        val afterXCom = withTimeout(5_000) {
            vm.uiState.first { state ->
                !state.isActionRunning &&
                    state.apps.first { it.packageName == "com.twitter.androie" }
                        .domains.first { it.domain == "x.com" }.isEffectivelyActive
            }
        }
        assertEquals("1024", fakeShell.packages["com.twitter.android"]!!.verificationStates["x.com"])
        assertFalse(
            afterXCom.conflictsByPackage["com.twitter.androie"].orEmpty().any { it.domain == "x.com" }
        )

        // 1-tap exclusive priority transfer for `twitter.com` (immutable `verified` on X -> escalates to `3` denied!)
        vm.assignDomainToApp(
            targetPackage = "com.twitter.androie",
            targetLabel = "X old",
            domain = "twitter.com",
            competingPackages = listOf("com.twitter.android")
        )
        val afterTwitterCom = withTimeout(5_000) {
            vm.uiState.first { state ->
                !state.isActionRunning &&
                    state.conflictsByPackage["com.twitter.androie"].isNullOrEmpty()
            }
        }
        assertEquals("denied", fakeShell.packages["com.twitter.android"]!!.verificationStates["twitter.com"])
        assertTrue(afterTwitterCom.conflictsByPackage["com.twitter.androie"].isNullOrEmpty())

        // Disable all truly resets force-approved (`approved`) domains back to `0` (`1024`)
        val xOldApp = afterTwitterCom.apps.first { it.packageName == "com.twitter.androie" }
        vm.disableAllDomains(xOldApp)
        val afterDisable = withTimeout(5_000) {
            vm.uiState.first { state ->
                !state.isActionRunning &&
                    state.apps.first { it.packageName == "com.twitter.androie" }.activeDomainCount == 0
            }
        }
        assertEquals(0, afterDisable.apps.first { it.packageName == "com.twitter.androie" }.activeDomainCount)
    }

    @Test
    fun multiOemOutputs_magicOsHeaderlessAndMiuiMultiUserAndDumpsysFallback() = runBlocking {
        installFakePackage("com.miui.example", "MIUI App")
        fakeShell.thirdPartyPackages.add("com.miui.example")
        fakeShell.headerlessSinglePackageMode = true
        fakeShell.packages["com.miui.example"] = FakeOemShellExecutor.FakePackageState(
            packageName = "com.miui.example",
            linkHandlingAllowed = true,
            verificationStates = linkedMapOf("miui.example.com" to "1024"),
            userEnabled = linkedSetOf("miui.example.com"),
            secondaryUser999Allowed = false // Dual-app User 999 disabled must NOT overwrite User 0!
        )
        fakeShell.dumpsysByPackage["com.miui.example"] = """
            Activity Resolver Table:
              Schemes:
                https:
                  1111 com.miui.example/.DeepActivity filter 2222
                    Scheme: "https"
                    Authority: "companion.example.com": -1
        """.trimIndent()

        val inspected = repository.inspectPackageDirectly("com.miui.example", allowDumpsysFallback = true).getOrThrow()
        assertTrue(inspected.linkHandlingAllowed)
        assertTrue(inspected.domains.first { it.domain == "miui.example.com" }.isUserEnabled)
        assertTrue(inspected.domains.any { it.domain == "companion.example.com" })
    }

    @Test
    fun testLink_separatesTrueBrowsersDedicatedAppsGenericHandlersAndDetectsHonorChooser() = runBlocking {
        installFakePackage("com.android.chrome", "Chrome", isBrowser = true)
        installFakePackage("com.deniscerri.ytdl", "YTDLnis", isCatchAllHttps = true)
        installFakePackage("com.ltgames.android.h5", "H5 Container", isCatchAllHttps = true)
        installFakePackage("com.twitter.android", "X")
        installFakePackage("com.twitter.androie", "X old")
        fakeShell.thirdPartyPackages.addAll(
            listOf("com.android.chrome", "com.deniscerri.ytdl", "com.ltgames.android.h5", "com.twitter.android", "com.twitter.androie")
        )

        val deepUrl = "https://x.com/X/status/20"
        fakeShell.resolveActivityByUrl[deepUrl] = """
            priority=0 preferredOrder=0 match=0x0 specificIndex=-1 isDefault=false
            com.hihonor.android.internal.app/.HwResolverActivity
        """.trimIndent()
        fakeShell.queryActivitiesByUrl[deepUrl] = """
            5 activities found:
              Activity #0:
                priority=0 preferredOrder=0 match=0x508000 specificIndex=-1 isDefault=true
                com.twitter.android/com.x.android.main.MainActivity
              Activity #1:
                priority=0 preferredOrder=0 match=0x508000 specificIndex=-1 isDefault=true
                com.twitter.androie/com.twitter.deeplink.implementation.UrlInterpreterActivity
              Activity #2:
                priority=0 preferredOrder=0 match=0x308000 specificIndex=-1 isDefault=true
                com.deniscerri.ytdl/.receiver.ShareActivity
              Activity #3:
                priority=0 preferredOrder=0 match=0x308000 specificIndex=-1 isDefault=true
                com.ltgames.android.h5/.H5Activity
              Activity #4:
                priority=0 preferredOrder=0 match=0x208000 specificIndex=-1 isDefault=true
                com.android.chrome/com.google.android.apps.chrome.IntentDispatcher
        """.trimIndent()

        val result = repository.testLink(deepUrl).getOrThrow()
        assertNotNull(result.defaultHandler)
        assertTrue(result.defaultHandler!!.isSystemChooser)
        assertEquals(TestLinkDiagnosis.COMPETING_HANDLERS, result.diagnosis)
        assertEquals(setOf("com.twitter.android", "com.twitter.androie"), result.appHandlers.map { it.packageName }.toSet())
        assertEquals(listOf("com.android.chrome"), result.browserHandlers.map { it.packageName })
        assertEquals(
            setOf("com.deniscerri.ytdl", "com.ltgames.android.h5"),
            result.genericUrlHandlers.map { it.packageName }.toSet()
        )
        assertTrue(result.browserHandlers.all { it.category == LinkHandlerCategory.BROWSER })
        assertTrue(result.genericUrlHandlers.all { it.category == LinkHandlerCategory.GENERIC_URL_HANDLER })

        // Bare domain normalizes to trailing slash so pathPrefix="/" matches
        val bareResult = repository.testLink("x.com").getOrThrow()
        assertEquals("https://x.com/", bareResult.normalizedUrl)
    }

    @Test
    fun failureModes_binderDeathPermissionRevokedSilentRejectionAndConcurrentMutations() = runBlocking {
        installFakePackage("com.example.one", "App One")
        fakeShell.thirdPartyPackages.add("com.example.one")
        fakeShell.packages["com.example.one"] = FakeOemShellExecutor.FakePackageState(
            packageName = "com.example.one",
            linkHandlingAllowed = true,
            verificationStates = linkedMapOf("one.example" to "1024", "two.example" to "1024")
        )
        AppPreferences(app).setOnboardingCompleted(true)

        val vm = LinkFixViewModel(app, fakeShell, AppPreferences(app), repository)
        val initial = withTimeout(5_000) {
            vm.uiState.first { !it.isLoading && it.apps.size == 1 }
        }
        val appOne = initial.apps.single()

        // 1. Silent Android exit-0 rejection marks package in rejectedTogglePackages
        fakeShell.silentRejectUserSelectionDomains.add("one.example")
        vm.toggleSingleDomain(appOne, "one.example", true)
        val afterRejected = withTimeout(5_000) {
            vm.uiState.first { !it.isActionRunning && it.snackbarMessage != null }
        }
        assertTrue("com.example.one" in afterRejected.rejectedTogglePackages)
        vm.clearSnackbar()
        fakeShell.silentRejectUserSelectionDomains.clear()

        // 2. Shizuku binder death mid-operation fails cleanly without crash
        fakeShell.failAllMutationsWith = DeadObjectException("Binder died")
        vm.toggleLinkHandling(appOne, false)
        val afterDeath = withTimeout(5_000) {
            vm.uiState.first { !it.isActionRunning && it.snackbarMessage != null }
        }
        assertTrue(afterDeath.snackbarMessage!!.contains("Binder died"))
        vm.clearSnackbar()

        // 3. Permission revoked mid-operation fails cleanly
        fakeShell.failAllMutationsWith = SecurityException("Shizuku permission revoked")
        vm.forceApprove(appOne)
        val afterRevoked = withTimeout(5_000) {
            vm.uiState.first { !it.isActionRunning && it.snackbarMessage != null }
        }
        assertTrue(afterRevoked.snackbarMessage!!.contains("revoked"))
        vm.clearSnackbar()
        fakeShell.failAllMutationsWith = null

        // 4. Rapid concurrent mutations serialize cleanly via Mutex without race conditions
        fakeShell.commandDelayMs = 15L
        vm.toggleSingleDomain(appOne, "one.example", true)
        vm.toggleSingleDomain(appOne, "two.example", true)
        val afterConcurrent = withTimeout(5_000) {
            vm.uiState.first { state ->
                val updated = state.apps.first { it.packageName == "com.example.one" }
                !state.isActionRunning && updated.activeDomainCount == 2
            }
        }
        assertEquals(2, afterConcurrent.apps.first { it.packageName == "com.example.one" }.activeDomainCount)
        assertFalse(afterConcurrent.isActionRunning)
        fakeShell.commandDelayMs = 0L

        // 5. Rapid runTestLink cancels earlier slow URL so stale result cannot overwrite newer result
        vm.runTestLink("https://first.example/")
        vm.runTestLink("https://second.example/")
        val afterTest = withTimeout(5_000) {
            vm.uiState.first { !it.isTestingLink && it.testLinkResult != null }
        }
        assertEquals("second.example", afterTest.testLinkResult!!.host)
    }

    @Test
    fun backupRoundTrip_restoresInstalledSkipsMissingAndTracksBinderFailure() = runBlocking {
        installFakePackage("com.restore.ok", "Restore OK")
        fakeShell.thirdPartyPackages.add("com.restore.ok")
        fakeShell.packages["com.restore.ok"] = FakeOemShellExecutor.FakePackageState(
            packageName = "com.restore.ok",
            linkHandlingAllowed = true,
            verificationStates = linkedMapOf("ok.example" to "approved")
        )

        val bundle = repository.loadAllAppLinks().getOrThrow()
        val exportedJson = BackupCodec.encode(bundle.apps, appVersion = "1.5.3")

        // Reset app and verify round-trip restore succeeds
        repository.resetAppLinks("com.restore.ok").getOrThrow()
        assertEquals("1024", fakeShell.packages["com.restore.ok"]!!.verificationStates["ok.example"])

        val summary = repository.importBackup(exportedJson).getOrThrow()
        assertEquals(1, summary.restoredCount)
        assertEquals(0, summary.failedCount)
        assertEquals("approved", fakeShell.packages["com.restore.ok"]!!.verificationStates["ok.example"])

        // Backup with uninstalled package + binder failure reports accurately
        val mixedJson = """
            {
              "format": "linkfix-backup",
              "schemaVersion": 1,
              "packages": [
                {"packageName": "com.not.installed", "linkHandlingAllowed": true, "enabledDomains": ["gone.example"]},
                {"packageName": "com.restore.ok", "linkHandlingAllowed": true, "enabledDomains": ["ok.example"]}
              ]
            }
        """.trimIndent()
        fakeShell.failAllMutationsWith = DeadObjectException("Died during restore")
        val failedSummary = repository.importBackup(mixedJson).getOrThrow()
        assertEquals(0, failedSummary.restoredCount)
        assertEquals(1, failedSummary.skippedNotInstalled)
        assertEquals(1, failedSummary.failedCount)
    }
}
