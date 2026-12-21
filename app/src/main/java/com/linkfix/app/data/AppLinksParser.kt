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

import com.linkfix.app.model.AppFilter
import com.linkfix.app.model.AppLinkInfo
import com.linkfix.app.model.DetailPrimaryBannerState
import com.linkfix.app.model.DomainClaim
import com.linkfix.app.model.DomainConflict
import com.linkfix.app.model.DomainEntry
import com.linkfix.app.model.InstalledUserApp
import com.linkfix.app.model.LinkHandlerCategory
import com.linkfix.app.model.ResolvedLinkHandler
import com.linkfix.app.model.TestLinkDiagnosis
import com.linkfix.app.security.InputValidator
import java.text.Normalizer
import java.util.Locale

data class ParsedPackageLinks(
    val packageName: String,
    val signatures: String,
    val linkHandlingAllowed: Boolean,
    val domains: List<DomainEntry>
)

/**
 * Pure Kotlin parser and graph/sorting/search utilities for Android App Links output
 * (`pm get-app-links`, `dumpsys package`, `pm resolve-activity`, `pm query-activities`)
 * across Android 12–17 (including OEM skins such as HONOR MagicOS 10/11).
 */
object AppLinksParser {

    private val hostExtractRegex = Regex("""host="([^"]+)"""")
    private val filterHeaderRegex = Regex("""^[0-9a-fA-F]+\s+([a-zA-Z][a-zA-Z0-9_]*(?:\.[a-zA-Z0-9_]+)+)/""")
    private val componentRegex = Regex(
        """^(android|[a-zA-Z][a-zA-Z0-9_]*(?:\.[a-zA-Z0-9_]+)+)/(\.?[a-zA-Z0-9_$.]+)$"""
    )
    private val combiningMarksRegex = Regex("""\p{Mn}+""")
    private val invisibleCharsRegex = Regex("""[\u200B-\u200F\u202A-\u202E\u2066-\u2069\uFEFF\u0640]""")
    private val whitespaceRunsRegex = Regex("""\s+""")

    private val systemResolverPackages = setOf(
        "android",
        "com.android.intentresolver",
        "com.hihonor.android.internal.app",
        "com.huawei.android.internal.app",
        "com.oplus.resolver",
        "com.coloros.resolver"
    )

    private val systemResolverActivityNames = setOf(
        "resolveractivity",
        "chooseractivity",
        "hwresolveractivity",
        "hwchooseractivity",
        "intentforwarderactivity",
        "resolveractivityex"
    )

    private enum class Section {
        NONE,
        DOMAIN_VERIFICATION,
        INVALID_DOMAINS,
        USER_SECTION,
        SELECTION_ENABLED,
        SELECTION_DISABLED,
        IGNORED_SECTION
    }

    /**
     * Parses `pm get-app-links` output. When [targetUserId] is provided (e.g. `"0"`),
     * only the matching `User <id>:` section is applied so secondary profiles or OEM
     * clone-app users (`User 10:`, `User 128:`, `User 999:`) never overwrite User 0.
     */
    fun parse(
        rawOutput: String,
        includeEmptyDomains: Boolean = false,
        defaultPackageName: String? = null,
        targetUserId: String? = null
    ): List<ParsedPackageLinks> {
        val deduped = linkedMapOf<String, ParsedPackageLinks>()

        var currentPkg: String? = defaultPackageName
        var packageIndent = -1
        var signatures = ""
        var linkHandlingAllowed = true
        val domainStates = linkedMapOf<String, String>()
        val enabledDomains = linkedSetOf<String>()
        val disabledDomains = linkedSetOf<String>()
        var section = Section.NONE
        var sawUserSection = false
        var activeUserMatches = true

        fun flushCurrent() {
            val pkg = currentPkg ?: return
            val allDomainNames = linkedSetOf<String>()
            allDomainNames.addAll(domainStates.keys)
            allDomainNames.addAll(enabledDomains)
            allDomainNames.addAll(disabledDomains)

            if (allDomainNames.isNotEmpty() || includeEmptyDomains) {
                val entries = allDomainNames.map { domain ->
                    DomainEntry(
                        domain = domain,
                        verificationState = domainStates[domain] ?: "none",
                        isUserEnabled = domain in enabledDomains,
                        isUserDisabled = domain in disabledDomains
                    )
                }.sortedBy { it.domain }

                val existing = deduped[pkg]
                if (existing == null || entries.size >= existing.domains.size) {
                    deduped[pkg] = ParsedPackageLinks(
                        packageName = pkg,
                        signatures = signatures,
                        linkHandlingAllowed = linkHandlingAllowed,
                        domains = entries
                    )
                }
            }

            currentPkg = null
            signatures = ""
            linkHandlingAllowed = true
            domainStates.clear()
            enabledDomains.clear()
            disabledDomains.clear()
            section = Section.NONE
            sawUserSection = false
            activeUserMatches = true
        }

        rawOutput.lineSequence().forEach { rawLine ->
            if (rawLine.isBlank()) return@forEach

            val indent = rawLine.indexOfFirst { !it.isWhitespace() }.let { if (it < 0) 0 else it }
            val trimmed = rawLine.trim()

            // Detect package header lines (e.g. `com.example.app:`).
            val allowedHeaderIndent = if (packageIndent >= 0) packageIndent else 4
            if (indent <= allowedHeaderIndent && trimmed.endsWith(":")) {
                val candidate = trimmed.removeSuffix(":").trim()
                if (InputValidator.isValidPackageName(candidate) && !candidate.startsWith("User")) {
                    if (packageIndent < 0) {
                        packageIndent = indent
                    }
                    val hasCollectedData = domainStates.isNotEmpty() ||
                        enabledDomains.isNotEmpty() ||
                        disabledDomains.isNotEmpty() ||
                        signatures.isNotEmpty()
                    if (currentPkg != candidate || hasCollectedData) {
                        flushCurrent()
                    }
                    currentPkg = candidate
                    section = Section.NONE
                    sawUserSection = false
                    activeUserMatches = true
                    return@forEach
                }
            }

            if (currentPkg == null) return@forEach

            when {
                trimmed.startsWith("Signatures:") -> {
                    signatures = trimmed.removePrefix("Signatures:").trim()
                    section = Section.NONE
                }

                trimmed.startsWith("ID:") -> {
                    section = Section.NONE
                }

                trimmed.startsWith("Domain verification state:") -> {
                    section = Section.DOMAIN_VERIFICATION
                }

                trimmed.startsWith("Invalid autoVerify domains:") -> {
                    section = Section.INVALID_DOMAINS
                }

                trimmed.startsWith("URI relative filter groups:") -> {
                    section = Section.IGNORED_SECTION
                }

                trimmed.startsWith("User ") && trimmed.endsWith(":") -> {
                    val userId = trimmed.removePrefix("User ").removeSuffix(":").trim()
                    activeUserMatches = if (targetUserId != null) {
                        userId == targetUserId
                    } else {
                        !sawUserSection
                    }
                    sawUserSection = true
                    section = if (activeUserMatches) Section.USER_SECTION else Section.IGNORED_SECTION
                }

                trimmed.startsWith("Verification link handling allowed:") -> {
                    if (activeUserMatches) {
                        val value = trimmed.removePrefix("Verification link handling allowed:").trim()
                        linkHandlingAllowed = value.equals("true", ignoreCase = true)
                    }
                }

                trimmed.startsWith("Link handling:") -> {
                    if (activeUserMatches) {
                        val value = trimmed.removePrefix("Link handling:").trim()
                        linkHandlingAllowed = !value.equals("disabled", ignoreCase = true) &&
                            !value.equals("false", ignoreCase = true)
                    }
                }

                trimmed.startsWith("Selection state:") -> {
                    section = if (activeUserMatches) Section.USER_SECTION else Section.IGNORED_SECTION
                }

                trimmed == "Enabled:" || trimmed == "Selected:" -> {
                    section = if (activeUserMatches) Section.SELECTION_ENABLED else Section.IGNORED_SECTION
                }

                trimmed == "Disabled:" -> {
                    section = if (activeUserMatches) Section.SELECTION_DISABLED else Section.IGNORED_SECTION
                }

                trimmed.startsWith("Enabled:") || trimmed.startsWith("Selected:") -> {
                    if (activeUserMatches) {
                        val inline = trimmed.substringAfter(":").trim()
                        if (inline.isNotEmpty()) {
                            inline.split(',', ' ').map { it.trim() }
                                .filter { InputValidator.isValidDomain(it, allowWildcard = true) }
                                .forEach { enabledDomains.add(it) }
                        }
                        section = Section.SELECTION_ENABLED
                    } else {
                        section = Section.IGNORED_SECTION
                    }
                }

                trimmed.startsWith("Disabled:") -> {
                    if (activeUserMatches) {
                        val inline = trimmed.removePrefix("Disabled:").trim()
                        if (inline.isNotEmpty()) {
                            inline.split(',', ' ').map { it.trim() }
                                .filter { InputValidator.isValidDomain(it, allowWildcard = true) }
                                .forEach { disabledDomains.add(it) }
                        }
                        section = Section.SELECTION_DISABLED
                    } else {
                        section = Section.IGNORED_SECTION
                    }
                }

                else -> {
                    when (section) {
                        Section.DOMAIN_VERIFICATION -> {
                            val colonIdx = trimmed.lastIndexOf(':')
                            if (colonIdx > 0) {
                                val domain = trimmed.substring(0, colonIdx).trim()
                                val state = trimmed.substring(colonIdx + 1).trim()
                                if (InputValidator.isValidDomain(domain, allowWildcard = true) &&
                                    state.isNotEmpty()
                                ) {
                                    domainStates[domain] = state
                                }
                            }
                        }

                        Section.SELECTION_ENABLED -> {
                            if (activeUserMatches) {
                                trimmed.split(',', ' ')
                                    .map { it.trim() }
                                    .filter { InputValidator.isValidDomain(it, allowWildcard = true) }
                                    .forEach { enabledDomains.add(it) }
                            }
                        }

                        Section.SELECTION_DISABLED -> {
                            if (activeUserMatches) {
                                trimmed.split(',', ' ')
                                    .map { it.trim() }
                                    .filter { InputValidator.isValidDomain(it, allowWildcard = true) }
                                    .forEach { disabledDomains.add(it) }
                            }
                        }

                        Section.INVALID_DOMAINS,
                        Section.IGNORED_SECTION,
                        Section.USER_SECTION,
                        Section.NONE -> Unit
                    }
                }
            }
        }

        flushCurrent()
        return deduped.values.toList()
    }

    /**
     * Normalizes an `Authority: "<host>": -1 [WILD]` line from `dumpsys package`.
     * Android's `IntentFilter.AuthorityEntry` stores wildcard hosts (`*.example.com`)
     * as `.example.com` with a trailing `WILD` marker; restoring the leading `*` prevents
     * wildcard deep-link hosts from being dropped.
     */
    internal fun parseAuthorityHost(trimmedLine: String): String? {
        val afterPrefix = trimmedLine.removePrefix("Authority:").trim()
        val quoted = afterPrefix
            .substringAfter('"', "")
            .substringBefore('"', "")
            .trim()
        if (quoted.isEmpty()) return null
        val isWild = afterPrefix.endsWith("WILD") || quoted.startsWith(".")
        val normalized = when {
            quoted.startsWith("*.") -> quoted
            quoted.startsWith(".") -> "*$quoted"
            isWild -> "*.$quoted"
            else -> quoted
        }
        return normalized.takeIf { InputValidator.isValidDomain(it, allowWildcard = true) }
    }

    /**
     * Extracts web hosts (`http`/`https` schemes only) from `dumpsys package <pkg>`
     * by evaluating each Activity intent-filter block independently so custom URL
     * schemes (e.g. `myapp://host`) are excluded, while preserving Android 15+
     * `UriRelativeFilterGroups:` sub-link filters and `WILD` wildcard authorities.
     */
    fun extractWebHostsFromDumpsys(dumpsysOutput: String): List<String> {
        val hosts = linkedSetOf<String>()
        var inActivityTable = false
        var inWebSchemeBucket = false
        var webBucketIndent = -1
        var sawTableHeader = false
        var filterHasWebScheme = false
        val filterHosts = mutableListOf<String>()

        fun flushFilter() {
            if (filterHasWebScheme) {
                hosts.addAll(filterHosts)
            }
            filterHasWebScheme = false
            filterHosts.clear()
        }

        for (rawLine in dumpsysOutput.lineSequence()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) continue
            val indent = rawLine.indexOfFirst { !it.isWhitespace() }.let { if (it < 0) 0 else it }

            when {
                trimmed == "Activity Resolver Table:" -> {
                    flushFilter()
                    sawTableHeader = true
                    inActivityTable = true
                    inWebSchemeBucket = false
                    webBucketIndent = -1
                }

                trimmed == "Receiver Resolver Table:" ||
                    trimmed == "Service Resolver Table:" ||
                    trimmed == "Provider Resolver Table:" ||
                    trimmed == "Domain verification status:" ||
                    trimmed == "Registered ContentProviders:" -> {
                    flushFilter()
                    inActivityTable = false
                    inWebSchemeBucket = false
                    webBucketIndent = -1
                }

                trimmed == "http:" || trimmed == "https:" -> {
                    flushFilter()
                    if (!sawTableHeader || inActivityTable) {
                        inWebSchemeBucket = true
                        webBucketIndent = indent
                    }
                }

                trimmed == "Non-Data Actions:" ||
                    trimmed == "MIME Typed Actions:" ||
                    trimmed == "Full MIME Types:" ||
                    trimmed == "Base MIME Types:" ||
                    trimmed == "Wild MIME Types:" ||
                    trimmed == "Schemes:" -> {
                    flushFilter()
                    inWebSchemeBucket = false
                    webBucketIndent = -1
                }

                trimmed.contains(" filter ") && filterHeaderRegex.containsMatchIn(trimmed) -> {
                    flushFilter()
                }

                trimmed.startsWith("Scheme:") -> {
                    if (!sawTableHeader || inActivityTable) {
                        val scheme = trimmed.removePrefix("Scheme:").trim().trim('"')
                            .lowercase(Locale.ROOT)
                        if (scheme == "http" || scheme == "https") {
                            filterHasWebScheme = true
                        }
                    }
                }

                trimmed.startsWith("Authority:") -> {
                    if (!sawTableHeader || inActivityTable) {
                        val host = parseAuthorityHost(trimmed)
                        if (host != null) {
                            filterHosts.add(host)
                            if (inWebSchemeBucket) {
                                filterHasWebScheme = true
                            }
                        }
                    }
                }

                trimmed.contains("host=\"") && (!sawTableHeader || inActivityTable) -> {
                    hostExtractRegex.findAll(trimmed).forEach { match ->
                        val rawHost = match.groupValues[1].trim()
                        val normalized = if (rawHost.startsWith(".")) "*$rawHost" else rawHost
                        if (InputValidator.isValidDomain(normalized, allowWildcard = true)) {
                            filterHosts.add(normalized)
                            if (inWebSchemeBucket) {
                                filterHasWebScheme = true
                            }
                        }
                    }
                }

                // Only leave the http:/https: scheme bucket when a sibling or outer
                // scheme header appears at the same or shallower indentation — never
                // on deeper filter fields such as `UriRelativeFilterGroups:` or `Group:`.
                inWebSchemeBucket && trimmed.endsWith(":") && indent <= webBucketIndent -> {
                    flushFilter()
                    inWebSchemeBucket = false
                    webBucketIndent = -1
                }
            }
        }

        flushFilter()
        return hosts.sorted()
    }

