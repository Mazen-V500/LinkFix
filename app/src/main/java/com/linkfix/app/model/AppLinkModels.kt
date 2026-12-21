/*
 * SPDX-FileCopyrightText: 2026 Mazen-V500 and LinkFix contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This file is part of LinkFix.
 * LinkFix is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 */

package com.linkfix.app.model

import androidx.annotation.StringRes
import com.linkfix.app.R

data class DomainEntry(
    val domain: String,
    val verificationState: String,
    val isUserEnabled: Boolean = false,
    val isUserDisabled: Boolean = false
) {
    /**
     * Only truly system-verified domains are immutable via user-selection switches.
     * Force-approved ("approved") domains remain toggleable/resettable by the user.
     */
    val isImmutableVerified: Boolean
        get() = verificationState == "verified" ||
            verificationState == "system_configured" ||
            verificationState == "legacy_always"

    val isForceApproved: Boolean
        get() = verificationState == "approved"

    /**
     * Global verification/approval states stored in `Domain verification state:` that
     * Android enforces across packages even when `linkHandlingAllowed == false`.
     */
    val hasGlobalVerificationClaim: Boolean
        get() = isImmutableVerified || isForceApproved

    val isDenied: Boolean
        get() = verificationState == "denied"

    val isNumericFailure: Boolean
        get() = verificationState.toIntOrNull()?.let { it >= 1024 } == true ||
            verificationState == "legacy_failure" ||
            verificationState == "none"

    /**
     * True when the domain is stuck in an unverified numeric failure (`1024+`),
     * `legacy_failure`, or `denied` (`3`) state that typically requires `Force approve`.
     */
    val needsForceApproval: Boolean
        get() = isDenied || (
            !isEffectivelyActive && (
                verificationState.toIntOrNull()?.let { it >= 1024 } == true ||
                    verificationState == "legacy_failure"
                )
            )

    val isActionableToggle: Boolean
        get() = !isImmutableVerified && !domain.startsWith("*")

    val isEffectivelyActive: Boolean
        get() = isImmutableVerified || isForceApproved || isUserEnabled
}

data class AppLinkInfo(
    val packageName: String,
    val appLabel: String,
    val isSystemApp: Boolean,
    val linkHandlingAllowed: Boolean,
    val domains: List<DomainEntry>,
    val signatures: String = ""
) {
    val activeDomainCount: Int
        get() = if (!linkHandlingAllowed) 0 else domains.count { it.isEffectivelyActive }

    val unverifiedCount: Int
        get() = domains.count { it.isNumericFailure && !it.isUserEnabled }

    val hasAnyUnverified: Boolean
        get() = domains.any { it.isNumericFailure }

    val actionableDomains: List<DomainEntry>
        get() = domains.filter { it.isActionableToggle }

    val areAllActionableDomainsEnabled: Boolean
        get() = linkHandlingAllowed &&
            actionableDomains.isNotEmpty() &&
            actionableDomains.all { it.isEffectivelyActive }
}

data class InstalledUserApp(
    val packageName: String,
    val appLabel: String
)

data class DomainConflict(
    val domain: String,
    val competingPackage: String,
    val competingLabel: String
)

data class DomainClaim(
    val domain: String,
    val packageName: String,
    val appLabel: String,
    val isSystemApp: Boolean,
    val linkHandlingAllowed: Boolean,
    val entry: DomainEntry
) {
    /** True when the app allows link handling and this domain is actively claimed on it. */
    val isHandlingDomain: Boolean
        get() = linkHandlingAllowed && entry.isEffectivelyActive

    /**
     * True when this app either handles the domain right now OR still holds a global
     * `verified`/`approved` claim that blocks other apps until demoted.
     */
    val holdsDomainClaim: Boolean
        get() = isHandlingDomain || entry.hasGlobalVerificationClaim
}

enum class AppFilter(@StringRes val labelRes: Int) {
    USER_APPS(R.string.filter_my_apps),
    ALL(R.string.filter_all),
    UNVERIFIED(R.string.filter_unverified),
    CONFLICTS(R.string.filter_conflicts)
}

enum class DetailPrimaryBannerState {
    CONFLICT,
    FORCE_APPROVE,
    NONE
}

enum class LinkHandlerCategory {
    DEDICATED_APP,
    BROWSER,
    GENERIC_URL_HANDLER
}

enum class TestLinkDiagnosis {
    DIRECT_TO_APP,
    NO_MATCHING_APP,
    LINK_HANDLING_DISABLED,
    DOMAIN_NOT_APPROVED,
    HOST_VARIANT_MISSING,
    COMPETING_HANDLERS,
    BROWSER_OVERRIDE
}

data class ResolvedLinkHandler(
    val packageName: String,
    val activityName: String,
    val appLabel: String,
    val isDefault: Boolean,
    val isSystemChooser: Boolean = false,
    val category: LinkHandlerCategory = LinkHandlerCategory.DEDICATED_APP,
    val linkHandlingAllowed: Boolean? = null,
    val matchedDomainEntry: DomainEntry? = null
) {
    val isBrowser: Boolean
        get() = category == LinkHandlerCategory.BROWSER

    val isGenericUrlHandler: Boolean
        get() = category == LinkHandlerCategory.GENERIC_URL_HANDLER

    val isDomainActiveForHost: Boolean
        get() = linkHandlingAllowed == true && matchedDomainEntry?.isEffectivelyActive == true
}

data class LinkTestResult(
    val normalizedUrl: String,
    val host: String,
    val resolvedComponentByPm: String?,
    val defaultHandler: ResolvedLinkHandler?,
    val handlers: List<ResolvedLinkHandler>,
    val diagnosis: TestLinkDiagnosis = TestLinkDiagnosis.DIRECT_TO_APP
) {
    val appHandlers: List<ResolvedLinkHandler>
        get() = handlers.filter {
            it.category == LinkHandlerCategory.DEDICATED_APP && !it.isSystemChooser
        }

    val browserHandlers: List<ResolvedLinkHandler>
        get() = handlers.filter { it.category == LinkHandlerCategory.BROWSER }

    val genericUrlHandlers: List<ResolvedLinkHandler>
        get() = handlers.filter { it.category == LinkHandlerCategory.GENERIC_URL_HANDLER }
}

data class BackupImportSummary(
    val restoredCount: Int,
    val skippedNotInstalled: Int,
    val skippedInvalid: Int,
    val failedCount: Int
)
