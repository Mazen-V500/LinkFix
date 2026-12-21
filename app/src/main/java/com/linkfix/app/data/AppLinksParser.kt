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

import com.linkfix.app.model.AppLinkInfo
import com.linkfix.app.model.DomainClaim
import com.linkfix.app.model.DomainConflict
import com.linkfix.app.model.DomainEntry
import com.linkfix.app.security.InputValidator
import java.util.Locale

data class ParsedPackageLinks(
    val packageName: String,
    val signatures: String,
    val linkHandlingAllowed: Boolean,
    val domains: List<DomainEntry>
)

/**
 * Pure Kotlin parser and graph/sorting utilities for Android App Links output
 * (`pm get-app-links`, `dumpsys package`, `pm resolve-activity`) across
 * Android 12–17 (including OEM skins such as HONOR MagicOS 10/11).
 */
object AppLinksParser {

    private val hostExtractRegex = Regex("""host="([^"]+)"""")
    private val filterHeaderRegex = Regex("""^[0-9a-fA-F]+\s+([a-zA-Z][a-zA-Z0-9_]*(?:\.[a-zA-Z0-9_]+)+)/""")
    private val componentRegex = Regex("""^([a-zA-Z][a-zA-Z0-9_]*(?:\.[a-zA-Z0-9_]+)+)/(\S+)$""")

    private enum class Section {
        NONE,
        DOMAIN_VERIFICATION,
        INVALID_DOMAINS,
        USER_SECTION,
        SELECTION_ENABLED,
        SELECTION_DISABLED,
        IGNORED_SECTION
    }

    fun parse(
        rawOutput: String,
        includeEmptyDomains: Boolean = false,
        defaultPackageName: String? = null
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
                    section = Section.USER_SECTION
                }

                trimmed.startsWith("Verification link handling allowed:") -> {
                    val value = trimmed.removePrefix("Verification link handling allowed:").trim()
                    linkHandlingAllowed = value.equals("true", ignoreCase = true)
                }

                trimmed.startsWith("Link handling:") -> {
                    val value = trimmed.removePrefix("Link handling:").trim()
                    linkHandlingAllowed = !value.equals("disabled", ignoreCase = true) &&
                        !value.equals("false", ignoreCase = true)
                }

                trimmed.startsWith("Selection state:") -> {
                    section = Section.USER_SECTION
                }

                trimmed == "Enabled:" || trimmed == "Selected:" -> {
                    section = Section.SELECTION_ENABLED
                }

                trimmed == "Disabled:" -> {
                    section = Section.SELECTION_DISABLED
                }

                trimmed.startsWith("Enabled:") || trimmed.startsWith("Selected:") -> {
                    val inline = trimmed.substringAfter(":").trim()
                    if (inline.isNotEmpty()) {
                        inline.split(',', ' ').map { it.trim() }
                            .filter { InputValidator.isValidDomain(it, allowWildcard = true) }
                            .forEach { enabledDomains.add(it) }
                    }
                    section = Section.SELECTION_ENABLED
                }

                trimmed.startsWith("Disabled:") -> {
                    val inline = trimmed.removePrefix("Disabled:").trim()
                    if (inline.isNotEmpty()) {
                        inline.split(',', ' ').map { it.trim() }
                            .filter { InputValidator.isValidDomain(it, allowWildcard = true) }
                            .forEach { disabledDomains.add(it) }
                    }
                    section = Section.SELECTION_DISABLED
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
                            trimmed.split(',', ' ')
                                .map { it.trim() }
                                .filter { InputValidator.isValidDomain(it, allowWildcard = true) }
                                .forEach { enabledDomains.add(it) }
                        }

                        Section.SELECTION_DISABLED -> {
                            trimmed.split(',', ' ')
                                .map { it.trim() }
                                .filter { InputValidator.isValidDomain(it, allowWildcard = true) }
                                .forEach { disabledDomains.add(it) }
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
     * Extracts web hosts (`http`/`https` schemes only) from `dumpsys package <pkg>`
     * by evaluating each Activity intent-filter block independently so custom URL
     * schemes (e.g. `myapp://host`) are excluded.
     */
    fun extractWebHostsFromDumpsys(dumpsysOutput: String): List<String> {
        val hosts = linkedSetOf<String>()
        var inActivityTable = false
        var inWebSchemeBucket = false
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

            when {
                trimmed == "Activity Resolver Table:" -> {
                    flushFilter()
                    sawTableHeader = true
                    inActivityTable = true
                    inWebSchemeBucket = false
                }

                trimmed == "Receiver Resolver Table:" ||
                    trimmed == "Service Resolver Table:" ||
                    trimmed == "Provider Resolver Table:" ||
                    trimmed == "Domain verification status:" ||
                    trimmed == "Registered ContentProviders:" -> {
                    flushFilter()
                    inActivityTable = false
                    inWebSchemeBucket = false
                }

                trimmed == "http:" || trimmed == "https:" -> {
                    flushFilter()
                    if (!sawTableHeader || inActivityTable) {
                        inWebSchemeBucket = true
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
                        val quoted = trimmed.removePrefix("Authority:").trim()
                            .substringAfter('"', "")
                            .substringBefore('"', "")
                            .trim()
                        if (InputValidator.isValidDomain(quoted, allowWildcard = true)) {
                            filterHosts.add(quoted)
                            if (inWebSchemeBucket) {
                                filterHasWebScheme = true
                            }
                        }
                    }
                }

                trimmed.contains("host=\"") && (!sawTableHeader || inActivityTable) -> {
                    hostExtractRegex.findAll(trimmed).forEach { match ->
                        val host = match.groupValues[1].trim()
                        if (InputValidator.isValidDomain(host, allowWildcard = true)) {
                            filterHosts.add(host)
                            if (inWebSchemeBucket) {
                                filterHasWebScheme = true
                            }
                        }
                    }
                }

                trimmed.endsWith(":") &&
                    !trimmed.startsWith("Path:") &&
                    !trimmed.startsWith("Action:") &&
                    !trimmed.startsWith("Category:") &&
                    !trimmed.startsWith("StaticType:") &&
                    !trimmed.startsWith("Type:") &&
                    !trimmed.startsWith("AutoVerify=") &&
                    !trimmed.startsWith("mPriority=") -> {
                    flushFilter()
                    inWebSchemeBucket = false
                }
            }
        }

        flushFilter()
        return hosts.sorted()
    }

    /**
     * Scans `dumpsys package resolvers` and returns every package in [targetPackages]
     * that declares at least one `http`/`https` Activity intent filter with a concrete
     * host authority (excluding bare wildcard browser-only filters).
     *
     * This lets LinkFix discover any installed user app with web links rather than
     * relying on hardcoded package-name keywords.
     */
    fun extractWebLinkPackagesFromResolvers(
        resolversOutput: String,
        targetPackages: Set<String>
    ): Map<String, List<String>> {
        if (targetPackages.isEmpty() || resolversOutput.isBlank()) return emptyMap()

        val result = linkedMapOf<String, LinkedHashSet<String>>()
        var inActivityTable = false
        var inWebSchemeBucket = false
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

            when {
                trimmed == "Activity Resolver Table:" -> {
                    flushFilter()
                    inActivityTable = true
                    inWebSchemeBucket = false
                }

                trimmed == "Receiver Resolver Table:" ||
                    trimmed == "Service Resolver Table:" ||
                    trimmed == "Provider Resolver Table:" -> {
                    flushFilter()
                    inActivityTable = false
                    inWebSchemeBucket = false
                }

                !inActivityTable -> Unit

                trimmed == "http:" || trimmed == "https:" -> {
                    flushFilter()
                    inWebSchemeBucket = true
                }

                trimmed == "Non-Data Actions:" ||
                    trimmed == "MIME Typed Actions:" ||
                    trimmed == "Schemes:" ||
                    trimmed == "Full MIME Types:" -> {
                    flushFilter()
                    inWebSchemeBucket = false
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
                    val quoted = trimmed.removePrefix("Authority:").trim()
                        .substringAfter('"', "")
                        .substringBefore('"', "")
                        .trim()
                    if (InputValidator.isValidDomain(quoted, allowWildcard = true)) {
                        filterHosts.add(quoted)
                    }
                }

                trimmed.endsWith(":") &&
                    !trimmed.startsWith("Action:") &&
                    !trimmed.startsWith("Category:") &&
                    !trimmed.startsWith("Path:") &&
                    !trimmed.startsWith("Type:") &&
                    !trimmed.startsWith("StaticType:") &&
                    !trimmed.startsWith("mPriority=") -> {
                    flushFilter()
                    inWebSchemeBucket = false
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
        for (rawLine in rawOutput.lineSequence()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("No activity found", ignoreCase = true)) {
                continue
            }
            if (componentRegex.matches(trimmed)) {
                return trimmed
            }
        }
        return null
    }

    fun computeConflicts(apps: List<AppLinkInfo>): Map<String, List<DomainConflict>> {
        val domainOwners = HashMap<String, MutableList<AppLinkInfo>>()
        for (app in apps) {
            if (!app.linkHandlingAllowed) continue
            for (entry in app.domains) {
                if (entry.isEffectivelyActive) {
                    domainOwners.getOrPut(entry.domain.lowercase(Locale.ROOT)) { mutableListOf() }
                        .add(app)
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