    /**
     * Scans `dumpsys package resolvers` and returns every package in [targetPackages]
     * that declares at least one `http`/`https` Activity intent filter with a concrete
     * or wildcard host authority (excluding bare browser-only filters).
     */
    fun extractWebLinkPackagesFromResolvers(
        resolversOutput: String,
        targetPackages: Set<String>
    ): Map<String, List<String>> {
        if (targetPackages.isEmpty() || resolversOutput.isBlank()) return emptyMap()

        val result = linkedMapOf<String, LinkedHashSet<String>>()
        var inActivityTable = false
        var inWebSchemeBucket = false
        var webBucketIndent = -1
        var currentPkg: String? = null
        var filterHasWebScheme = false
        val filterHosts = mutableListOf<String>()

        fun flushFilter() {
            val pkg = currentPkg
            if (pkg != null && pkg in targetPackages && filterHasWebScheme && filterHosts.isNotEmpty()) {
                result.getOrPut(pkg) { linkedSetOf() }.addAll(filterHosts)
            }
            currentPkg = null
            filterHasWebScheme = false
            filterHosts.clear()
        }

        for (rawLine in resolversOutput.lineSequence()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) continue
            val indent = rawLine.indexOfFirst { !it.isWhitespace() }.let { if (it < 0) 0 else it }

            when {
                trimmed == "Activity Resolver Table:" -> {
                    flushFilter()
                    inActivityTable = true
                    inWebSchemeBucket = false
                    webBucketIndent = -1
                }

                trimmed == "Receiver Resolver Table:" ||
                    trimmed == "Service Resolver Table:" ||
                    trimmed == "Provider Resolver Table:" -> {
                    flushFilter()
                    inActivityTable = false
                    inWebSchemeBucket = false
                    webBucketIndent = -1
                }

                !inActivityTable -> Unit

                trimmed == "http:" || trimmed == "https:" -> {
                    flushFilter()
                    inWebSchemeBucket = true
                    webBucketIndent = indent
                }

                trimmed == "Non-Data Actions:" ||
                    trimmed == "MIME Typed Actions:" ||
                    trimmed == "Schemes:" ||
                    trimmed == "Full MIME Types:" -> {
                    flushFilter()
                    inWebSchemeBucket = false
                    webBucketIndent = -1
                }

                trimmed.contains(" filter ") -> {
                    flushFilter()
                    val match = filterHeaderRegex.find(trimmed)
                    currentPkg = match?.groupValues?.getOrNull(1)
                    if (inWebSchemeBucket) {
                        filterHasWebScheme = true
                    }
                }

                currentPkg != null && trimmed.startsWith("Scheme:") -> {
                    val scheme = trimmed.removePrefix("Scheme:").trim().trim('"')
                        .lowercase(Locale.ROOT)
                    if (scheme == "http" || scheme == "https") {
                        filterHasWebScheme = true
                    }
                }

                currentPkg != null && trimmed.startsWith("Authority:") -> {
                    val host = parseAuthorityHost(trimmed)
                    if (host != null) {
                        filterHosts.add(host)
                    }
                }

                inWebSchemeBucket && trimmed.endsWith(":") && indent <= webBucketIndent -> {
                    flushFilter()
                    inWebSchemeBucket = false
                    webBucketIndent = -1
                }
            }
        }

