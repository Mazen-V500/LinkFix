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

    val isNumericFailure: Boolean
        get() = verificationState.toIntOrNull()?.let { it >= 1024 } == true ||
            verificationState == "legacy_failure" ||
            verificationState == "none"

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
}

enum class AppFilter(@StringRes val labelRes: Int) {
    USER_APPS(R.string.filter_my_apps),
    ALL(R.string.filter_all),
    UNVERIFIED(R.string.filter_unverified),
    CONFLICTS(R.string.filter_conflicts)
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
    val isBrowser: Boolean = false,
    val linkHandlingAllowed: Boolean? = null,
    val matchedDomainEntry: DomainEntry? = null
) {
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
        get() = handlers.filter { !it.isBrowser && !it.isSystemChooser }

    val browserHandlers: List<ResolvedLinkHandler>
        get() = handlers.filter { it.isBrowser }
}

data class BackupImportSummary(
    val restoredCount: Int,
    val skippedNotInstalled: Int,
    val skippedInvalid: Int,
    val failedCount: Int
)
