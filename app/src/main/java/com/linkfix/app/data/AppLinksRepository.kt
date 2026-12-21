/*
 * SPDX-FileCopyrightText: 2026 Mazen-V500 and LinkFix contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This file is part of LinkFix.
 * LinkFix is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 */

package com.linkfix.app.data

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Process
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import com.linkfix.app.R
import com.linkfix.app.model.AppLinkInfo
import com.linkfix.app.model.BackupImportSummary
import com.linkfix.app.model.DomainEntry
import com.linkfix.app.model.InstalledUserApp
import com.linkfix.app.model.LinkTestResult
import com.linkfix.app.model.ResolvedLinkHandler
import com.linkfix.app.security.InputValidator
import com.linkfix.app.shizuku.ShizukuManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import java.util.Locale

data class LoadedLinksBundle(
    val apps: List<AppLinkInfo>,
    val installedUserApps: List<InstalledUserApp>
)

class AppLinksRepository(
    private val context: Context,
    private val shizuku: ShizukuManager
) {
    companion object {
        private const val DIRECT_INSPECT_CONCURRENCY = 4
        private const val MAX_FALLBACK_PROBE_COUNT = 80
        private val SYSTEM_RESOLVER_PACKAGES = setOf(
            "android",
            "com.android.intentresolver"
        )
    }

    private val currentUserId: String = (Process.myUid() / 100_000)
        .coerceIn(0, 99_999)
        .toString()

    private fun str(@StringRes id: Int, vararg args: Any): String {
        val localized = ContextCompat.getContextForLanguage(context)
        return if (args.isEmpty()) localized.getString(id) else localized.getString(id, *args)
    }

    @Volatile
    private var cachedThirdPartyPackages: Set<String> = emptySet()

    private fun checkPackage(pkg: String): Result<String> {
        val clean = pkg.trim()
        return if (InputValidator.isValidPackageName(clean)) {
            Result.success(clean)
        } else {
            Result.failure(
                IllegalArgumentException(str(R.string.error_invalid_package, pkg))
            )
        }
    }

    private fun resolveAppLabel(packageName: String, cachedInfo: ApplicationInfo? = null): String {
        val pm = context.packageManager
        val info = cachedInfo ?: runCatching { pm.getApplicationInfo(packageName, 0) }.getOrNull()
        return runCatching {
            info?.let { pm.getApplicationLabel(it).toString() }
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: packageName
    }

    private suspend fun fetchThirdPartyPackages(useCache: Boolean = false): Set<String> {
        if (useCache && cachedThirdPartyPackages.isNotEmpty()) {
            return cachedThirdPartyPackages
        }
        val res = shizuku.runCommand(
            arrayOf("pm", "list", "packages", "-3", "--user", currentUserId),
            recordLog = false
        ).getOrNull()

        val parsed = if (res != null && (res.isSuccess || res.stdout.isNotBlank())) {
            res.stdout.lineSequence()
                .map { it.trim() }
                .filter { it.startsWith("package:") }
                .map { it.removePrefix("package:").trim() }
                .filter { InputValidator.isValidPackageName(it) }
                .toSet()
        } else {
            emptySet()
        }

        if (parsed.isNotEmpty()) {
            cachedThirdPartyPackages = parsed
        }
        return cachedThirdPartyPackages
    }

    private fun isPackageInstalled(packageName: String): Boolean {
        return runCatching {
            context.packageManager.getPackageInfo(packageName, 0)
            true
        }.getOrDefault(false)
    }

    private fun buildAppInfo(
        item: ParsedPackageLinks,
        thirdPartyPackages: Set<String>
    ): AppLinkInfo {
        val pm = context.packageManager
        val appInfo = runCatching { pm.getApplicationInfo(item.packageName, 0) }.getOrNull()
        val label = resolveAppLabel(item.packageName, appInfo)

        val isSystem = if (thirdPartyPackages.isNotEmpty()) {
            item.packageName !in thirdPartyPackages
        } else {
            appInfo != null &&
                ((appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0) &&
                ((appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0)
        }

        return AppLinkInfo(
            packageName = item.packageName,
            appLabel = label,
            isSystemApp = isSystem,
            linkHandlingAllowed = item.linkHandlingAllowed,
            domains = item.domains,
            signatures = item.signatures
        )
    }

    suspend fun loadAllAppLinks(): Result<LoadedLinksBundle> = withContext(Dispatchers.IO) {
        val shellRes = shizuku.runCommand(
            arrayOf("pm", "get-app-links", "--user", currentUserId),
            recordLog = false
        ).getOrElse { return@withContext Result.failure(it) }

        if (!shellRes.isSuccess && shellRes.stdout.isBlank()) {
            val detail = shellRes.combinedOutput.ifEmpty {
                str(R.string.error_exit_code, shellRes.exitCode)
            }
            return@withContext Result.failure(
                RuntimeException(str(R.string.error_pm_get_links_failed, detail))
            )
        }

        val thirdPartyPackages = fetchThirdPartyPackages(useCache = false)
        val parsedList = AppLinksParser.parse(shellRes.stdout).toMutableList()
        val parsedPkgSet = parsedList.mapTo(HashSet()) { it.packageName }

        if (parsedList.isEmpty() && shellRes.stdout.isNotBlank()) {
            shizuku.appendLog("[parser empty] preview:\n" + shellRes.stdout.take(500))
        }

        // Discover ANY installed user app declaring http/https web-link filters — including
        // companion non-autoVerify hosts omitted from `pm get-app-links` (e.g. multi-host apps
        // or patched/sideloaded apps on Android 15–17 / MagicOS 10–11).
        if (thirdPartyPackages.isNotEmpty()) {
            val resolversRes = shizuku.runCommand(
                arrayOf("dumpsys", "package", "resolvers"),
                recordLog = false
            ).getOrNull()

            val resolverHostsByPkg = if (resolversRes != null && resolversRes.stdout.isNotBlank()) {
                AppLinksParser.extractWebLinkPackagesFromResolvers(
                    resolversOutput = resolversRes.stdout,
                    targetPackages = thirdPartyPackages
                )
            } else {
                emptyMap()
            }

            if (resolverHostsByPkg.isNotEmpty()) {
                for (index in parsedList.indices) {
                    val item = parsedList[index]
                    val extraHosts = resolverHostsByPkg[item.packageName].orEmpty()
                    if (extraHosts.isNotEmpty()) {
                        val merged = mergeMissingDomains(item.domains, extraHosts)
                        if (merged.size != item.domains.size) {
                            parsedList[index] = item.copy(domains = merged)
                        }
                    }
                }
            }

            val missingThirdParty = thirdPartyPackages - parsedPkgSet
            val candidates = if (resolverHostsByPkg.isNotEmpty()) {
                resolverHostsByPkg.keys.filter { it in missingThirdParty }
            } else if (resolversRes == null || resolversRes.stdout.isBlank()) {
                missingThirdParty.sorted().take(MAX_FALLBACK_PROBE_COUNT)
            } else {
                emptyList()
            }

            if (candidates.isNotEmpty()) {
                val semaphore = Semaphore(DIRECT_INSPECT_CONCURRENCY)
                val discovered = coroutineScope {
                    candidates.map { pkg ->
                        async {
                            semaphore.withPermit {
                                val direct = inspectPackageLinksInternal(
                                    packageName = pkg,
                                    thirdPartyPackages = thirdPartyPackages,
                                    allowDumpsysFallback = false,
                                    recordLog = false
                                ).getOrNull()

                                val fallbackHosts = resolverHostsByPkg[pkg].orEmpty()
                                val combinedDomains = mergeMissingDomains(
                                    direct?.domains.orEmpty(),
                                    fallbackHosts
                                )
                                if (combinedDomains.isNotEmpty()) {
                                    ParsedPackageLinks(
                                        packageName = direct?.packageName ?: pkg,
                                        signatures = direct?.signatures.orEmpty(),
                                        linkHandlingAllowed = direct?.linkHandlingAllowed ?: true,
                                        domains = combinedDomains
                                    )
                                } else {
                                    null
                                }
                            }
                        }
                    }.awaitAll().filterNotNull()
                }
                for (item in discovered) {
                    if (parsedPkgSet.add(item.packageName)) {
                        parsedList.add(item)
                    }
                }
            }
        }

        val enriched = parsedList.map { item -> buildAppInfo(item, thirdPartyPackages) }
        val conflicts = AppLinksParser.computeConflicts(enriched)
        val sorted = AppLinksParser.sortAppsByPriority(
            apps = enriched,
            conflictsByPackage = conflicts,
            prioritizeUserApps = true
        )

        val installedUserApps = thirdPartyPackages
            .map { pkg -> InstalledUserApp(packageName = pkg, appLabel = resolveAppLabel(pkg)) }
            .sortedBy { it.appLabel.lowercase(Locale.ROOT) }

        Result.success(
            LoadedLinksBundle(
                apps = sorted,
                installedUserApps = installedUserApps
            )
        )
    }

    private fun mergeMissingDomains(
        existing: List<DomainEntry>,
        extraHosts: List<String>
    ): List<DomainEntry> {
        if (extraHosts.isEmpty()) return existing
        val knownLower = existing.mapTo(HashSet()) { it.domain.lowercase(Locale.ROOT) }
        val additions = extraHosts
            .filter { knownLower.add(it.lowercase(Locale.ROOT)) }
            .map { host -> DomainEntry(domain = host, verificationState = "none") }
        return if (additions.isEmpty()) existing else (existing + additions).sortedBy { it.domain }
    }

    suspend fun inspectPackageDirectly(
        packageName: String,
        allowDumpsysFallback: Boolean = true
    ): Result<AppLinkInfo> = withContext(Dispatchers.IO) {
        val thirdParty = fetchThirdPartyPackages(useCache = true)
        inspectPackageLinksInternal(
            packageName = packageName,
            thirdPartyPackages = thirdParty,
            allowDumpsysFallback = allowDumpsysFallback,
            recordLog = true
        )
    }

    private suspend fun inspectPackageLinksInternal(
        packageName: String,
        thirdPartyPackages: Set<String>,
        allowDumpsysFallback: Boolean,
        recordLog: Boolean
    ): Result<AppLinkInfo> {
        val pkg = checkPackage(packageName).getOrElse { return Result.failure(it) }

        val res = shizuku.runCommand(
            arrayOf("pm", "get-app-links", "--user", currentUserId, pkg),
            recordLog = recordLog
        ).getOrElse { return Result.failure(it) }

        // Pass defaultPackageName = pkg so outputs starting directly at `User 0:`
        // (without a `<pkg>:` header line on Android 17 / MagicOS 11) are parsed accurately.
        val parsedBlocks = AppLinksParser.parse(
            rawOutput = res.stdout,
            includeEmptyDomains = true,
            defaultPackageName = pkg
        )
        val parsed = parsedBlocks.firstOrNull { it.packageName == pkg } ?: parsedBlocks.firstOrNull()

        var domains = parsed?.domains.orEmpty()
        val allowed = parsed?.linkHandlingAllowed ?: true
        val signatures = parsed?.signatures.orEmpty()

        if (allowDumpsysFallback) {
            val dumpRes = shizuku.runCommand(
                arrayOf("dumpsys", "package", pkg),
                recordLog = false
            ).getOrNull()
            if (dumpRes != null && dumpRes.stdout.isNotBlank()) {
                val extractedHosts = AppLinksParser.extractWebHostsFromDumpsys(dumpRes.stdout)
                if (extractedHosts.isNotEmpty()) {
                    domains = mergeMissingDomains(domains, extractedHosts)
                }
            }
        }

        val item = ParsedPackageLinks(
            packageName = pkg,
            signatures = signatures,
            linkHandlingAllowed = allowed,
            domains = domains
        )
        return Result.success(buildAppInfo(item, thirdPartyPackages))
    }

    suspend fun setLinkHandlingAllowed(packageName: String, allowed: Boolean): Result<String> {
        val pkg = checkPackage(packageName).getOrElse { return Result.failure(it) }
        val res = shizuku.runCommand(
            arrayOf(
                "pm",
                "set-app-links-allowed",
                "--user",
                currentUserId,
                "--package",
                pkg,
                allowed.toString()
            )
        ).getOrElse { return Result.failure(it) }

        return if (res.isSuccess) {
            Result.success("")
        } else {
            Result.failure(
                RuntimeException(
                    res.combinedOutput.ifEmpty {
                        str(R.string.error_command_failed_exit, res.exitCode)
                    }
                )
            )
        }
    }

    suspend fun setDomainsUserSelection(
        packageName: String,
        domains: List<String>,
        enabled: Boolean
    ): Result<String> {
        val pkg = checkPackage(packageName).getOrElse { return Result.failure(it) }
        val validDomains = domains
            .map { it.trim() }
            .filter { InputValidator.isValidDomain(it, allowWildcard = false) }
            .distinct()

        if (validDomains.isEmpty()) {
            return Result.success("")
        }

        var okCount = 0
        val failedList = mutableListOf<String>()

        for (domain in validDomains) {
            coroutineContext.ensureActive()
            if (!enabled) {
                shizuku.runCommand(
                    arrayOf("pm", "set-app-links", "--package", pkg, "0", domain),
                    recordLog = false
                )
            }
            val callRes = shizuku.runCommand(
                arrayOf(
                    "pm",
                    "set-app-links-user-selection",
                    "--user",
                    currentUserId,
                    "--package",
                    pkg,
                    enabled.toString(),
                    domain
                )
            )
            if (callRes.isFailure) {
                failedList.add("$domain (${callRes.exceptionOrNull()?.message})")
                continue
            }
            val res = callRes.getOrNull() ?: continue
            if (res.isSuccess) {
                okCount++
            } else {
                failedList.add("$domain: ${res.combinedOutput.ifEmpty { "exit=${res.exitCode}" }}")
            }
        }

        return if (okCount > 0) {
            val summary = if (failedList.isEmpty()) {
                str(R.string.msg_domains_updated, okCount)
            } else {
                str(
                    R.string.msg_domains_updated_partial,
                    okCount,
                    validDomains.size,
                    failedList.size
                )
            }
            Result.success(summary)
        } else {
            Result.failure(
                RuntimeException(
                    str(
                        R.string.error_no_domains_updated,
                        failedList.take(2).joinToString(" | ")
                    )
                )
            )
        }
    }

    suspend fun forceApproveApp(packageName: String, domains: List<String>): Result<String> {
        val pkg = checkPackage(packageName).getOrElse { return Result.failure(it) }

        val allowRes = shizuku.runCommand(
            arrayOf(
                "pm",
                "set-app-links-allowed",
                "--user",
                currentUserId,
                "--package",
                pkg,
                "true"
            )
        ).getOrElse { return Result.failure(it) }

        if (!allowRes.isSuccess) {
            return Result.failure(
                RuntimeException(
                    allowRes.combinedOutput.ifEmpty {
                        str(R.string.error_enable_links_failed, allowRes.exitCode)
                    }
                )
            )
        }

        val approveRes = shizuku.runCommand(
            arrayOf("pm", "set-app-links", "--package", pkg, "2", "all")
        )
        var approveOk = approveRes.getOrNull()?.isSuccess == true
        if (!approveOk) {
            val verifyRes = shizuku.runCommand(
                arrayOf("pm", "set-app-links", "--package", pkg, "1", "all")
            )
            approveOk = verifyRes.getOrNull()?.isSuccess == true
        }

        if (domains.isNotEmpty()) {
            val selRes = setDomainsUserSelection(pkg, domains, true)
            if (!approveOk) {
                return selRes
            }
        }

        return Result.success(str(R.string.msg_force_approved_success))
    }

    suspend fun resolveConflictsAndApprove(
        targetPackage: String,
        targetDomains: List<String>,
        conflictingPackages: List<String>
    ): Result<String> {
        val target = checkPackage(targetPackage).getOrElse { return Result.failure(it) }

        for (rawConflict in conflictingPackages.distinct()) {
            val conflictPkg = checkPackage(rawConflict).getOrNull() ?: continue
            if (conflictPkg == target) continue

            shizuku.runCommand(
                arrayOf(
                    "pm",
                    "set-app-links-allowed",
                    "--user",
                    currentUserId,
                    "--package",
                    conflictPkg,
                    "false"
                )
            )
            shizuku.runCommand(
                arrayOf("pm", "set-app-links", "--package", conflictPkg, "0", "all")
            )
        }

        return forceApproveApp(target, targetDomains)
    }

    /**
     * Surgically clears a single non-wildcard domain from competing active apps
     * and enables/approves it for [targetPackage].
     */
    suspend fun assignDomainToApp(
        targetPackage: String,
        targetLabel: String,
        domain: String,
        competingPackages: List<String>
    ): Result<String> {
        val target = checkPackage(targetPackage).getOrElse { return Result.failure(it) }
        val cleanDomain = domain.trim()
        if (!InputValidator.isValidDomain(cleanDomain, allowWildcard = false)) {
            return Result.failure(
                IllegalArgumentException(str(R.string.error_invalid_domain, domain))
            )
        }

        for (rawConflict in competingPackages.distinct()) {
            val conflictPkg = checkPackage(rawConflict).getOrNull() ?: continue
            if (conflictPkg == target) continue

            shizuku.runCommand(
                arrayOf("pm", "set-app-links", "--package", conflictPkg, "0", cleanDomain)
            )
            shizuku.runCommand(
                arrayOf(
                    "pm",
                    "set-app-links-user-selection",
                    "--user",
                    currentUserId,
                    "--package",
                    conflictPkg,
                    "false",
                    cleanDomain
                )
            )
        }

        val allowRes = setLinkHandlingAllowed(target, true)
        if (allowRes.isFailure) return allowRes

        val approveRes = shizuku.runCommand(
            arrayOf("pm", "set-app-links", "--package", target, "2", cleanDomain)
        )
        var approveOk = approveRes.getOrNull()?.isSuccess == true
        if (!approveOk) {
            val verifyRes = shizuku.runCommand(
                arrayOf("pm", "set-app-links", "--package", target, "1", cleanDomain)
            )
            approveOk = verifyRes.getOrNull()?.isSuccess == true
        }

        val selRes = setDomainsUserSelection(target, listOf(cleanDomain), true)
        return if (selRes.isSuccess || approveOk) {
            Result.success(str(R.string.msg_domain_assigned, cleanDomain, targetLabel))
        } else {
            selRes
        }
    }

    suspend fun resetAppLinks(packageName: String): Result<String> {
        val pkg = checkPackage(packageName).getOrElse { return Result.failure(it) }
        val res = shizuku.runCommand(arrayOf("pm", "reset-app-links", pkg))
            .getOrElse { return Result.failure(it) }
        return if (res.isSuccess) {
            Result.success(str(R.string.msg_reset_success))
        } else {
            Result.failure(
                RuntimeException(
                    res.combinedOutput.ifEmpty {
                        str(R.string.error_reset_failed, res.exitCode)
                    }
                )
            )
        }
    }

    suspend fun reVerifyAppLinks(packageName: String): Result<String> {
        val pkg = checkPackage(packageName).getOrElse { return Result.failure(it) }
        val res = shizuku.runCommand(arrayOf("pm", "verify-app-links", "--re-verify", pkg))
            .getOrElse { return Result.failure(it) }
        return if (res.isSuccess) {
            Result.success(str(R.string.msg_reverify_sent))
        } else {
            Result.failure(
                RuntimeException(
                    res.combinedOutput.ifEmpty {
                        str(R.string.error_reverify_failed, res.exitCode)
                    }
                )
            )
        }
    }

    suspend fun testLink(rawUrl: String): Result<LinkTestResult> = withContext(Dispatchers.IO) {
        val normalized = InputValidator.normalizeAndValidateHttpUrl(rawUrl)
            ?: return@withContext Result.failure(
                IllegalArgumentException(str(R.string.error_invalid_url))
            )

        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(normalized)).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            addCategory(Intent.CATEGORY_DEFAULT)
        }

        val resolvedDefault = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.resolveActivity(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
            }
        }.getOrNull()

        val queried = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            }
        }.getOrDefault(emptyList())

        // Also query shell `pm resolve-activity` when Shizuku is reachable to reflect
        // system-level App Links resolution accurately.
        val pmComponent = shizuku.runCommand(
            arrayOf(
                "pm",
                "resolve-activity",
                "--brief",
                "--user",
                currentUserId,
                "-a",
                Intent.ACTION_VIEW,
                "-c",
                Intent.CATEGORY_BROWSABLE,
                "-d",
                normalized
            ),
            recordLog = false
        ).getOrNull()?.let { res ->
            if (res.isSuccess) AppLinksParser.parseResolveActivityOutput(res.stdout) else null
        }

        val pmPkg = pmComponent?.substringBefore('/')
        val defaultPkg = pmPkg ?: resolvedDefault?.activityInfo?.packageName
        val defaultActivity = pmComponent?.substringAfter('/', "")?.takeIf { it.isNotEmpty() }
            ?: resolvedDefault?.activityInfo?.name.orEmpty()

        val handlersMap = linkedMapOf<String, ResolvedLinkHandler>()
        for (ri in queried) {
            val actInfo = ri.activityInfo ?: continue
            val pkg = actInfo.packageName ?: continue
            if (pkg in SYSTEM_RESOLVER_PACKAGES) continue
            val label = runCatching { ri.loadLabel(pm).toString() }.getOrNull()
                ?.takeIf { it.isNotBlank() } ?: resolveAppLabel(pkg)
            val isDefault = pkg == defaultPkg
            val existing = handlersMap[pkg]
            if (existing == null || (isDefault && !existing.isDefault)) {
                handlersMap[pkg] = ResolvedLinkHandler(
                    packageName = pkg,
                    activityName = actInfo.name.orEmpty(),
                    appLabel = label,
                    isDefault = isDefault
                )
            }
        }

        val defaultHandler = when {
            defaultPkg == null -> null
            defaultPkg in SYSTEM_RESOLVER_PACKAGES -> ResolvedLinkHandler(
                packageName = defaultPkg,
                activityName = defaultActivity,
                appLabel = str(R.string.test_link_system_chooser),
                isDefault = true,
                isSystemChooser = true
            )
            handlersMap.containsKey(defaultPkg) -> handlersMap[defaultPkg]
            else -> ResolvedLinkHandler(
                packageName = defaultPkg,
                activityName = defaultActivity,
                appLabel = resolveAppLabel(defaultPkg),
                isDefault = true
            )
        }

        val sortedHandlers = handlersMap.values.sortedWith(
            compareByDescending<ResolvedLinkHandler> { it.isDefault }
                .thenBy { it.appLabel.lowercase(Locale.ROOT) }
        )

        Result.success(
            LinkTestResult(
                normalizedUrl = normalized,
                resolvedComponentByPm = pmComponent,
                defaultHandler = defaultHandler,
                handlers = sortedHandlers
            )
        )
    }

    suspend fun importBackup(rawJson: String): Result<BackupImportSummary> = withContext(Dispatchers.IO) {
        val parsed = BackupCodec.decode(rawJson).getOrElse {
            return@withContext Result.failure(it)
        }

        var restored = 0
        var skippedNotInstalled = 0
        var failed = 0

        for (entry in parsed.entries) {
            coroutineContext.ensureActive()
            if (!isPackageInstalled(entry.packageName)) {
                skippedNotInstalled++
                continue
            }

            val allowRes = setLinkHandlingAllowed(entry.packageName, entry.linkHandlingAllowed)
            if (allowRes.isFailure) {
                failed++
                continue
            }

            if (entry.forceApproved && entry.linkHandlingAllowed) {
                val approveRes = shizuku.runCommand(
                    arrayOf("pm", "set-app-links", "--package", entry.packageName, "2", "all"),
                    recordLog = false
                )
                if (approveRes.getOrNull()?.isSuccess != true) {
                    shizuku.runCommand(
                        arrayOf("pm", "set-app-links", "--package", entry.packageName, "1", "all"),
                        recordLog = false
                    )
                }
            }

            if (entry.enabledDomains.isNotEmpty()) {
                setDomainsUserSelection(entry.packageName, entry.enabledDomains, true)
            }
            if (entry.disabledDomains.isNotEmpty()) {
                setDomainsUserSelection(entry.packageName, entry.disabledDomains, false)
            }

            restored++
        }

        Result.success(
            BackupImportSummary(
                restoredCount = restored,
                skippedNotInstalled = skippedNotInstalled,
                skippedInvalid = parsed.invalidEntryCount,
                failedCount = failed
            )
        )
    }
}