        flushFilter()
        return result.mapValues { (_, hosts) -> hosts.sorted() }
    }

    /**
     * Parses `pm resolve-activity --brief ...` and returns `package/activity` if found.
     */
    fun parseResolveActivityOutput(rawOutput: String): String? {
        return parseQueryActivitiesOutput(rawOutput).firstOrNull()
    }

    /**
     * Parses `pm query-activities --brief ...` or `pm resolve-activity --brief ...`
     * and returns all distinct `package/activity` component names in order.
     */
    fun parseQueryActivitiesOutput(rawOutput: String): List<String> {
        val components = linkedSetOf<String>()
        for (rawLine in rawOutput.lineSequence()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("No activity found", ignoreCase = true)) {
                continue
            }
            if (componentRegex.matches(trimmed)) {
                components.add(trimmed)
            }
        }
        return components.toList()
    }

    /**
     * Returns true when [urlHost] matches [declaredDomain] according to Android
     * `IntentFilter.AuthorityEntry` semantics (exact match or `*.parent` subdomain match).
     */
    fun hostMatchesDomain(urlHost: String, declaredDomain: String): Boolean {
        val host = urlHost.trim().lowercase(Locale.ROOT)
        val domain = declaredDomain.trim().lowercase(Locale.ROOT)
        if (host.isEmpty() || domain.isEmpty()) return false
        return if (domain.startsWith("*.")) {
            val suffix = domain.substring(1) // ".example.com"
            host.endsWith(suffix) && host.length > suffix.length
        } else {
            host == domain
        }
    }

    /**
     * Returns true when [urlHost] is a sibling/variant of [declaredDomain] (for example,
     * `www.example.com` vs `example.com` or `m.example.com` vs `example.com`) so diagnostics
     * can explain host-variant mismatches cleanly.
     */
    fun hostRelatedToDomain(urlHost: String, declaredDomain: String): Boolean {
        val host = urlHost.trim().lowercase(Locale.ROOT).removePrefix("www.")
        val domain = declaredDomain.trim().lowercase(Locale.ROOT)
            .removePrefix("*.")
            .removePrefix("www.")
        if (host.isEmpty() || domain.isEmpty()) return false
        return host == domain || host.endsWith(".$domain") || domain.endsWith(".$host")
    }

    /**
     * Returns true when a resolved component belongs to Android's system chooser /
     * intent resolver (AOSP, HONOR MagicOS `HwResolverActivity`, Huawei, ColorOS, etc.).
     */
    fun isSystemResolverComponent(packageName: String, activityName: String = ""): Boolean {
        val pkg = packageName.trim().lowercase(Locale.ROOT)
        if (pkg in systemResolverPackages) return true
        val simpleActivity = activityName.trim()
            .substringAfterLast('/')
            .substringAfterLast('.')
            .lowercase(Locale.ROOT)
        if (simpleActivity in systemResolverActivityNames) return true
        if (pkg.contains(".internal.app") &&
            (simpleActivity.contains("resolver") || simpleActivity.contains("chooser"))
        ) {
            return true
        }
        return false
    }

    /**
     * Classifies a matched URL handler into genuine web browser, generic catch-all URL
     * handler (download managers, containers, aggregators), or dedicated app for [urlHost].
     */
    fun classifyLinkHandler(
        packageName: String,
        urlHost: String,
        trueBrowserPackages: Set<String>,
        catchAllUrlPackages: Set<String>,
        knownApp: AppLinkInfo?
    ): LinkHandlerCategory {
        if (packageName in trueBrowserPackages) {
            return LinkHandlerCategory.BROWSER
        }
        val declaresHost = knownApp != null &&
            knownApp.domains.any { hostMatchesDomain(urlHost, it.domain) }
        if (declaresHost) {
            return LinkHandlerCategory.DEDICATED_APP
        }
        if (packageName in catchAllUrlPackages) {
            return LinkHandlerCategory.GENERIC_URL_HANDLER
        }
        return LinkHandlerCategory.DEDICATED_APP
    }

    /**
     * Enforces the App Detail screen's 3-state mutual exclusion between the Conflict
     * banner and the smart full-width `Force approve` button:
     * 1. Conflict exists -> `CONFLICT` only (hide `Force approve`).
     * 2. No conflict + stuck/unverified (`1024+`) / `denied` domain or rejected toggle -> `FORCE_APPROVE`.
     * 3. Clean & active -> `NONE` (hide both; manual fallback stays in `⋮` menu).
     */
    fun computeDetailPrimaryBannerState(
        app: AppLinkInfo,
        conflicts: List<DomainConflict>,
        hasDomainToggleRejection: Boolean = false
    ): DetailPrimaryBannerState {
        if (conflicts.isNotEmpty()) {
            return DetailPrimaryBannerState.CONFLICT
        }
        if (hasDomainToggleRejection || app.domains.any { it.needsForceApproval }) {
            return DetailPrimaryBannerState.FORCE_APPROVE
        }
        return DetailPrimaryBannerState.NONE
    }

    /**
     * Computes an actionable diagnosis explaining why Android routes a tested URL
     * to a browser, generic handler, or system chooser instead of a dedicated app.
     */
    fun diagnoseTestLink(
        urlHost: String,
        defaultHandler: ResolvedLinkHandler?,
        appHandlers: List<ResolvedLinkHandler>,
        knownApps: List<AppLinkInfo>
    ): TestLinkDiagnosis {
        if (defaultHandler != null &&
            defaultHandler.category == LinkHandlerCategory.DEDICATED_APP &&
            !defaultHandler.isSystemChooser
        ) {
            return TestLinkDiagnosis.DIRECT_TO_APP
        }

        val activeClaimants = knownApps.filter { app ->
            app.domains.any { entry ->
                hostMatchesDomain(urlHost, entry.domain) &&
                    ((app.linkHandlingAllowed && entry.isEffectivelyActive) || entry.hasGlobalVerificationClaim)
            }
        }
        if (activeClaimants.size >= 2) {
            return TestLinkDiagnosis.COMPETING_HANDLERS
        }

        if (defaultHandler?.isSystemChooser == true && appHandlers.size >= 2) {
            return TestLinkDiagnosis.COMPETING_HANDLERS
        }

        if (appHandlers.isEmpty()) {
            val hasRelatedApp = knownApps.any { app ->
                app.domains.any { hostRelatedToDomain(urlHost, it.domain) }
            }
            return if (hasRelatedApp) {
                TestLinkDiagnosis.HOST_VARIANT_MISSING
            } else {
                TestLinkDiagnosis.NO_MATCHING_APP
            }
        }

        if (appHandlers.any { it.isDomainActiveForHost } ||
            activeClaimants.any { it.linkHandlingAllowed }
        ) {
            return TestLinkDiagnosis.BROWSER_OVERRIDE
        }

        val allDisabled = appHandlers.all { it.linkHandlingAllowed == false }
        if (allDisabled) {
            return TestLinkDiagnosis.LINK_HANDLING_DISABLED
        }

        val hasExactHostEntry = appHandlers.any { it.matchedDomainEntry != null }
        if (!hasExactHostEntry) {
            val hasRelated = appHandlers.any { handler ->
                val app = knownApps.firstOrNull { it.packageName == handler.packageName }
                app != null && app.domains.any { hostRelatedToDomain(urlHost, it.domain) }
            }
            if (hasRelated) {
                return TestLinkDiagnosis.HOST_VARIANT_MISSING
            }
        }

        return TestLinkDiagnosis.DOMAIN_NOT_APPROVED
    }

    /**
     * Normalizes text for resilient search across English, Arabic, and Latin-diacritic
     * app labels, package names, and domains.
     */
    fun normalizeSearchText(raw: String): String {
        val stripped = invisibleCharsRegex.replace(raw, "")
            .replace('\u00A0', ' ')
            .trim()
        if (stripped.isEmpty()) return ""
        val decomposed = Normalizer.normalize(stripped, Normalizer.Form.NFKD)
        val noDiacritics = combiningMarksRegex.replace(decomposed, "")
        val folded = buildString(noDiacritics.length) {
            for (ch in noDiacritics) {
                when (ch) {
                    '\u0622', '\u0623', '\u0625', '\u0671' -> append('\u0627') // آ أ إ ٱ -> ا
                    '\u0649' -> append('\u064A') // ى -> ي
                    '\u0629' -> append('\u0647') // ة -> ه
                    else -> append(ch.lowercaseChar())
                }
            }
        }
        return whitespaceRunsRegex.replace(folded, " ").trim()
    }

    private fun extractSearchTokens(rawQuery: String): List<String> {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) return emptyList()
        // If the user pasted a full URL (e.g. https://x.com/user/status/123), search by its host.
        if (!trimmed.any { it.isWhitespace() } && (trimmed.contains("://") || trimmed.contains('/'))) {
            InputValidator.extractHostFromUrl(trimmed)?.let { host ->
                return listOf(normalizeSearchText(host)).filter { it.isNotEmpty() }
            }
        }
        val normalized = normalizeSearchText(trimmed)
        if (normalized.isEmpty()) return emptyList()
        return normalized.split(' ').filter { it.isNotEmpty() }
    }

    /**
     * Filters and sorts apps for the Home screen.
     *
     * When [rawQuery] is blank, strictly applies [selectedFilter] and priority sorting.
     * When [rawQuery] is non-blank, searches across **all** loaded apps so an active
     * filter chip (e.g. `My apps` or `Conflicts`) never silently hides a searched app,
     * ranking filter-matching and stronger label/package/domain matches first.
     */
    fun filterAndSortApps(
        apps: List<AppLinkInfo>,
        conflictsByPackage: Map<String, List<DomainConflict>>,
        selectedFilter: AppFilter,
        rawQuery: String
    ): List<AppLinkInfo> {
        fun matchesFilter(app: AppLinkInfo): Boolean = when (selectedFilter) {
            AppFilter.USER_APPS -> !app.isSystemApp
            AppFilter.ALL -> true
            AppFilter.UNVERIFIED -> app.hasAnyUnverified
            AppFilter.CONFLICTS -> conflictsByPackage.containsKey(app.packageName)
        }

        val tokens = extractSearchTokens(rawQuery)
        if (tokens.isEmpty()) {
            val filtered = apps.filter(::matchesFilter)
            return sortAppsByPriority(
                apps = filtered,
                conflictsByPackage = conflictsByPackage,
                prioritizeUserApps = selectedFilter == AppFilter.ALL
            )
        }

        val fullQuery = tokens.joinToString(" ")
        data class ScoredMatch(
            val app: AppLinkInfo,
            val matchTier: Int,
            val filterTier: Int,
            val priorityTier: Int
        )

        val scored = mutableListOf<ScoredMatch>()
        for (app in apps) {
            val normLabel = normalizeSearchText(app.appLabel)
            val normPkg = normalizeSearchText(app.packageName)
            val normDomains = app.domains.map { normalizeSearchText(it.domain) }

            val allTokensMatch = tokens.all { token ->
                normLabel.contains(token) ||
                    normPkg.contains(token) ||
                    normDomains.any { it.contains(token) }
            }
            if (!allTokensMatch) continue

            val matchTier = when {
                normLabel == fullQuery || normPkg == fullQuery -> 0
                normLabel.startsWith(fullQuery) || normDomains.any { it == fullQuery } -> 1
                normLabel.contains(fullQuery) || normDomains.any { it.contains(fullQuery) } -> 2
                else -> 3
            }
            val filterTier = if (matchesFilter(app)) 0 else 1
            val priorityTier = when {
                conflictsByPackage.containsKey(app.packageName) -> 0
                app.unverifiedCount > 0 -> 1
                else -> 2
            }
            scored.add(ScoredMatch(app, matchTier, filterTier, priorityTier))
        }

        return scored
            .sortedWith(
                compareBy<ScoredMatch> { it.matchTier }
                    .thenBy { it.filterTier }
                    .thenBy { if (it.app.isSystemApp) 1 else 0 }
                    .thenBy { it.priorityTier }
                    .thenBy { it.app.appLabel.lowercase(Locale.ROOT) }
                    .thenBy { it.app.packageName.lowercase(Locale.ROOT) }
            )
            .map { it.app }
    }

    /**
     * Matches installed user apps not yet in the App Links list using the same
     * Unicode/Arabic-aware search normalization.
     */
    fun filterUnlistedApps(
        installedUserApps: List<InstalledUserApp>,
        knownPackages: Set<String>,
        rawQuery: String,
        limit: Int = 20
    ): List<InstalledUserApp> {
        val tokens = extractSearchTokens(rawQuery)
        if (tokens.isEmpty()) return emptyList()
        if (tokens.size == 1 && tokens[0].length < 2) return emptyList()

        return installedUserApps
            .asSequence()
            .filter { app ->
                if (app.packageName in knownPackages) return@filter false
                val normLabel = normalizeSearchText(app.appLabel)
                val normPkg = normalizeSearchText(app.packageName)
                tokens.all { token -> normLabel.contains(token) || normPkg.contains(token) }
            }
            .take(limit)
            .toList()
    }

    /**
     * Computes domain ownership conflicts across all loaded apps.
     *
     * Note: An app still blocks competing apps on a domain when it holds a global
     * `verified` / `approved` / `system_configured` claim even if its per-user
     * `linkHandlingAllowed` toggle is currently `false` (confirmed on Android 12–17).
     */
    fun computeConflicts(apps: List<AppLinkInfo>): Map<String, List<DomainConflict>> {
        val domainOwners = HashMap<String, MutableList<AppLinkInfo>>()
        for (app in apps) {
            for (entry in app.domains) {
                val ownsDomain = (app.linkHandlingAllowed && entry.isEffectivelyActive) ||
                    entry.hasGlobalVerificationClaim
                if (ownsDomain) {
                    val key = entry.domain.lowercase(Locale.ROOT)
                    val owners = domainOwners.getOrPut(key) { mutableListOf() }
                    if (owners.none { it.packageName == app.packageName }) {
                        owners.add(app)
                    }
                }
            }
        }

        val conflictsByPkg = HashMap<String, MutableList<DomainConflict>>()
        for (app in apps) {
            val appConflicts = mutableListOf<DomainConflict>()
            for (entry in app.domains) {
                val owners = domainOwners[entry.domain.lowercase(Locale.ROOT)].orEmpty()
                for (owner in owners) {
                    if (owner.packageName != app.packageName) {
                        appConflicts.add(
                            DomainConflict(
                                domain = entry.domain,
                                competingPackage = owner.packageName,
                                competingLabel = owner.appLabel
                            )
                        )
                    }
                }
            }
            if (appConflicts.isNotEmpty()) {
                conflictsByPkg[app.packageName] = appConflicts
            }
        }
        return conflictsByPkg
    }

    /**
     * Returns every competing package (other than [targetPackage]) that holds any
     * active (`verified` / `approved` / `system_configured` / user-enabled) claim on
     * any concrete domain in [targetDomains] — even when the competing app currently
     * has `linkHandlingAllowed == false`.
     */
    fun findCompetingPackagesByDomain(
        targetPackage: String,
        targetDomains: List<String>,
        allApps: List<AppLinkInfo>
    ): Map<String, List<String>> {
        val wantedLower = targetDomains
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter { InputValidator.isValidDomain(it, allowWildcard = false) }
            .toSet()
        if (wantedLower.isEmpty()) return emptyMap()

        val result = linkedMapOf<String, List<String>>()
        for (other in allApps) {
            if (other.packageName == targetPackage) continue
            val contested = other.domains
                .asSequence()
                .filter { entry ->
                    entry.isEffectivelyActive &&
                        !entry.domain.startsWith("*") &&
                        entry.domain.lowercase(Locale.ROOT) in wantedLower
                }
                .map { it.domain.trim() }
                .filter { InputValidator.isValidDomain(it, allowWildcard = false) }
                .distinctBy { it.lowercase(Locale.ROOT) }
                .toList()
            if (contested.isNotEmpty()) {
                result[other.packageName] = contested
            }
        }
        return result
    }

    /**
     * Indexes every declared domain (lowercased) to all installed apps claiming it,
     * sorted with currently active/verified handlers first.
     */
    fun indexDomainClaims(apps: List<AppLinkInfo>): Map<String, List<DomainClaim>> {
        val grouped = HashMap<String, MutableList<DomainClaim>>()
        val seenPerDomain = HashMap<String, MutableSet<String>>()

        for (app in apps) {
            for (entry in app.domains) {
                val key = entry.domain.lowercase(Locale.ROOT)
                val seen = seenPerDomain.getOrPut(key) { HashSet() }
                if (!seen.add(app.packageName)) continue
                grouped.getOrPut(key) { mutableListOf() }.add(
                    DomainClaim(
                        domain = entry.domain,
                        packageName = app.packageName,
                        appLabel = app.appLabel,
                        isSystemApp = app.isSystemApp,
                        linkHandlingAllowed = app.linkHandlingAllowed,
                        entry = entry
                    )
                )
            }
        }

        val comparator = compareBy<DomainClaim> { claim ->
            when {
                claim.isHandlingDomain && claim.entry.isImmutableVerified -> 0
                claim.isHandlingDomain && claim.entry.isForceApproved -> 1
                claim.isHandlingDomain -> 2
                !claim.linkHandlingAllowed -> 3
                claim.entry.isNumericFailure -> 4
                else -> 5
            }
        }
            .thenBy { if (it.isSystemApp) 1 else 0 }
            .thenBy { it.appLabel.lowercase(Locale.ROOT) }
            .thenBy { it.packageName.lowercase(Locale.ROOT) }

        return grouped.mapValues { (_, list) -> list.sortedWith(comparator) }
    }

    /**
     * If a search query resembles a domain or URL, finds the best matching domain
     * claimed by 2 or more apps so the user can compare them directly.
     */
    fun findMatchedSharedDomain(
        rawQuery: String,
        claimsByDomain: Map<String, List<DomainClaim>>
    ): Pair<String, List<DomainClaim>>? {
        val trimmed = rawQuery.trim().lowercase(Locale.ROOT)
        if (trimmed.length < 4 || trimmed.any { it.isWhitespace() }) return null

        val host = trimmed
            .removePrefix("https://")
            .removePrefix("http://")
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
            .substringBefore(':')
            .trimEnd('.')

        if (host.length < 4 || !host.contains('.')) return null

        claimsByDomain[host]?.takeIf { it.size >= 2 }?.let { return host to it }
        claimsByDomain["www.$host"]?.takeIf { it.size >= 2 }?.let { return "www.$host" to it }

        val suffix = ".$host"
        return claimsByDomain.entries
            .asSequence()
            .filter { (domain, claims) -> claims.size >= 2 && domain.endsWith(suffix) }
            .sortedWith(compareByDescending<Map.Entry<String, List<DomainClaim>>> { it.value.size }.thenBy { it.key.length })
            .firstOrNull()
            ?.let { it.key to it.value }
    }

    /**
     * Smart Priority Sorting:
     * 1. Apps with active domain conflicts first.
     * 2. Apps with unverified (1024 / failure) domains next.
     * 3. User apps before system apps when [prioritizeUserApps] is enabled (e.g. `All` view).
     * 4. Alphabetically by display label, then package name.
     */
    fun sortAppsByPriority(
        apps: List<AppLinkInfo>,
        conflictsByPackage: Map<String, List<DomainConflict>>,
        prioritizeUserApps: Boolean
    ): List<AppLinkInfo> {
        return apps.sortedWith(
            compareBy<AppLinkInfo> { app ->
                when {
                    conflictsByPackage.containsKey(app.packageName) -> 0
                    app.unverifiedCount > 0 -> 1
                    else -> 2
                }
            }
                .thenBy { app -> if (prioritizeUserApps && app.isSystemApp) 1 else 0 }
                .thenBy { it.appLabel.lowercase(Locale.ROOT) }
                .thenBy { it.packageName.lowercase(Locale.ROOT) }
        )
    }
}
