/*
 * SPDX-FileCopyrightText: Copyright (C) 2026 Mazen (Mazen-V500)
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
import androidx.core.net.toUri
import com.linkfix.app.R
import com.linkfix.app.model.AppLinkInfo
import com.linkfix.app.model.BackupImportSummary
import com.linkfix.app.model.DomainEntry
import com.linkfix.app.model.InstalledUserApp
import com.linkfix.app.model.LinkHandlerCategory
import com.linkfix.app.model.LinkTestResult
import com.linkfix.app.model.ResolvedLinkHandler
import com.linkfix.app.security.InputValidator
import com.linkfix.app.shizuku.ShellExecutor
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
    private val shizuku: ShellExecutor
) {
    companion object {
        private const val DIRECT_INSPECT_CONCURRENCY = 4
        private const val MAX_FALLBACK_PROBE_COUNT = 80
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

    private fun queryLocalThirdPartyPackages(): Set<String> {
        return runCatching {
            val pm = context.packageManager
            val apps = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledApplications(0)
            }
            apps.asSequence()
                .filter { info -> (info.flags and ApplicationInfo.FLAG_SYSTEM) == 0 }
                .map { it.packageName }
                .filter { InputValidator.isValidPackageName(it) }
                .toSet()
        }.getOrDefault(emptySet())
    }

    private suspend fun fetchThirdPartyPackages(useCache: Boolean = false): Set<String> {
        if (useCache && cachedThirdPartyPackages.isNotEmpty()) {
            return cachedThirdPartyPackages
        }
        val res = shizuku.runCommand(
            arrayOf("pm", "list", "packages", "-3", "--user", currentUserId),
            recordLog = false
        ).getOrNull()

        val fromPm = if (res != null && (res.isSuccess || res.stdout.isNotBlank())) {
            res.stdout.lineSequence()
                .map { it.trim() }
                .filter { it.startsWith("package:") }
                .map { it.removePrefix("package:").trim() }
                .filter { InputValidator.isValidPackageName(it) }
                .toSet()
        } else {
            emptySet()
        }

        // Union with local PackageManager non-system packages so an intermittent shell
        // hiccup never causes third-party apps to flip isSystemApp or vanish from search.
        val combined = fromPm + queryLocalThirdPartyPackages()
        if (combined.isNotEmpty()) {
            cachedThirdPartyPackages = combined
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
            appInfo != null && ((appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0)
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
        val parsedList = AppLinksParser.parse(
            rawOutput = shellRes.stdout,
            targetUserId = currentUserId
        ).toMutableList()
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

        // Pass defaultPackageName = pkg and targetUserId = currentUserId so outputs without
        // a `<pkg>:` header (MagicOS 11 / Android 17) or with secondary profiles parse cleanly.
        val parsedBlocks = AppLinksParser.parse(
            rawOutput = res.stdout,
            includeEmptyDomains = true,
            defaultPackageName = pkg,
            targetUserId = currentUserId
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

    private suspend fun isDomainActiveOnDevice(pkg: String, domain: String): Boolean {
        val info = inspectPackageLinksInternal(
            packageName = pkg,
            thirdPartyPackages = cachedThirdPartyPackages,
            allowDumpsysFallback = false,
            recordLog = false
        ).getOrNull() ?: return false
        if (!info.linkHandlingAllowed) return false
        return info.domains.any {
            it.domain.equals(domain, ignoreCase = true) && it.isEffectivelyActive
        }
    }

    private suspend fun approveDomainWithStateFallback(pkg: String, domainOrAll: String): Boolean {
        val approveRes = shizuku.runCommand(
            arrayOf("pm", "set-app-links", "--package", pkg, "2", domainOrAll)
        )
        if (approveRes.getOrNull()?.isMutationSuccess == true) {
            return true
        }
        val verifyRes = shizuku.runCommand(
            arrayOf("pm", "set-app-links", "--package", pkg, "1", domainOrAll)
        )
        return verifyRes.getOrNull()?.isMutationSuccess == true
    }

    /**
     * Clears any `denied` (`3`) verification states on [pkg] for [concreteDomains] back to
     * `0` (`STATE_NO_RESPONSE`) so Android does not silently reject subsequent enable/approve calls.
     */
    private suspend fun clearDeniedDomainsIfNeeded(pkg: String, concreteDomains: List<String>) {
        if (concreteDomains.isEmpty()) return
        val currentInfo = inspectPackageLinksInternal(
            packageName = pkg,
            thirdPartyPackages = cachedThirdPartyPackages,
            allowDumpsysFallback = false,
            recordLog = false
        ).getOrNull() ?: return

        val deniedLower = currentInfo.domains
            .filter { it.isDenied }
            .mapTo(HashSet()) { it.domain.lowercase(Locale.ROOT) }
        if (deniedLower.isEmpty()) return

        for (domain in concreteDomains) {
            coroutineContext.ensureActive()
            if (domain.lowercase(Locale.ROOT) in deniedLower) {
                shizuku.runCommand(
                    arrayOf("pm", "set-app-links", "--package", pkg, "0", domain),
                    recordLog = false
                )
            }
        }
    }

    /**
     * Demotes competing packages holding `verified` / `approved` / user-enabled claims on
     * contested domains — even when the competing package currently has
     * `linkHandlingAllowed == false`.
     *
     * Strategy:
     * 1. Reset each contested domain to `0` (`STATE_NO_RESPONSE`) + `user-selection false`
     *    so priority transfers cleanly without locking the competing app out of future toggles.
     * 2. Re-read `pm get-app-links` once per competing package.
     * 3. Escalate ONLY domains that Android refused to clear via `0` (e.g. immutable verified
     *    official apps) to `3` (`STATE_DENIED`).
     */
    private suspend fun demoteCompetingDomains(
        targetPackage: String,
        competingDomainsByPackage: Map<String, List<String>>
    ) {
        if (competingDomainsByPackage.isEmpty()) return

        for ((rawPkg, rawDomains) in competingDomainsByPackage) {
            val competingPkg = checkPackage(rawPkg).getOrNull() ?: continue
            if (competingPkg == targetPackage) continue

            val validDomains = rawDomains
                .map { it.trim() }
                .filter { InputValidator.isValidDomain(it, allowWildcard = false) }
                .distinctBy { it.lowercase(Locale.ROOT) }
            if (validDomains.isEmpty()) continue

            for (domain in validDomains) {
                coroutineContext.ensureActive()
                shizuku.runCommand(
                    arrayOf("pm", "set-app-links", "--package", competingPkg, "0", domain)
                )
                shizuku.runCommand(
                    arrayOf(
                        "pm",
                        "set-app-links-user-selection",
                        "--user",
                        currentUserId,
                        "--package",
                        competingPkg,
                        "false",
                        domain
                    )
                )
            }

            // Re-verify post-command state and escalate ONLY domains that remained verified/approved.
            val after = inspectPackageLinksInternal(
                packageName = competingPkg,
                thirdPartyPackages = cachedThirdPartyPackages,
                allowDumpsysFallback = false,
                recordLog = false
            ).getOrNull() ?: continue

            val stillClaimedLower = after.domains
                .filter { it.hasGlobalVerificationClaim || (after.linkHandlingAllowed && it.isUserEnabled) }
                .mapTo(HashSet()) { it.domain.lowercase(Locale.ROOT) }

            for (domain in validDomains) {
                coroutineContext.ensureActive()
                if (domain.lowercase(Locale.ROOT) in stillClaimedLower) {
                    shizuku.runCommand(
                        arrayOf("pm", "set-app-links", "--package", competingPkg, "3", domain)
                    )
                }
            }
        }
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

        return if (res.isMutationSuccess) {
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

    /**
     * Enables or disables a single concrete domain. When enabling, automatically demotes
     * competing apps claiming that domain (including apps with `linkHandlingAllowed == false`),
     * clears any `denied` (`3`) state, and verifies the resulting system state via `pm get-app-links`.
     */
    suspend fun setSingleDomainState(
        packageName: String,
        domain: String,
        enabled: Boolean,
        competingPackages: List<String> = emptyList()
    ): Result<String> {
        val pkg = checkPackage(packageName).getOrElse { return Result.failure(it) }
        val cleanDomain = domain.trim()
        if (!InputValidator.isValidDomain(cleanDomain, allowWildcard = false)) {
            return Result.failure(
                IllegalArgumentException(str(R.string.error_invalid_domain, domain))
            )
        }

        if (enabled) {
            if (competingPackages.isNotEmpty()) {
                demoteCompetingDomains(
                    targetPackage = pkg,
                    competingDomainsByPackage = competingPackages.distinct().associateWith {
                        listOf(cleanDomain)
                    }
                )
            }

            val allowRes = setLinkHandlingAllowed(pkg, true)
            if (allowRes.isFailure) return allowRes

            clearDeniedDomainsIfNeeded(pkg, listOf(cleanDomain))

            val selRes = shizuku.runCommand(
                arrayOf(
                    "pm",
                    "set-app-links-user-selection",
                    "--user",
                    currentUserId,
                    "--package",
                    pkg,
                    "true",
                    cleanDomain
                )
            ).getOrElse { return Result.failure(it) }

            // Verify whether Android actually applied the selection (AOSP silently exits 0
            // without changing state when a domain cannot be user-selected).
            if (selRes.isMutationSuccess && isDomainActiveOnDevice(pkg, cleanDomain)) {
                return Result.success(str(R.string.msg_domain_enabled, cleanDomain))
            }

            // Escalate to direct domain approval (`2`, fallback `1`) and re-verify.
            approveDomainWithStateFallback(pkg, cleanDomain)
            shizuku.runCommand(
                arrayOf(
                    "pm",
                    "set-app-links-user-selection",
                    "--user",
                    currentUserId,
                    "--package",
                    pkg,
                    "true",
                    cleanDomain
                ),
                recordLog = false
            )

            return if (isDomainActiveOnDevice(pkg, cleanDomain)) {
                Result.success(str(R.string.msg_domain_enabled, cleanDomain))
            } else {
                Result.failure(
                    RuntimeException(str(R.string.error_domain_rejected_by_system, cleanDomain))
                )
            }
        } else {
            val resetRes = shizuku.runCommand(
                arrayOf("pm", "set-app-links", "--package", pkg, "0", cleanDomain),
                recordLog = false
            )
            val selRes = shizuku.runCommand(
                arrayOf(
                    "pm",
                    "set-app-links-user-selection",
                    "--user",
                    currentUserId,
                    "--package",
                    pkg,
                    "false",
                    cleanDomain
                )
            )
            val selOk = selRes.getOrNull()?.isMutationSuccess == true
            val resetOk = resetRes.getOrNull()?.isMutationSuccess == true
            return if (selOk || (resetOk && !isDomainActiveOnDevice(pkg, cleanDomain))) {
                Result.success(str(R.string.msg_domain_disabled, cleanDomain))
            } else {
                val err = selRes.exceptionOrNull()?.message
                    ?: selRes.getOrNull()?.combinedOutput?.takeIf { it.isNotEmpty() }
                    ?: resetRes.exceptionOrNull()?.message
                    ?: resetRes.getOrNull()?.combinedOutput?.takeIf { it.isNotEmpty() }
                    ?: str(R.string.error_command_failed_exit, selRes.getOrNull()?.exitCode ?: -1)
                Result.failure(RuntimeException(err))
            }
        }
    }

    suspend fun setDomainsUserSelection(
        packageName: String,
        domains: List<String>,
        enabled: Boolean,
        competingDomainsByPackage: Map<String, List<String>> = emptyMap()
    ): Result<String> {
        val pkg = checkPackage(packageName).getOrElse { return Result.failure(it) }
        val validDomains = domains
            .map { it.trim() }
            .filter { InputValidator.isValidDomain(it, allowWildcard = false) }
            .distinctBy { it.lowercase(Locale.ROOT) }

        if (validDomains.isEmpty()) {
            return Result.success("")
        }

        if (enabled) {
            demoteCompetingDomains(pkg, competingDomainsByPackage)
            clearDeniedDomainsIfNeeded(pkg, validDomains)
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
            if (res.isMutationSuccess) {
                okCount++
            } else {
                failedList.add("$domain: ${res.combinedOutput.ifEmpty { "exit=${res.exitCode}" }}")
            }
        }

        if (enabled && okCount > 0) {
            // Re-verify actual applied domains against `pm get-app-links` so silent
            // AOSP no-ops are escalated to `set-app-links` or reported honestly.
            val after = inspectPackageLinksInternal(
                packageName = pkg,
                thirdPartyPackages = cachedThirdPartyPackages,
                allowDumpsysFallback = false,
                recordLog = false
            ).getOrNull()
            if (after != null) {
                val activeSet = after.domains
                    .filter { it.isEffectivelyActive }
                    .mapTo(HashSet()) { it.domain.lowercase(Locale.ROOT) }
                val unapplied = validDomains.filter { it.lowercase(Locale.ROOT) !in activeSet }
                if (unapplied.isNotEmpty()) {
                    for (domain in unapplied) {
                        coroutineContext.ensureActive()
                        approveDomainWithStateFallback(pkg, domain)
                        shizuku.runCommand(
                            arrayOf(
                                "pm",
                                "set-app-links-user-selection",
                                "--user",
                                currentUserId,
                                "--package",
                                pkg,
                                "true",
                                domain
                            ),
                            recordLog = false
                        )
                    }
                    val finalAfter = inspectPackageLinksInternal(
                        packageName = pkg,
                        thirdPartyPackages = cachedThirdPartyPackages,
                        allowDumpsysFallback = false,
                        recordLog = false
                    ).getOrNull()
                    if (finalAfter != null) {
                        val finalActive = finalAfter.domains
                            .filter { it.isEffectivelyActive }
                            .mapTo(HashSet()) { it.domain.lowercase(Locale.ROOT) }
                        val appliedCount = validDomains.count { it.lowercase(Locale.ROOT) in finalActive }
                        val skippedCount = validDomains.size - appliedCount
                        return when {
                            appliedCount == 0 -> Result.failure(
                                RuntimeException(
                                    str(R.string.error_domain_rejected_by_system, validDomains.first())
                                )
                            )
                            skippedCount > 0 -> Result.success(
                                str(
                                    R.string.msg_domains_updated_partial,
                                    appliedCount,
                                    validDomains.size,
                                    skippedCount
                                )
                            )
                            else -> Result.success(str(R.string.msg_domains_updated, appliedCount))
                        }
                    }
                }
                val appliedCount = validDomains.size - unapplied.size
                return Result.success(str(R.string.msg_domains_updated, appliedCount))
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

    /**
     * Disables all actionable domains for [packageName]. Because `set-app-links-user-selection false`
     * alone does NOT turn off domains previously approved via `Force approve` (`STATE_APPROVED`),
     * this resets force-approved domains back to `0` (`STATE_NO_RESPONSE`) AND disables all
     * user selections without touching immutable system-verified (`verified`) domains.
     */
    suspend fun disableDomainsForApp(
        packageName: String,
        appLabel: String,
        domains: List<DomainEntry>
    ): Result<String> {
        val pkg = checkPackage(packageName).getOrElse { return Result.failure(it) }
        val actionable = domains.filter { it.isActionableToggle }
        val hasWildcardApproved = domains.any { it.domain.startsWith("*") && it.isForceApproved }
        val hasImmutableVerified = domains.any { it.isImmutableVerified }

        if (hasWildcardApproved && !hasImmutableVerified) {
            shizuku.runCommand(
                arrayOf("pm", "set-app-links", "--package", pkg, "0", "all")
            )
        }

        val concreteDomains = actionable
            .map { it.domain.trim() }
            .filter { InputValidator.isValidDomain(it, allowWildcard = false) }
            .distinctBy { it.lowercase(Locale.ROOT) }

        var okCount = 0
        val failedList = mutableListOf<String>()

        for (domain in concreteDomains) {
            coroutineContext.ensureActive()
            val resetRes = shizuku.runCommand(
                arrayOf("pm", "set-app-links", "--package", pkg, "0", domain)
            )
            val selRes = shizuku.runCommand(
                arrayOf(
                    "pm",
                    "set-app-links-user-selection",
                    "--user",
                    currentUserId,
                    "--package",
                    pkg,
                    "false",
                    domain
                )
            )
            val resetOk = resetRes.getOrNull()?.isMutationSuccess == true
            val selOk = selRes.getOrNull()?.isMutationSuccess == true
            if (resetOk || selOk) {
                okCount++
            } else {
                val err = selRes.exceptionOrNull()?.message
                    ?: selRes.getOrNull()?.combinedOutput
                    ?: resetRes.getOrNull()?.combinedOutput
                    ?: "failed"
                failedList.add("$domain: $err")
            }
        }

        return if (okCount > 0 || (hasWildcardApproved && !hasImmutableVerified)) {
            Result.success(str(R.string.msg_all_domains_disabled, appLabel))
        } else if (concreteDomains.isEmpty()) {
            Result.success(str(R.string.msg_all_domains_disabled, appLabel))
        } else {
            Result.failure(
                RuntimeException(
                    str(R.string.error_no_domains_updated, failedList.take(2).joinToString(" | "))
                )
            )
        }
    }

    suspend fun forceApproveApp(
        packageName: String,
        domains: List<String>,
        competingDomainsByPackage: Map<String, List<String>> = emptyMap()
    ): Result<String> {
        val pkg = checkPackage(packageName).getOrElse { return Result.failure(it) }

        // Automatically demote competing apps holding verified/approved/enabled claims on
        // these domains first (including apps with linkHandlingAllowed == false).
        demoteCompetingDomains(pkg, competingDomainsByPackage)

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

        if (!allowRes.isMutationSuccess) {
            return Result.failure(
                RuntimeException(
                    allowRes.combinedOutput.ifEmpty {
                        str(R.string.error_enable_links_failed, allowRes.exitCode)
                    }
                )
            )
        }

        val concreteDomains = domains
            .map { it.trim() }
            .filter { InputValidator.isValidDomain(it, allowWildcard = false) }
            .distinctBy { it.lowercase(Locale.ROOT) }

        clearDeniedDomainsIfNeeded(pkg, concreteDomains)

        // First try state `2` (STATE_APPROVED) for all autoVerify domains.
        var bulkApproved = shizuku.runCommand(
            arrayOf("pm", "set-app-links", "--package", pkg, "2", "all")
        ).getOrNull()?.isMutationSuccess == true

        // Verify whether domains actually became approved; if state `2` silently no-oped
        // or failed on this ROM, fall back to state `1` (STATE_SUCCESS / verified).
        val afterBulk = inspectPackageLinksInternal(
            packageName = pkg,
            thirdPartyPackages = cachedThirdPartyPackages,
            allowDumpsysFallback = false,
            recordLog = false
        ).getOrNull()
        val stillUnapproved = afterBulk?.domains?.any { !it.isEffectivelyActive } ?: !bulkApproved
        if (!bulkApproved || stillUnapproved) {
            val verifyAllOk = shizuku.runCommand(
                arrayOf("pm", "set-app-links", "--package", pkg, "1", "all")
            ).getOrNull()?.isMutationSuccess == true
            bulkApproved = bulkApproved || verifyAllOk
        }

        // Also explicitly approve/user-select non-wildcard domains (important for companion
        // non-autoVerify web hosts that `pm set-app-links ... all` does not cover).
        if (concreteDomains.isNotEmpty()) {
            val midInfo = inspectPackageLinksInternal(
                packageName = pkg,
                thirdPartyPackages = cachedThirdPartyPackages,
                allowDumpsysFallback = false,
                recordLog = false
            ).getOrNull()
            val activeLower = midInfo?.domains
                ?.filter { it.isEffectivelyActive }
                ?.mapTo(HashSet()) { it.domain.lowercase(Locale.ROOT) }
                ?: emptySet()
            val remaining = concreteDomains.filter { it.lowercase(Locale.ROOT) !in activeLower }
            for (domain in remaining) {
                coroutineContext.ensureActive()
                shizuku.runCommand(
                    arrayOf(
                        "pm",
                        "set-app-links-user-selection",
                        "--user",
                        currentUserId,
                        "--package",
                        pkg,
                        "true",
                        domain
                    )
                )
                if (!isDomainActiveOnDevice(pkg, domain)) {
                    approveDomainWithStateFallback(pkg, domain)
                }
            }
        }

        val finalInfo = inspectPackageLinksInternal(
            packageName = pkg,
            thirdPartyPackages = cachedThirdPartyPackages,
            allowDumpsysFallback = false,
            recordLog = false
        ).getOrNull()

        if (finalInfo != null && concreteDomains.isNotEmpty()) {
            val finalActive = finalInfo.domains
                .filter { it.isEffectivelyActive }
                .mapTo(HashSet()) { it.domain.lowercase(Locale.ROOT) }
            val ok = concreteDomains.count { it.lowercase(Locale.ROOT) in finalActive }
            val skipped = concreteDomains.size - ok
            return when {
                ok == 0 && !bulkApproved -> Result.failure(
                    RuntimeException(
                        str(R.string.error_domain_rejected_by_system, concreteDomains.first())
                    )
                )
                ok > 0 && skipped > 0 -> Result.success(
                    str(R.string.msg_domains_updated_partial, ok, concreteDomains.size, skipped)
                )
                else -> Result.success(str(R.string.msg_force_approved_success))
            }
        }

        return Result.success(str(R.string.msg_force_approved_success))
    }

    suspend fun resolveConflictsAndApprove(
        targetPackage: String,
        targetDomains: List<String>,
        conflictingPackages: List<String>,
        competingDomainsByPackage: Map<String, List<String>> = emptyMap()
    ): Result<String> {
        val target = checkPackage(targetPackage).getOrElse { return Result.failure(it) }
        val concreteTargetDomains = targetDomains
            .map { it.trim() }
            .filter { InputValidator.isValidDomain(it, allowWildcard = false) }
            .distinctBy { it.lowercase(Locale.ROOT) }

        val demotionMap = linkedMapOf<String, List<String>>()
        for ((pkg, doms) in competingDomainsByPackage) {
            if (pkg != target && doms.isNotEmpty()) {
                demotionMap[pkg] = doms
            }
        }
        for (rawConflict in conflictingPackages.distinct()) {
            val conflictPkg = checkPackage(rawConflict).getOrNull() ?: continue
            if (conflictPkg == target) continue
            if (conflictPkg !in demotionMap && concreteTargetDomains.isNotEmpty()) {
                demotionMap[conflictPkg] = concreteTargetDomains
            }
        }

        demoteCompetingDomains(target, demotionMap)

        // If any conflicting package still holds a wildcard or sticky active overlap on
        // target domains after per-domain demotion, turn off its link handling as a fallback.
        val targetDomainLowerSet = targetDomains.mapTo(HashSet()) { it.trim().lowercase(Locale.ROOT) }
        for (conflictPkg in demotionMap.keys) {
            val after = inspectPackageLinksInternal(
                packageName = conflictPkg,
                thirdPartyPackages = cachedThirdPartyPackages,
                allowDumpsysFallback = false,
                recordLog = false
            ).getOrNull() ?: continue
            val stillOverlaps = after.domains.any {
                it.isEffectivelyActive && it.domain.lowercase(Locale.ROOT) in targetDomainLowerSet
            }
            if (stillOverlaps) {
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
            }
        }

        return forceApproveApp(target, targetDomains)
    }

    /**
     * Exclusive 1-tap domain priority switch: demotes every competing app claiming [domain]
     * (via `0` + `user-selection false`, escalating to `3` only if Android kept the competing
     * domain verified/approved), clears any `denied` state on [targetPackage], enables and
     * approves [domain] on [targetPackage], and verifies the final on-device state.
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

        demoteCompetingDomains(
            targetPackage = target,
            competingDomainsByPackage = competingPackages.distinct().associateWith {
                listOf(cleanDomain)
            }
        )

        val allowRes = setLinkHandlingAllowed(target, true)
        if (allowRes.isFailure) return allowRes

        clearDeniedDomainsIfNeeded(target, listOf(cleanDomain))
        approveDomainWithStateFallback(target, cleanDomain)
        shizuku.runCommand(
            arrayOf(
                "pm",
                "set-app-links-user-selection",
                "--user",
                currentUserId,
                "--package",
                target,
                "true",
                cleanDomain
            )
        )

        return if (isDomainActiveOnDevice(target, cleanDomain)) {
            Result.success(str(R.string.msg_domain_assigned, cleanDomain, targetLabel))
        } else {
            Result.failure(
                RuntimeException(str(R.string.error_domain_rejected_by_system, cleanDomain))
            )
        }
    }

    suspend fun resetAppLinks(packageName: String): Result<String> {
        val pkg = checkPackage(packageName).getOrElse { return Result.failure(it) }
        val res = shizuku.runCommand(arrayOf("pm", "reset-app-links", pkg))
            .getOrElse { return Result.failure(it) }
        return if (res.isMutationSuccess) {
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
        return if (res.isMutationSuccess) {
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

    private fun queryActivitiesCompat(pm: PackageManager, intent: Intent, flags: Int) = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, flags)
        }
    }.getOrDefault(emptyList())

    private fun resolveActivityCompat(pm: PackageManager, intent: Intent, flags: Int) = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.resolveActivity(intent, PackageManager.ResolveInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.resolveActivity(intent, flags)
        }
    }.getOrNull()

    /**
     * Identifies genuine web browsers via `CATEGORY_APP_BROWSER` (`ACTION_MAIN` and
     * `ACTION_VIEW` probes) so download managers, webview containers, and social apps
     * with catch-all `https` filters are never mislabeled as web browsers.
     */
    private fun detectTrueBrowserPackages(pm: PackageManager): Set<String> {
        val browsers = HashSet<String>()
        val probes = listOf(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_BROWSER),
            Intent(Intent.ACTION_VIEW, "https://".toUri()).addCategory(Intent.CATEGORY_APP_BROWSER),
            Intent(Intent.ACTION_VIEW, "http://".toUri()).addCategory(Intent.CATEGORY_APP_BROWSER)
        )
        for (probe in probes) {
            for (ri in queryActivitiesCompat(pm, probe, PackageManager.MATCH_ALL)) {
                val actInfo = ri.activityInfo ?: continue
                val pkg = actInfo.packageName ?: continue
                if (!AppLinksParser.isSystemResolverComponent(pkg, actInfo.name.orEmpty())) {
                    browsers.add(pkg)
                }
            }
        }
        return browsers
    }

    /**
     * Identifies packages declaring generic catch-all `http`/`https` intent filters
     * (without host restrictions), such as browsers, download managers, and link interceptors.
     */
    private fun detectCatchAllUrlPackages(pm: PackageManager): Set<String> {
        val catchAll = HashSet<String>()
        val probes = listOf(
            Intent(Intent.ACTION_VIEW, Uri.fromParts("http", "", null)).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
            },
            Intent(Intent.ACTION_VIEW, "https://linkfix-browser-probe.invalid/".toUri()).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
            }
        )
        for (probe in probes) {
            for (ri in queryActivitiesCompat(pm, probe, PackageManager.MATCH_ALL)) {
                val actInfo = ri.activityInfo ?: continue
                val pkg = actInfo.packageName ?: continue
                if (!AppLinksParser.isSystemResolverComponent(pkg, actInfo.name.orEmpty())) {
                    catchAll.add(pkg)
                }
            }
        }
        return catchAll
    }

    private fun findBestMatchingDomainEntry(
        app: AppLinkInfo?,
        urlHost: String
    ): DomainEntry? {
        if (app == null) return null
        val exact = app.domains.firstOrNull { it.domain.equals(urlHost, ignoreCase = true) }
        if (exact != null) return exact
        return app.domains
            .filter { AppLinksParser.hostMatchesDomain(urlHost, it.domain) }
            .maxByOrNull { it.domain.length }
    }

    suspend fun testLink(
        rawUrl: String,
        knownApps: List<AppLinkInfo> = emptyList()
    ): Result<LinkTestResult> = withContext(Dispatchers.IO) {
        val normalized = InputValidator.normalizeAndValidateHttpUrl(rawUrl)
            ?: return@withContext Result.failure(
                IllegalArgumentException(str(R.string.error_invalid_url))
            )
        val urlHost = InputValidator.extractHostFromUrl(normalized)
            ?: return@withContext Result.failure(
                IllegalArgumentException(str(R.string.error_invalid_url))
            )

        val pm = context.packageManager
        val uri = normalized.toUri()
        val viewIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
        }
        val trueBrowserPackages = detectTrueBrowserPackages(pm)
        val catchAllUrlPackages = detectCatchAllUrlPackages(pm)

        // 1. Determine the true system default handler (what Launch link will open right now).
        val resolvedDefault = resolveActivityCompat(pm, viewIntent, PackageManager.MATCH_DEFAULT_ONLY)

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
            if (res.isSuccess || res.stdout.isNotBlank()) {
                AppLinksParser.parseResolveActivityOutput(res.stdout)
            } else {
                null
            }
        }

        val pmPkg = pmComponent?.substringBefore('/')
        val defaultPkg = pmPkg ?: resolvedDefault?.activityInfo?.packageName
        val defaultActivity = pmComponent?.substringAfter('/', "")?.takeIf { it.isNotEmpty() }
            ?: resolvedDefault?.activityInfo?.name.orEmpty()
        val isDefaultSystemChooser = defaultPkg != null &&
            AppLinksParser.isSystemResolverComponent(defaultPkg, defaultActivity)

        val knownByPkg = knownApps.associateBy { it.packageName }
        val handlersMap = linkedMapOf<String, ResolvedLinkHandler>()

        fun recordHandler(
            pkg: String,
            activityName: String,
            label: String
        ) {
            if (AppLinksParser.isSystemResolverComponent(pkg, activityName)) return
            val isDefault = !isDefaultSystemChooser && pkg == defaultPkg
            val appInfo = knownByPkg[pkg]
            val category = AppLinksParser.classifyLinkHandler(
                packageName = pkg,
                urlHost = urlHost,
                trueBrowserPackages = trueBrowserPackages,
                catchAllUrlPackages = catchAllUrlPackages,
                knownApp = appInfo
            )
            val matchedEntry = if (category == LinkHandlerCategory.DEDICATED_APP) {
                findBestMatchingDomainEntry(appInfo, urlHost)
            } else {
                null
            }
            val existing = handlersMap[pkg]
            if (existing == null ||
                (isDefault && !existing.isDefault) ||
                (existing.activityName.isBlank() && activityName.isNotBlank())
            ) {
                handlersMap[pkg] = ResolvedLinkHandler(
                    packageName = pkg,
                    activityName = activityName.ifBlank { existing?.activityName.orEmpty() },
                    appLabel = label,
                    isDefault = isDefault,
                    category = category,
                    linkHandlingAllowed = if (category == LinkHandlerCategory.DEDICATED_APP) {
                        appInfo?.linkHandlingAllowed
                    } else {
                        null
                    },
                    matchedDomainEntry = matchedEntry
                )
            }
        }

        // 2. Global PackageManager query (returns browsers, generic catch-alls, and approved app).
        for (ri in queryActivitiesCompat(pm, viewIntent, PackageManager.MATCH_ALL)) {
            val actInfo = ri.activityInfo ?: continue
            val pkg = actInfo.packageName ?: continue
            val label = runCatching { ri.loadLabel(pm).toString() }.getOrNull()
                ?.takeIf { it.isNotBlank() } ?: resolveAppLabel(pkg)
            recordHandler(pkg, actInfo.name.orEmpty(), label)
        }

        // 3. Shell `pm query-activities` cross-check using full action/category names.
        val pmQueriedComponents = shizuku.runCommand(
            arrayOf(
                "pm",
                "query-activities",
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
            if (res.isSuccess || res.stdout.isNotBlank()) {
                AppLinksParser.parseQueryActivitiesOutput(res.stdout)
            } else {
                emptyList()
            }
        }.orEmpty()

        for (comp in pmQueriedComponents) {
            val pkg = comp.substringBefore('/')
            val act = comp.substringAfter('/', "")
            if (InputValidator.isValidPackageName(pkg) &&
                !AppLinksParser.isSystemResolverComponent(pkg, act)
            ) {
                recordHandler(pkg, act, resolveAppLabel(pkg))
            }
        }

        // 4. Bypass Android 12+ implicit web-intent domain filtering via package-scoped
        // `queryIntentActivities(intent.setPackage(pkg))`. Because `setPackage` makes the
        // intent package-explicit, Android evaluates each app's actual `<intent-filter>`
        // (host + path/prefix/pattern) without hiding unverified non-browser apps.
        val candidatePackages = linkedSetOf<String>()
        for (app in knownApps) {
            if (app.packageName in trueBrowserPackages) continue
            if (app.domains.any {
                    AppLinksParser.hostMatchesDomain(urlHost, it.domain) ||
                        AppLinksParser.hostRelatedToDomain(urlHost, it.domain)
                }
            ) {
                candidatePackages.add(app.packageName)
            }
        }
        // Also scan installed non-browser third-party apps (catches apps not yet in knownApps
        // or when Test link is opened before Shizuku connects).
        for (pkg in queryLocalThirdPartyPackages()) {
            if (pkg !in trueBrowserPackages) {
                candidatePackages.add(pkg)
            }
        }

        for (pkg in candidatePackages) {
            coroutineContext.ensureActive()
            val pkgIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                setPackage(pkg)
            }
            val matches = queryActivitiesCompat(pm, pkgIntent, PackageManager.MATCH_DEFAULT_ONLY)
                .ifEmpty { queryActivitiesCompat(pm, pkgIntent, 0) }
            val best = matches.firstOrNull() ?: continue
            val actInfo = best.activityInfo ?: continue
            val label = runCatching { best.loadLabel(pm).toString() }.getOrNull()
                ?.takeIf { it.isNotBlank() } ?: resolveAppLabel(pkg)
            recordHandler(pkg, actInfo.name.orEmpty(), label)
        }

        // 5. Cross-check loaded AppLinkInfo domain lists so any installed non-browser app
        // declaring a matching host always appears under Matching apps (even if a bare URL
        // or strict path filter did not return an Activity from PackageManager).
        for (app in knownApps) {
            if (app.packageName in trueBrowserPackages) continue
            if (app.packageName in handlersMap) continue
            if (app.domains.any { AppLinksParser.hostMatchesDomain(urlHost, it.domain) }) {
                recordHandler(app.packageName, "", app.appLabel)
            }
        }

        // Refresh live App Links state for matched dedicated apps not yet in knownApps.
        val enrichedHandlers = handlersMap.values.map { handler ->
            if (handler.category == LinkHandlerCategory.DEDICATED_APP &&
                handler.linkHandlingAllowed == null
            ) {
                val liveInfo = inspectPackageLinksInternal(
                    packageName = handler.packageName,
                    thirdPartyPackages = cachedThirdPartyPackages,
                    allowDumpsysFallback = false,
                    recordLog = false
                ).getOrNull()
                if (liveInfo != null) {
                    handler.copy(
                        linkHandlingAllowed = liveInfo.linkHandlingAllowed,
                        matchedDomainEntry = findBestMatchingDomainEntry(liveInfo, urlHost)
                    )
                } else {
                    handler
                }
            } else {
                handler
            }
        }

        val enrichedByPkg = enrichedHandlers.associateBy { it.packageName }
        val defaultHandler = when {
            defaultPkg == null -> null
            isDefaultSystemChooser -> ResolvedLinkHandler(
                packageName = defaultPkg,
                activityName = defaultActivity,
                appLabel = str(R.string.test_link_system_chooser),
                isDefault = true,
                isSystemChooser = true
            )
            enrichedByPkg.containsKey(defaultPkg) -> enrichedByPkg[defaultPkg]
            else -> {
                val appInfo = knownByPkg[defaultPkg]
                val category = AppLinksParser.classifyLinkHandler(
                    packageName = defaultPkg,
                    urlHost = urlHost,
                    trueBrowserPackages = trueBrowserPackages,
                    catchAllUrlPackages = catchAllUrlPackages,
                    knownApp = appInfo
                )
                ResolvedLinkHandler(
                    packageName = defaultPkg,
                    activityName = defaultActivity,
                    appLabel = resolveAppLabel(defaultPkg),
                    isDefault = true,
                    category = category,
                    linkHandlingAllowed = if (category == LinkHandlerCategory.DEDICATED_APP) {
                        appInfo?.linkHandlingAllowed
                    } else {
                        null
                    },
                    matchedDomainEntry = if (category == LinkHandlerCategory.DEDICATED_APP) {
                        findBestMatchingDomainEntry(appInfo, urlHost)
                    } else {
                        null
                    }
                )
            }
        }

        // Sort dedicated matching apps first, then genuine browsers, then generic catch-all handlers.
        val sortedHandlers = enrichedHandlers.sortedWith(
            compareBy<ResolvedLinkHandler> {
                when (it.category) {
                    LinkHandlerCategory.DEDICATED_APP -> 0
                    LinkHandlerCategory.BROWSER -> 1
                    LinkHandlerCategory.GENERIC_URL_HANDLER -> 2
                }
            }
                .thenByDescending { it.isDefault }
                .thenByDescending { it.isDomainActiveForHost }
                .thenBy { it.appLabel.lowercase(Locale.ROOT) }
        )

        val appHandlers = sortedHandlers.filter {
            it.category == LinkHandlerCategory.DEDICATED_APP && !it.isSystemChooser
        }
        val diagnosis = AppLinksParser.diagnoseTestLink(
            urlHost = urlHost,
            defaultHandler = defaultHandler,
            appHandlers = appHandlers,
            knownApps = knownApps
        )

        Result.success(
            LinkTestResult(
                normalizedUrl = normalized,
                host = urlHost,
                resolvedComponentByPm = pmComponent,
                defaultHandler = defaultHandler,
                handlers = sortedHandlers,
                diagnosis = diagnosis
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

            var entryFailed = false
            if (entry.forceApproved && entry.linkHandlingAllowed) {
                if (!approveDomainWithStateFallback(entry.packageName, "all")) {
                    entryFailed = true
                }
            }

            if (entry.linkHandlingAllowed && entry.enabledDomains.isNotEmpty()) {
                val enRes = setDomainsUserSelection(entry.packageName, entry.enabledDomains, true)
                if (enRes.isFailure) {
                    entryFailed = true
                }
            }
            if (entry.disabledDomains.isNotEmpty()) {
                val disRes = setDomainsUserSelection(entry.packageName, entry.disabledDomains, false)
                if (disRes.isFailure) {
                    entryFailed = true
                }
            }

            if (entryFailed) {
                failed++
            } else {
                restored++
            }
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
