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

import androidx.compose.ui.graphics.luminance
import com.linkfix.app.data.AppLinksParser
import com.linkfix.app.data.BackupCodec
import com.linkfix.app.model.AppFilter
import com.linkfix.app.model.AppLinkInfo
import com.linkfix.app.model.DetailPrimaryBannerState
import com.linkfix.app.model.DomainConflict
import com.linkfix.app.model.DomainEntry
import com.linkfix.app.model.InstalledUserApp
import com.linkfix.app.model.LinkHandlerCategory
import com.linkfix.app.model.LinkTestResult
import com.linkfix.app.model.ResolvedLinkHandler
import com.linkfix.app.model.TestLinkDiagnosis
import com.linkfix.app.security.InputValidator
import com.linkfix.app.shizuku.ShellResult
import com.linkfix.app.ui.components.resolveFullActivityClassName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CoreLogicTest {

    @Test
    fun packageValidation_rejectsFlagsAndInjection() {
        assertTrue(InputValidator.isValidPackageName("com.google.android.youtube"))
        assertTrue(InputValidator.isValidPackageName("app.revanced.android.youtube"))
        assertTrue(InputValidator.isValidPackageName("com.example.app_v2"))

        assertFalse(InputValidator.isValidPackageName("--all"))
        assertFalse(InputValidator.isValidPackageName("-f"))
        assertFalse(InputValidator.isValidPackageName("singleword"))
        assertFalse(InputValidator.isValidPackageName("com..example"))
        assertFalse(InputValidator.isValidPackageName(".com.example"))
        assertFalse(InputValidator.isValidPackageName("com.example;id"))
        assertFalse(InputValidator.isValidPackageName("com.example\nid"))
        assertFalse(InputValidator.isValidPackageName("com.example/act"))
    }

    @Test
    fun domainValidation_rejectsFlagsWildcardsAndSpecialTokens() {
        assertTrue(InputValidator.isValidDomain("youtu.be"))
        assertTrue(InputValidator.isValidDomain("www.youtube.com"))
        assertTrue(InputValidator.isValidDomain("sub-1.example.co.uk"))
        assertTrue(InputValidator.isValidDomain("*.reddit.com", allowWildcard = true))

        assertFalse(InputValidator.isValidDomain("*.reddit.com", allowWildcard = false))
        assertFalse(InputValidator.isValidDomain("all"))
        assertFalse(InputValidator.isValidDomain("--all"))
        assertFalse(InputValidator.isValidDomain("-bad.com"))
        assertFalse(InputValidator.isValidDomain("bad-.com"))
        assertFalse(InputValidator.isValidDomain("foo..bar.com"))
        assertFalse(InputValidator.isValidDomain("localhost"))
        assertFalse(InputValidator.isValidDomain("a.com;rm"))
    }

    @Test
    fun urlValidation_acceptsHttpHttpsAndRejectsDangerousSchemes() {
        assertEquals(
            "https://youtu.be/dQw4w9WgXcQ?t=42",
            InputValidator.normalizeAndValidateHttpUrl("https://youtu.be/dQw4w9WgXcQ?t=42")
        )
        assertEquals(
            "http://example.com/path",
            InputValidator.normalizeAndValidateHttpUrl("http://example.com/path")
        )
        assertEquals(
            "https://x.com/User_Name/status/1899123456789?s=46&t=AbCd_XyZ#top",
            InputValidator.normalizeAndValidateHttpUrl("HTTPS://X.COM/User_Name/status/1899123456789?s=46&t=AbCd_XyZ#top")
        )
        assertEquals(
            "https://x.com/User/status/123",
            InputValidator.normalizeAndValidateHttpUrl("X.COM/User/status/123")
        )
        assertEquals(
            "https://en.wikipedia.org/wiki/العربية",
            InputValidator.normalizeAndValidateHttpUrl("https://en.wikipedia.org/wiki/العربية")
        )
        assertEquals(
            "https://example.com:8443/Path?a=1|2",
            InputValidator.normalizeAndValidateHttpUrl("https://EXAMPLE.COM:8443/Path?a=1|2")
        )

        assertNull(InputValidator.normalizeAndValidateHttpUrl("file:///etc/passwd"))
        assertNull(InputValidator.normalizeAndValidateHttpUrl("content://settings/secure"))
        assertNull(InputValidator.normalizeAndValidateHttpUrl("javascript:alert(1)"))
        assertNull(InputValidator.normalizeAndValidateHttpUrl("intent://foo#Intent;end"))
        assertNull(InputValidator.normalizeAndValidateHttpUrl("https://evil.com/a b"))
        assertNull(InputValidator.normalizeAndValidateHttpUrl("https://x.com@evil.com/status/1"))
        assertNull(InputValidator.normalizeAndValidateHttpUrl("http:example.com/path"))
        assertNull(InputValidator.normalizeAndValidateHttpUrl("https://example.com:99999/path"))
        assertNull(InputValidator.normalizeAndValidateHttpUrl("--flag"))
    }

    @Test
    fun commandAllowlist_permitsOnlyExpectedArgvCommands() {
        assertTrue(InputValidator.isAllowedCommand(arrayOf("pm", "get-app-links", "--user", "0")))
        assertTrue(
            InputValidator.isAllowedCommand(
                arrayOf("pm", "get-app-links", "--user", "0", "com.example.app")
            )
        )
        assertTrue(
            InputValidator.isAllowedCommand(
                arrayOf("pm", "set-app-links-allowed", "--user", "0", "--package", "com.example.app", "true")
            )
        )
        assertTrue(
            InputValidator.isAllowedCommand(
                arrayOf("pm", "set-app-links", "--package", "com.example.app", "2", "all")
            )
        )
        assertTrue(
            InputValidator.isAllowedCommand(
                arrayOf(
                    "pm", "set-app-links-user-selection", "--user", "0",
                    "--package", "com.example.app", "true", "youtu.be"
                )
            )
        )
        assertTrue(InputValidator.isAllowedCommand(arrayOf("pm", "reset-app-links", "com.example.app")))
        assertTrue(InputValidator.isAllowedCommand(arrayOf("dumpsys", "package", "resolvers")))
        assertTrue(InputValidator.isAllowedCommand(arrayOf("dumpsys", "package", "com.example.app")))

        // Reject shell wrappers, arbitrary pm commands, and flag injection
        assertFalse(InputValidator.isAllowedCommand(arrayOf("sh", "-c", "pm get-app-links --user 0")))
        assertFalse(InputValidator.isAllowedCommand(arrayOf("pm", "uninstall", "com.example.app")))
        assertFalse(InputValidator.isAllowedCommand(arrayOf("pm", "reset-app-links", "--all")))
        assertFalse(InputValidator.isAllowedCommand(arrayOf("pm", "set-app-links", "--package", "com.example.app", "9", "all")))
        assertFalse(
            InputValidator.isAllowedCommand(
                arrayOf(
                    "pm", "set-app-links-user-selection", "--user", "0",
                    "--package", "com.example.app", "true", "all"
                )
            )
        )
        assertFalse(InputValidator.isAllowedCommand(arrayOf("dumpsys", "activity")))
        assertFalse(InputValidator.isAllowedCommand(arrayOf("dumpsys", "package", "--all")))
    }

    @Test
    fun parser_handlesMultiPackageAndHeaderlessSinglePackage() {
        val bulk = """
            com.google.android.youtube:
              ID: 1234
              Signatures: [AA:BB]
              Domain verification state:
                youtu.be: verified
                www.youtube.com: verified
              User 0:
                Verification link handling allowed: true
                Selection state:
                  Disabled:
                    m.youtube.com
            app.revanced.android.youtube:
              ID: 5678
              Domain verification state:
                youtu.be: 1024
                *.youtube.com: 1024
              User 0:
                Verification link handling allowed: true
                Selection state:
                  Enabled:
                    youtu.be
        """.trimIndent()

        val parsed = AppLinksParser.parse(bulk)
        assertEquals(2, parsed.size)
        assertEquals("com.google.android.youtube", parsed[0].packageName)
        assertEquals(3, parsed[0].domains.size)
        assertTrue(parsed[1].domains.first { it.domain == "youtu.be" }.isUserEnabled)

        // Headerless single-package output (MagicOS / Android 17)
        val headerless = """
            User 0:
              Verification link handling allowed: false
              Selection state:
                Enabled:
                  example.org
        """.trimIndent()
        val single = AppLinksParser.parse(headerless, includeEmptyDomains = true, defaultPackageName = "com.custom.app")
        assertEquals(1, single.size)
        assertFalse(single[0].linkHandlingAllowed)
        assertEquals(listOf("example.org"), single[0].domains.map { it.domain })
    }

    @Test
    fun parser_extractsOnlyWebHostsFromDumpsysAndResolvers() {
        val dumpsys = """
            Activity Resolver Table:
              Schemes:
                myapp:
                  1111 com.custom.app/.Deep filter 2222
                    Scheme: "myapp"
                    Authority: "internal.only": -1
                https:
                  3333 com.custom.app/.Web filter 4444
                    Scheme: "https"
                    Authority: "open.custom.app": -1
                    Authority: "*.cdn.custom.app": -1
                https:
                  5555 com.browser.app/.Main filter 6666
                    Scheme: "https"
            Receiver Resolver Table:
              Schemes:
                https:
                  7777 com.custom.app/.Recv filter 8888
                    Scheme: "https"
                    Authority: "receiver.ignored.com": -1
        """.trimIndent()

        val hosts = AppLinksParser.extractWebHostsFromDumpsys(dumpsys)
        assertEquals(listOf("*.cdn.custom.app", "open.custom.app"), hosts)

        val discovered = AppLinksParser.extractWebLinkPackagesFromResolvers(
            dumpsys,
            setOf("com.custom.app", "com.browser.app")
        )
        assertEquals(setOf("com.custom.app"), discovered.keys)
    }

    @Test
    fun conflictsAndSmartSorting_prioritizeConflictsThenUnverifiedThenUserThenAlpha() {
        val official = AppLinkInfo(
            packageName = "com.google.android.youtube",
            appLabel = "YouTube",
            isSystemApp = true,
            linkHandlingAllowed = true,
            domains = listOf(DomainEntry("youtu.be", "verified"))
        )
        val patched = AppLinkInfo(
            packageName = "app.revanced.android.youtube",
            appLabel = "YouTube ReVanced",
            isSystemApp = false,
            linkHandlingAllowed = true,
            domains = listOf(DomainEntry("youtu.be", "1024"))
        )
        val unverifiedUser = AppLinkInfo(
            packageName = "com.zeta.unverified",
            appLabel = "Zeta",
            isSystemApp = false,
            linkHandlingAllowed = true,
            domains = listOf(DomainEntry("zeta.example", "1024"))
        )
        val okUserA = AppLinkInfo(
            packageName = "com.alpha.ok",
            appLabel = "Alpha",
            isSystemApp = false,
            linkHandlingAllowed = true,
            domains = listOf(DomainEntry("alpha.example", "verified"))
        )
        val okSysA = AppLinkInfo(
            packageName = "com.android.aaa",
            appLabel = "AAA System",
            isSystemApp = true,
            linkHandlingAllowed = true,
            domains = listOf(DomainEntry("sys.example", "verified"))
        )

        val all = listOf(okSysA, okUserA, unverifiedUser, official, patched)
        val conflicts = AppLinksParser.computeConflicts(all)
        assertTrue(conflicts.containsKey("app.revanced.android.youtube"))
        assertFalse(conflicts.containsKey("com.google.android.youtube"))

        val sorted = AppLinksParser.sortAppsByPriority(all, conflicts, prioritizeUserApps = true)
        assertEquals(
            listOf(
                "app.revanced.android.youtube", // conflict
                "com.zeta.unverified",          // unverified (1024)
                "com.alpha.ok",                 // user app alphabetically
                "com.android.aaa",              // system app alphabetically
                "com.google.android.youtube"
            ),
            sorted.map { it.packageName }
        )
    }

    @Test
    fun backupCodec_roundTripsAndFiltersInvalidEntries() {
        val apps = listOf(
            AppLinkInfo(
                packageName = "app.revanced.android.youtube",
                appLabel = "YouTube ReVanced",
                isSystemApp = false,
                linkHandlingAllowed = true,
                domains = listOf(
                    DomainEntry("youtu.be", "approved", isUserEnabled = true),
                    DomainEntry("*.youtube.com", "1024", isUserEnabled = true),
                    DomainEntry("m.youtube.com", "1024", isUserDisabled = true)
                )
            ),
            AppLinkInfo(
                packageName = "com.android.untouched",
                appLabel = "Untouched System",
                isSystemApp = true,
                linkHandlingAllowed = true,
                domains = listOf(DomainEntry("untouched.example", "verified"))
            )
        )

        val json = BackupCodec.encode(apps, appVersion = "1.1.0", exportedAtIso = "2026-12-16T00:00:00Z")
        val decoded = BackupCodec.decode(json).getOrThrow()
        assertEquals(1, decoded.entries.size)
        val entry = decoded.entries.single()
        assertEquals("app.revanced.android.youtube", entry.packageName)
        assertTrue(entry.forceApproved)
        assertEquals(listOf("youtu.be"), entry.enabledDomains) // wildcard filtered out
        assertEquals(listOf("m.youtube.com"), entry.disabledDomains)

        val badJson = """
            {
              "format": "linkfix-backup",
              "schemaVersion": 1,
              "packages": [
                {"packageName": "--all", "linkHandlingAllowed": true, "enabledDomains": ["youtu.be"]},
                {"packageName": "com.valid.app", "linkHandlingAllowed": false, "enabledDomains": ["all", "--bad", "ok.example"]}
              ]
            }
        """.trimIndent()
        val parsedBad = BackupCodec.decode(badJson).getOrThrow()
        assertEquals(1, parsedBad.invalidEntryCount)
        assertEquals(1, parsedBad.entries.size)
        assertEquals(listOf("ok.example"), parsedBad.entries[0].enabledDomains)

        assertTrue(BackupCodec.decode("""{"format":"wrong","schemaVersion":1,"packages":[]}""").isFailure)
        assertTrue(BackupCodec.decode("""{"format":"linkfix-backup","schemaVersion":99,"packages":[]}""").isFailure)
        assertNotNull(AppLinksParser.parseResolveActivityOutput("priority=0\ncom.google.android.youtube/.WatchActivity\n"))
        assertNull(AppLinksParser.parseResolveActivityOutput("No activity found\n"))
    }

    @Test
    fun indexDomainClaims_groupsCaseInsensitivelyAndSortsActiveFirst() {
        val verified = AppLinkInfo(
            packageName = "com.google.android.youtube",
            appLabel = "YouTube",
            isSystemApp = true,
            linkHandlingAllowed = true,
            domains = listOf(DomainEntry("Youtu.Be", "verified"))
        )
        val approved = AppLinkInfo(
            packageName = "app.revanced.android.youtube",
            appLabel = "ReVanced",
            isSystemApp = false,
            linkHandlingAllowed = true,
            domains = listOf(
                DomainEntry("youtu.be", "approved"),
                DomainEntry("YOUTU.BE", "approved") // duplicate entry in same package ignored
            )
        )
        val userEnabled = AppLinkInfo(
            packageName = "org.newpipe.app",
            appLabel = "NewPipe",
            isSystemApp = false,
            linkHandlingAllowed = true,
            domains = listOf(DomainEntry("youtu.be", "1024", isUserEnabled = true))
        )
        val linksOff = AppLinkInfo(
            packageName = "com.grayjay.app",
            appLabel = "Grayjay",
            isSystemApp = false,
            linkHandlingAllowed = false,
            domains = listOf(DomainEntry("youtu.be", "verified"))
        )
        val unverified = AppLinkInfo(
            packageName = "com.unverified.app",
            appLabel = "UnverifiedApp",
            isSystemApp = false,
            linkHandlingAllowed = true,
            domains = listOf(DomainEntry("youtu.be", "1024"))
        )
        val disabled = AppLinkInfo(
            packageName = "com.disabled.app",
            appLabel = "DisabledApp",
            isSystemApp = false,
            linkHandlingAllowed = true,
            domains = listOf(DomainEntry("youtu.be", "denied", isUserDisabled = true))
        )

        val index = AppLinksParser.indexDomainClaims(
            listOf(disabled, unverified, linksOff, userEnabled, approved, verified)
        )
        val claims = index["youtu.be"]
        assertNotNull(claims)
        assertEquals(6, claims!!.size)
        assertEquals(
            listOf(
                "com.google.android.youtube",
                "app.revanced.android.youtube",
                "org.newpipe.app",
                "com.grayjay.app",
                "com.unverified.app",
                "com.disabled.app"
            ),
            claims.map { it.packageName }
        )
        assertTrue(claims[0].isHandlingDomain)
        assertFalse(claims[3].isHandlingDomain)
    }

    @Test
    fun findMatchedSharedDomain_matchesExactUrlWwwAndSubdomain() {
        val appA = AppLinkInfo(
            packageName = "com.a.app",
            appLabel = "App A",
            isSystemApp = false,
            linkHandlingAllowed = true,
            domains = listOf(
                DomainEntry("youtu.be", "verified"),
                DomainEntry("www.youtube.com", "verified"),
                DomainEntry("onlyone.example", "verified")
            )
        )
        val appB = AppLinkInfo(
            packageName = "com.b.app",
            appLabel = "App B",
            isSystemApp = false,
            linkHandlingAllowed = true,
            domains = listOf(
                DomainEntry("youtu.be", "1024"),
                DomainEntry("www.youtube.com", "1024"),
                DomainEntry("m.youtube.com", "1024")
            )
        )
        val index = AppLinksParser.indexDomainClaims(listOf(appA, appB))

        assertEquals("youtu.be", AppLinksParser.findMatchedSharedDomain("youtu.be", index)?.first)
        assertEquals("youtu.be", AppLinksParser.findMatchedSharedDomain("https://youtu.be/abc?t=5", index)?.first)
        assertEquals("www.youtube.com", AppLinksParser.findMatchedSharedDomain("youtube.com", index)?.first)
        assertNull(AppLinksParser.findMatchedSharedDomain("onlyone.example", index))
        assertNull(AppLinksParser.findMatchedSharedDomain("yt", index))
        assertNull(AppLinksParser.findMatchedSharedDomain("two words", index))
    }

    @Test
    fun preferencesParsing_handlesUnknownAndRegionalLanguageTags() {
        assertEquals(com.linkfix.app.data.ThemeMode.SYSTEM, com.linkfix.app.data.ThemeMode.fromStorageKey(null))
        assertEquals(com.linkfix.app.data.ThemeMode.SYSTEM, com.linkfix.app.data.ThemeMode.fromStorageKey("invalid"))
        assertEquals(com.linkfix.app.data.ThemeMode.LIGHT, com.linkfix.app.data.ThemeMode.fromStorageKey("LIGHT"))
        assertEquals(com.linkfix.app.data.ThemeMode.DARK, com.linkfix.app.data.ThemeMode.fromStorageKey("dark"))

        assertEquals(com.linkfix.app.data.AppLanguage.SYSTEM, com.linkfix.app.data.AppLanguage.fromLanguageTags(""))
        assertEquals(com.linkfix.app.data.AppLanguage.SYSTEM, com.linkfix.app.data.AppLanguage.fromLanguageTags(null))
        assertEquals(com.linkfix.app.data.AppLanguage.AR, com.linkfix.app.data.AppLanguage.fromLanguageTags("ar-SA,en-US"))
        assertEquals(com.linkfix.app.data.AppLanguage.ZH_CN, com.linkfix.app.data.AppLanguage.fromLanguageTags("zh-Hans-CN"))
        assertEquals(com.linkfix.app.data.AppLanguage.PT, com.linkfix.app.data.AppLanguage.fromLanguageTags("pt-BR"))
        assertEquals(com.linkfix.app.data.AppLanguage.SYSTEM, com.linkfix.app.data.AppLanguage.fromLanguageTags("ja-JP"))
        assertFalse(com.linkfix.app.data.UserPreferences().shellLogsEnabled)
    }

    @Test
    fun windowWidthClass_mapsBreakpointsAndPadding() {
        assertEquals(com.linkfix.app.ui.theme.WindowWidthClass.COMPACT, com.linkfix.app.ui.theme.WindowWidthClass.fromWidthDp(0))
        assertEquals(com.linkfix.app.ui.theme.WindowWidthClass.COMPACT, com.linkfix.app.ui.theme.WindowWidthClass.fromWidthDp(360))
        assertEquals(com.linkfix.app.ui.theme.WindowWidthClass.COMPACT, com.linkfix.app.ui.theme.WindowWidthClass.fromWidthDp(599))
        assertEquals(com.linkfix.app.ui.theme.WindowWidthClass.MEDIUM, com.linkfix.app.ui.theme.WindowWidthClass.fromWidthDp(600))
        assertEquals(com.linkfix.app.ui.theme.WindowWidthClass.MEDIUM, com.linkfix.app.ui.theme.WindowWidthClass.fromWidthDp(720))
        assertEquals(com.linkfix.app.ui.theme.WindowWidthClass.MEDIUM, com.linkfix.app.ui.theme.WindowWidthClass.fromWidthDp(839))
        assertEquals(com.linkfix.app.ui.theme.WindowWidthClass.EXPANDED, com.linkfix.app.ui.theme.WindowWidthClass.fromWidthDp(840))
        assertEquals(com.linkfix.app.ui.theme.WindowWidthClass.EXPANDED, com.linkfix.app.ui.theme.WindowWidthClass.fromWidthDp(1280))
        assertEquals(16f, com.linkfix.app.ui.theme.WindowWidthClass.COMPACT.horizontalPadding.value, 0f)
        assertEquals(24f, com.linkfix.app.ui.theme.WindowWidthClass.MEDIUM.horizontalPadding.value, 0f)
        assertEquals(24f, com.linkfix.app.ui.theme.WindowWidthClass.EXPANDED.horizontalPadding.value, 0f)
    }

    @Test
    fun neutralExampleUrls_areNonEmptyAndExcludeYoutube() {
        val urls = com.linkfix.app.ui.components.NEUTRAL_EXAMPLE_URLS
        assertTrue(urls.size >= 4)
        assertTrue(urls.all { it.startsWith("https://") })
        assertTrue(urls.none { it.contains("youtu", ignoreCase = true) })
    }

    @Test
    fun commandAllowlist_rejectsUnusedQueryIntentActivities() {
        assertTrue(
            InputValidator.isAllowedCommand(
                arrayOf(
                    "pm", "resolve-activity", "--brief", "--user", "0",
                    "-a", "android.intent.action.VIEW",
                    "-c", "android.intent.category.BROWSABLE",
                    "-d", "https://example.com"
                )
            )
        )
        assertFalse(
            InputValidator.isAllowedCommand(
                arrayOf(
                    "pm", "query-intent-activities", "--brief", "--user", "0",
                    "-a", "android.intent.action.VIEW",
                    "-c", "android.intent.category.BROWSABLE",
                    "-d", "https://example.com"
                )
            )
        )
    }

    @Test
    fun backupCodec_capsMetadataStrings() {
        val longStr = "x".repeat(200)
        val json = """{"format":"linkfix-backup","schemaVersion":1,"appVersion":"$longStr","exportedAt":"$longStr","packages":[]}"""
        val decoded = BackupCodec.decode(json).getOrThrow()
        assertEquals(64, decoded.appVersion.length)
        assertEquals(64, decoded.exportedAt.length)
    }

    @Test
    fun adaptiveLayoutInfo_respectsBothWidthAndHeight() {
        val portraitPhone = com.linkfix.app.ui.theme.AdaptiveLayoutInfo.from(412, 915)
        assertEquals(com.linkfix.app.ui.theme.WindowWidthClass.COMPACT, portraitPhone.widthClass)
        assertFalse(portraitPhone.isCompactHeight)
        assertFalse(portraitPhone.canUseTwoPane)
        assertFalse(portraitPhone.shouldUseTwoColumnGrid(380))

        // Wide phone in landscape: compact height disables two-pane and 2-column grid
        val landscapePhone = com.linkfix.app.ui.theme.AdaptiveLayoutInfo.from(915, 412)
        assertTrue(landscapePhone.isCompactHeight)
        assertFalse(landscapePhone.canUseTwoPane)
        assertFalse(landscapePhone.shouldUseTwoColumnGrid(867))
        assertEquals(720f, landscapePhone.singlePaneListMaxWidth.value, 0f)

        // Square / unfolded foldable: centered 640 dp single-column, no squished grid
        val squareFoldable = com.linkfix.app.ui.theme.AdaptiveLayoutInfo.from(720, 720)
        assertFalse(squareFoldable.isCompactHeight)
        assertFalse(squareFoldable.canUseTwoPane)
        assertEquals(640f, squareFoldable.singlePaneListMaxWidth.value, 0f)
        assertFalse(squareFoldable.shouldUseTwoColumnGrid(672))

        // Short wide viewport just below two-pane height threshold (840x490)
        val shortWide = com.linkfix.app.ui.theme.AdaptiveLayoutInfo.from(840, 490)
        assertFalse(shortWide.isCompactHeight)
        assertFalse(shortWide.canUseTwoPane)
        assertFalse(shortWide.shouldUseTwoColumnGrid(759))
        assertTrue(shortWide.shouldUseTwoColumnGrid(760))

        // Spacious tablet / large unfolded foldable enables two-pane
        val tablet = com.linkfix.app.ui.theme.AdaptiveLayoutInfo.from(840, 500)
        assertFalse(tablet.isCompactHeight)
        assertTrue(tablet.canUseTwoPane)
        assertEquals(360f, com.linkfix.app.ui.theme.AdaptiveLayoutInfo.MIN_LIST_PANE_WIDTH.value, 0f)
        assertEquals(560f, com.linkfix.app.ui.theme.AdaptiveLayoutInfo.MAX_SHEET_WIDTH.value, 0f)
    }

    private fun contrastRatio(
        fg: androidx.compose.ui.graphics.Color,
        bg: androidx.compose.ui.graphics.Color
    ): Double {
        val l1 = kotlin.math.max(fg.luminance(), bg.luminance()).toDouble()
        val l2 = kotlin.math.min(fg.luminance(), bg.luminance()).toDouble()
        return (l1 + 0.05) / (l2 + 0.05)
    }

    @Test
    fun fallbackThemes_meetWcagAaContrast() {
        val schemes = listOf(
            com.linkfix.app.ui.theme.FallbackLightColors,
            com.linkfix.app.ui.theme.FallbackDarkColors
        )
        for (scheme in schemes) {
            assertTrue(contrastRatio(scheme.onPrimary, scheme.primary) >= 4.5)
            assertTrue(contrastRatio(scheme.onPrimaryContainer, scheme.primaryContainer) >= 4.5)
            assertTrue(contrastRatio(scheme.onSecondary, scheme.secondary) >= 4.5)
            assertTrue(contrastRatio(scheme.onSecondaryContainer, scheme.secondaryContainer) >= 4.5)
            assertTrue(contrastRatio(scheme.onTertiary, scheme.tertiary) >= 4.5)
            assertTrue(contrastRatio(scheme.onTertiaryContainer, scheme.tertiaryContainer) >= 4.5)
            assertTrue(contrastRatio(scheme.tertiary, scheme.surface) >= 4.5)
            assertTrue(contrastRatio(scheme.onError, scheme.error) >= 4.5)
            assertTrue(contrastRatio(scheme.onErrorContainer, scheme.errorContainer) >= 4.5)
            assertTrue(contrastRatio(scheme.onSurface, scheme.surfaceContainerHigh) >= 4.5)
            assertTrue(contrastRatio(scheme.onSurfaceVariant, scheme.surfaceContainerHigh) >= 4.5)
            assertTrue(contrastRatio(scheme.onSurfaceVariant, scheme.surfaceContainerHighest) >= 4.5)
        }
    }

    @Test
    fun parser_handlesMultiDomainLinesInSelectionSections() {
        val output = """
            com.twitter.android:
              Domain verification state:
                twitter.com: 1024
              User 0:
                Verification link handling allowed: true
                Selection state:
                  Enabled:
                    x.com mobile.x.com, t.co
                  Disabled:
                    abs.twimg.com, video.twimg.com
        """.trimIndent()
        val parsed = AppLinksParser.parse(output).single()
        val byDomain = parsed.domains.associateBy { it.domain }
        assertTrue(byDomain["x.com"]?.isUserEnabled == true)
        assertTrue(byDomain["mobile.x.com"]?.isUserEnabled == true)
        assertTrue(byDomain["t.co"]?.isUserEnabled == true)
        assertTrue(byDomain["abs.twimg.com"]?.isUserDisabled == true)
        assertTrue(byDomain["video.twimg.com"]?.isUserDisabled == true)
    }

    @Test
    fun menuScrubState_managesTapAndDragLifecycle() {
        val state = com.linkfix.app.ui.components.MenuScrubState()
        assertFalse(state.expanded)
        assertFalse(state.isDragScrubbing)
        assertFalse(state.popupFocusable)
        assertNull(state.hoveredItemId)

        state.openByTap()
        assertTrue(state.expanded)
        assertFalse(state.isDragScrubbing)
        assertTrue(state.popupFocusable)

        state.toggleByTap()
        assertFalse(state.expanded)
        assertFalse(state.popupFocusable)

        state.startDragScrub()
        assertTrue(state.expanded)
        assertTrue(state.isDragScrubbing)
        assertFalse(state.popupFocusable)

        state.cancelDragScrub()
        assertFalse(state.expanded)
        assertFalse(state.isDragScrubbing)
        assertNull(state.hoveredItemId)
    }

    @Test
    fun search_crossesActiveFiltersAndHandlesUnicodeArabicWhitespaceAndUrls() {
        val systemYt = AppLinkInfo(
            packageName = "com.google.android.youtube",
            appLabel = "YouTube",
            isSystemApp = true,
            linkHandlingAllowed = true,
            domains = listOf(DomainEntry("youtu.be", "verified"))
        )
        val userX = AppLinkInfo(
            packageName = "com.twitter.android",
            appLabel = "X",
            isSystemApp = false,
            linkHandlingAllowed = true,
            domains = listOf(
                DomainEntry("x.com", "1024"),
                DomainEntry("twitter.com", "1024")
            )
        )
        val arabicApp = AppLinkInfo(
            packageName = "com.example.arabic",
            appLabel = "أحمد للمقهى والمكتبة",
            isSystemApp = false,
            linkHandlingAllowed = true,
            domains = listOf(DomainEntry("arabic.example", "verified"))
        )
        val frenchApp = AppLinkInfo(
            packageName = "com.example.cafe",
            appLabel = "Café Express",
            isSystemApp = false,
            linkHandlingAllowed = true,
            domains = listOf(DomainEntry("cafe.example", "verified"))
        )

        val apps = listOf(systemYt, userX, arabicApp, frenchApp)
        val conflicts = AppLinksParser.computeConflicts(apps)

        // Blank query respects selectedFilter (My apps excludes system apps)
        val myApps = AppLinksParser.filterAndSortApps(apps, conflicts, AppFilter.USER_APPS, "   ")
        assertFalse(myApps.any { it.packageName == "com.google.android.youtube" })

        // Non-empty query searches across ALL apps even while on My apps or Conflicts
        val ytFromMyApps = AppLinksParser.filterAndSortApps(apps, conflicts, AppFilter.USER_APPS, "  YouTube\u00A0 ")
        assertEquals(listOf("com.google.android.youtube"), ytFromMyApps.map { it.packageName })

        val ytFromConflicts = AppLinksParser.filterAndSortApps(apps, conflicts, AppFilter.CONFLICTS, "youtube")
        assertEquals(listOf("com.google.android.youtube"), ytFromConflicts.map { it.packageName })

        // Pasting a full sub-link URL finds apps declaring that host
        val fromFullUrl = AppLinksParser.filterAndSortApps(
            apps,
            conflicts,
            AppFilter.USER_APPS,
            "https://x.com/Mazen_v500/status/123456789?s=20"
        )
        assertEquals(listOf("com.twitter.android"), fromFullUrl.map { it.packageName })

        // Arabic normalization (Alef/Yeh/Ta-Marbuta/tashkeel/tatweel) and Latin accents
        val arMatch = AppLinksParser.filterAndSortApps(
            apps,
            conflicts,
            AppFilter.ALL,
            "احمد   للمقهي والمكتبه"
        )
        assertEquals(listOf("com.example.arabic"), arMatch.map { it.packageName })
        assertEquals("تطبيق", AppLinksParser.normalizeSearchText("تَطْـبِيـق"))

        val frMatch = AppLinksParser.filterAndSortApps(apps, conflicts, AppFilter.ALL, "cafe express")
        assertEquals(listOf("com.example.cafe"), frMatch.map { it.packageName })

        // Unlisted user apps search excludes already-known packages and normalizes Arabic
        val unlisted = AppLinksParser.filterUnlistedApps(
            installedUserApps = listOf(
                InstalledUserApp("com.example.arabic", "أحمد للمقهى"),
                InstalledUserApp("com.example.extra", "إعدادات متقدمة")
            ),
            knownPackages = setOf("com.example.arabic"),
            rawQuery = "اعدادات"
        )
        assertEquals(listOf("com.example.extra"), unlisted.map { it.packageName })
        assertTrue(
            AppLinksParser.filterUnlistedApps(
                installedUserApps = listOf(InstalledUserApp("com.example.extra", "Extra")),
                knownPackages = emptySet(),
                rawQuery = "e"
            ).isEmpty()
        )
    }

    @Test
    fun parser_isolatesTargetUserIdAndPreservesWildcardsAndAndroid15RelativeGroups() {
        val multiUserOutput = """
            com.twitter.android:
              ID: 9999
              Domain verification state:
                x.com: 1024
              User 0:
                Verification link handling allowed: true
                Selection state:
                  Enabled:
                    x.com
              User 10:
                Verification link handling allowed: false
                Selection state:
                  Disabled:
                    x.com
              User 999:
                Verification link handling allowed: false
                Selection state:
                  Disabled:
                    x.com
        """.trimIndent()

        val user0 = AppLinksParser.parse(multiUserOutput, targetUserId = "0").single()
        assertTrue(user0.linkHandlingAllowed)
        assertTrue(user0.domains.single { it.domain == "x.com" }.isUserEnabled)
        assertFalse(user0.domains.single { it.domain == "x.com" }.isUserDisabled)

        val user10 = AppLinksParser.parse(multiUserOutput, targetUserId = "10").single()
        assertFalse(user10.linkHandlingAllowed)
        assertFalse(user10.domains.single { it.domain == "x.com" }.isUserEnabled)
        assertTrue(user10.domains.single { it.domain == "x.com" }.isUserDisabled)

        // Android 15+ dumpsys with WILD leading-dot authorities and nested UriRelativeFilterGroups
        val dumpsysAndroid15 = """
            Activity Resolver Table:
              Schemes:
                https:
                  1111 com.twitter.android/.UrlInterpreterActivity filter 2222
                    Action: "android.intent.action.VIEW"
                    Category: "android.intent.category.DEFAULT"
                    Category: "android.intent.category.BROWSABLE"
                    Scheme: "https"
                    Authority: "x.com": -1
                    Authority: ".twitter.com": -1 WILD
                    UriRelativeFilterGroups:
                      Group: ALLOW
                        Path: "/status/"
                  3333 com.twitter.android/.DeepLinkActivity filter 4444
                    Scheme: "https"
                    Authority: "mobile.x.com": -1
                twitter:
                  5555 com.twitter.android/.CustomScheme filter 6666
                    Scheme: "twitter"
                    Authority: "internal.only": -1
        """.trimIndent()

        val hosts = AppLinksParser.extractWebHostsFromDumpsys(dumpsysAndroid15)
        assertEquals(listOf("*.twitter.com", "mobile.x.com", "x.com"), hosts)

        val discovered = AppLinksParser.extractWebLinkPackagesFromResolvers(
            dumpsysAndroid15,
            setOf("com.twitter.android")
        )
        assertEquals(
            listOf("*.twitter.com", "mobile.x.com", "x.com"),
            discovered["com.twitter.android"]
        )
    }

    @Test
    fun testLink_commandAllowlistQueryParsingHostMatchingAndAllDiagnoses() {
        assertEquals("x.com", InputValidator.extractHostFromUrl("HTTPS://X.COM/User/status/123?s=46#top"))
        assertEquals("youtu.be", InputValidator.extractHostFromUrl("youtu.be/dQw4w9WgXcQ"))
        assertNull(InputValidator.extractHostFromUrl("javascript:alert(1)"))

        assertTrue(
            InputValidator.isAllowedCommand(
                arrayOf(
                    "pm", "query-activities", "--brief", "--user", "0",
                    "-a", "android.intent.action.VIEW",
                    "-c", "android.intent.category.BROWSABLE",
                    "-d", "https://x.com/user/status/123"
                )
            )
        )
        assertEquals(
            listOf(
                "com.twitter.android/.UrlInterpreterActivity",
                "com.android.chrome/com.google.android.apps.chrome.Main"
            ),
            AppLinksParser.parseQueryActivitiesOutput(
                """
                    priority=0 preferredOrder=0 match=0x208000
                    com.twitter.android/.UrlInterpreterActivity
                    priority=-1 preferredOrder=0 match=0x208000
                    com.android.chrome/com.google.android.apps.chrome.Main
                    No activity found
                """.trimIndent()
            )
        )

        assertEquals(
            "com.twitter.android.UrlInterpreterActivity",
            resolveFullActivityClassName("com.twitter.android", ".UrlInterpreterActivity")
        )
        assertEquals(
            "com.google.android.apps.chrome.Main",
            resolveFullActivityClassName("com.android.chrome", "com.google.android.apps.chrome.Main")
        )

        assertTrue(AppLinksParser.hostMatchesDomain("x.com", "x.com"))
        assertTrue(AppLinksParser.hostMatchesDomain("mobile.x.com", "*.x.com"))
        assertFalse(AppLinksParser.hostMatchesDomain("x.com", "*.x.com"))
        assertTrue(AppLinksParser.hostRelatedToDomain("www.x.com", "x.com"))
        assertTrue(AppLinksParser.hostRelatedToDomain("mobile.x.com", "x.com"))

        val chrome = ResolvedLinkHandler(
            packageName = "com.android.chrome",
            activityName = "com.google.android.apps.chrome.Main",
            appLabel = "Chrome",
            isDefault = true,
            category = LinkHandlerCategory.BROWSER
        )
        val xActive = ResolvedLinkHandler(
            packageName = "com.twitter.android",
            activityName = ".UrlInterpreterActivity",
            appLabel = "X",
            isDefault = true,
            category = LinkHandlerCategory.DEDICATED_APP,
            linkHandlingAllowed = true,
            matchedDomainEntry = DomainEntry("x.com", "approved")
        )
        val xUnapproved = xActive.copy(
            isDefault = false,
            matchedDomainEntry = DomainEntry("x.com", "1024")
        )
        val xDisabled = xActive.copy(
            isDefault = false,
            linkHandlingAllowed = false
        )
        val xKnown = AppLinkInfo(
            packageName = "com.twitter.android",
            appLabel = "X",
            isSystemApp = false,
            linkHandlingAllowed = true,
            domains = listOf(DomainEntry("x.com", "1024"))
        )

        assertEquals(
            TestLinkDiagnosis.DIRECT_TO_APP,
            AppLinksParser.diagnoseTestLink("x.com", xActive, listOf(xActive), listOf(xKnown))
        )
        assertEquals(
            TestLinkDiagnosis.NO_MATCHING_APP,
            AppLinksParser.diagnoseTestLink("unknown.example", chrome, emptyList(), listOf(xKnown))
        )
        assertEquals(
            TestLinkDiagnosis.HOST_VARIANT_MISSING,
            AppLinksParser.diagnoseTestLink("m.x.com", chrome, emptyList(), listOf(xKnown))
        )
        assertEquals(
            TestLinkDiagnosis.LINK_HANDLING_DISABLED,
            AppLinksParser.diagnoseTestLink("x.com", chrome, listOf(xDisabled), listOf(xKnown.copy(linkHandlingAllowed = false)))
        )
        assertEquals(
            TestLinkDiagnosis.DOMAIN_NOT_APPROVED,
            AppLinksParser.diagnoseTestLink("x.com", chrome, listOf(xUnapproved), listOf(xKnown))
        )
        assertEquals(
            TestLinkDiagnosis.BROWSER_OVERRIDE,
            AppLinksParser.diagnoseTestLink(
                "x.com",
                chrome,
                listOf(xActive.copy(isDefault = false)),
                listOf(xKnown.copy(domains = listOf(DomainEntry("x.com", "approved"))))
            )
        )
        val competingA = xKnown.copy(packageName = "com.a.x", domains = listOf(DomainEntry("x.com", "verified")))
        val competingB = xKnown.copy(packageName = "com.b.x", domains = listOf(DomainEntry("x.com", "approved")))
        assertEquals(
            TestLinkDiagnosis.COMPETING_HANDLERS,
            AppLinksParser.diagnoseTestLink("x.com", chrome, listOf(xActive.copy(isDefault = false)), listOf(competingA, competingB))
        )
    }

    @Test
    fun shellResult_detectsExitZeroMutationErrorsWithoutFalsePositives() {
        assertTrue(ShellResult("pm set-app-links ...", 0, "").isMutationSuccess)
        assertFalse(ShellResult("pm set-app-links ...", 1, "").isMutationSuccess)
        assertFalse(ShellResult("pm set-app-links ...", 0, "Error: Unknown package: com.missing.app").isMutationSuccess)
        assertFalse(ShellResult("pm set-app-links ...", 0, "Invalid state: 9").isMutationSuccess)
        assertFalse(ShellResult("pm set-app-links ...", 0, "", "Permission denial: set-app-links").isMutationSuccess)
        assertFalse(ShellResult("pm set-app-links ...", 0, "Usage: pm set-app-links ...").isMutationSuccess)
        // Must not false-positive on legitimate `pm get-app-links` headers
        assertFalse(
            ShellResult(
                "pm get-app-links --user 0",
                0,
                "com.example.app:\n  Invalid autoVerify domains:\n    bad.local"
            ).hasMutationErrorOutput
        )
    }

    @Test
    fun urlValidation_normalizesBareDomainsWithSlashWhilePreservingSubLinks() {
        assertEquals("https://x.com/", InputValidator.normalizeAndValidateHttpUrl("x.com"))
        assertEquals("https://x.com/", InputValidator.normalizeAndValidateHttpUrl("https://x.com"))
        assertEquals("https://x.com/?s=20", InputValidator.normalizeAndValidateHttpUrl("https://x.com?s=20"))
        assertEquals("https://x.com/#top", InputValidator.normalizeAndValidateHttpUrl("https://x.com#top"))
        assertEquals(
            "https://x.com/X/status/20?s=20&t=AbCd#reply",
            InputValidator.normalizeAndValidateHttpUrl("https://X.COM/X/status/20?s=20&t=AbCd#reply")
        )
        assertEquals("x.com", InputValidator.extractHostFromUrl("x.com"))
    }

    @Test
    fun realDeviceAdbParsing_handlesQueryActivitiesAndSystemResolvers() {
        // Reject short action/category names that matched 0 activities on real devices
        assertFalse(
            InputValidator.isAllowedCommand(
                arrayOf(
                    "pm", "query-activities", "--brief", "--user", "0",
                    "-a", "VIEW", "-c", "BROWSABLE", "-d", "https://x.com/X/status/20"
                )
            )
        )
        assertTrue(
            InputValidator.isAllowedCommand(
                arrayOf(
                    "pm", "query-activities", "--brief", "--user", "0",
                    "-a", "android.intent.action.VIEW",
                    "-c", "android.intent.category.BROWSABLE",
                    "-d", "https://x.com/"
                )
            )
        )

        val realAdbQueryOutput = """
            5 activities found:
              Activity #0:
                priority=0 preferredOrder=0 match=0x508000 specificIndex=-1 isDefault=true
                com.twitter.android/com.x.android.main.MainActivity
              Activity #1:
                priority=0 preferredOrder=0 match=0x508000 specificIndex=-1 isDefault=true
                com.twitter.androie/com.twitter.deeplink.implementation.UrlInterpreterActivity
              Activity #2:
                priority=0 preferredOrder=0 match=0x508000 specificIndex=-1 isDefault=true
                com.x.android.piko/com.x.android.main.MainActivity
              Activity #3:
                priority=0 preferredOrder=0 match=0x308000 specificIndex=-1 isDefault=true
                com.deniscerri.ytdl/.receiver.ShareActivity
              Activity #4:
                priority=0 preferredOrder=0 match=0x208000 specificIndex=-1 isDefault=true
                com.microsoft.emmx.canary/com.google.android.apps.chrome.IntentDispatcher
        """.trimIndent()

        assertEquals(
            listOf(
                "com.twitter.android/com.x.android.main.MainActivity",
                "com.twitter.androie/com.twitter.deeplink.implementation.UrlInterpreterActivity",
                "com.x.android.piko/com.x.android.main.MainActivity",
                "com.deniscerri.ytdl/.receiver.ShareActivity",
                "com.microsoft.emmx.canary/com.google.android.apps.chrome.IntentDispatcher"
            ),
            AppLinksParser.parseQueryActivitiesOutput(realAdbQueryOutput)
        )

        val realHonorResolverOutput = """
            priority=0 preferredOrder=0 match=0x0 specificIndex=-1 isDefault=false
            com.hihonor.android.internal.app/.HwResolverActivity
        """.trimIndent()
        assertEquals(
            "com.hihonor.android.internal.app/.HwResolverActivity",
            AppLinksParser.parseResolveActivityOutput(realHonorResolverOutput)
        )
        assertEquals(
            "android/com.android.internal.app.ResolverActivity",
            AppLinksParser.parseResolveActivityOutput("android/com.android.internal.app.ResolverActivity")
        )

        assertTrue(AppLinksParser.isSystemResolverComponent("com.hihonor.android.internal.app", ".HwResolverActivity"))
        assertTrue(AppLinksParser.isSystemResolverComponent("android", "com.android.internal.app.ResolverActivity"))
        assertTrue(AppLinksParser.isSystemResolverComponent("com.android.intentresolver", ".ChooserActivity"))
        assertFalse(AppLinksParser.isSystemResolverComponent("com.twitter.android", ".UrlInterpreterActivity"))
        assertFalse(AppLinksParser.isSystemResolverComponent("com.android.chrome", "com.google.android.apps.chrome.Main"))

        val chooserDefault = ResolvedLinkHandler(
            packageName = "com.hihonor.android.internal.app",
            activityName = ".HwResolverActivity",
            appLabel = "Share",
            isDefault = true,
            isSystemChooser = true,
            category = LinkHandlerCategory.DEDICATED_APP
        )
        val xApp1 = ResolvedLinkHandler(
            packageName = "com.twitter.android",
            activityName = "com.x.android.main.MainActivity",
            appLabel = "X",
            isDefault = false,
            category = LinkHandlerCategory.DEDICATED_APP
        )
        val xApp2 = ResolvedLinkHandler(
            packageName = "com.twitter.androie",
            activityName = "com.twitter.deeplink.implementation.UrlInterpreterActivity",
            appLabel = "X old",
            isDefault = false,
            category = LinkHandlerCategory.DEDICATED_APP
        )
        assertEquals(
            TestLinkDiagnosis.COMPETING_HANDLERS,
            AppLinksParser.diagnoseTestLink("x.com", chooserDefault, listOf(xApp1, xApp2), emptyList())
        )
    }

    @Test
    fun linkHandlerClassification_separatesTrueBrowsersDedicatedAppsAndGenericHandlers() {
        val trueBrowsers = setOf("com.android.chrome", "com.microsoft.emmx.canary")
        val catchAll = setOf(
            "com.android.chrome",
            "com.ltgames.android.h5",
            "com.sina.weibo",
            "com.nemo.vidmate",
            "idm.internet.download.manager",
            "com.deniscerri.ytdl"
        )
        val weiboApp = AppLinkInfo(
            packageName = "com.sina.weibo",
            appLabel = "Weibo",
            isSystemApp = false,
            linkHandlingAllowed = true,
            domains = listOf(DomainEntry("weibo.com", "1024"))
        )

        // Genuine browser -> BROWSER
        assertEquals(
            LinkHandlerCategory.BROWSER,
            AppLinksParser.classifyLinkHandler("com.android.chrome", "x.com", trueBrowsers, catchAll, null)
        )
        // Non-browser catch-all handlers -> GENERIC_URL_HANDLER (not Browser!)
        assertEquals(
            LinkHandlerCategory.GENERIC_URL_HANDLER,
            AppLinksParser.classifyLinkHandler("com.ltgames.android.h5", "x.com", trueBrowsers, catchAll, null)
        )
        assertEquals(
            LinkHandlerCategory.GENERIC_URL_HANDLER,
            AppLinksParser.classifyLinkHandler("com.sina.weibo", "x.com", trueBrowsers, catchAll, weiboApp)
        )
        assertEquals(
            LinkHandlerCategory.GENERIC_URL_HANDLER,
            AppLinksParser.classifyLinkHandler("com.deniscerri.ytdl", "x.com", trueBrowsers, catchAll, null)
        )
        // Weibo on its OWN host weibo.com -> DEDICATED_APP even though it also has a catch-all filter
        assertEquals(
            LinkHandlerCategory.DEDICATED_APP,
            AppLinksParser.classifyLinkHandler("com.sina.weibo", "weibo.com", trueBrowsers, catchAll, weiboApp)
        )

        val result = LinkTestResult(
            normalizedUrl = "https://x.com/X/status/20",
            host = "x.com",
            resolvedComponentByPm = "com.hihonor.android.internal.app/.HwResolverActivity",
            defaultHandler = ResolvedLinkHandler(
                packageName = "com.hihonor.android.internal.app",
                activityName = ".HwResolverActivity",
                appLabel = "Share",
                isDefault = true,
                isSystemChooser = true
            ),
            handlers = listOf(
                ResolvedLinkHandler(
                    packageName = "com.hihonor.android.internal.app",
                    activityName = ".HwResolverActivity",
                    appLabel = "Share",
                    isDefault = true,
                    isSystemChooser = true
                ),
                ResolvedLinkHandler(
                    packageName = "com.twitter.androie",
                    activityName = ".UrlInterpreterActivity",
                    appLabel = "X old",
                    isDefault = false,
                    category = LinkHandlerCategory.DEDICATED_APP
                ),
                ResolvedLinkHandler(
                    packageName = "com.android.chrome",
                    activityName = ".Main",
                    appLabel = "Chrome",
                    isDefault = false,
                    category = LinkHandlerCategory.BROWSER
                ),
                ResolvedLinkHandler(
                    packageName = "com.deniscerri.ytdl",
                    activityName = ".receiver.ShareActivity",
                    appLabel = "YTDLnis",
                    isDefault = false,
                    category = LinkHandlerCategory.GENERIC_URL_HANDLER
                )
            )
        )
        assertEquals(listOf("com.twitter.androie"), result.appHandlers.map { it.packageName })
        assertEquals(listOf("com.android.chrome"), result.browserHandlers.map { it.packageName })
        assertEquals(listOf("com.deniscerri.ytdl"), result.genericUrlHandlers.map { it.packageName })
    }

    @Test
    fun exclusivePriority_detectsStaleApprovedConflictsEvenWhenLinksOff() {
        val officialXLinksOff = AppLinkInfo(
            packageName = "com.twitter.android",
            appLabel = "X",
            isSystemApp = false,
            linkHandlingAllowed = false,
            domains = listOf(
                DomainEntry("x.com", "approved"),
                DomainEntry("twitter.com", "approved")
            )
        )
        val xOld = AppLinkInfo(
            packageName = "com.twitter.androie",
            appLabel = "X old",
            isSystemApp = false,
            linkHandlingAllowed = true,
            domains = listOf(
                DomainEntry("x.com", "1024"),
                DomainEntry("twitter.com", "1024"),
                DomainEntry("t.co", "1024")
            )
        )

        // Even though official X has linkHandlingAllowed == false, its stale `approved`
        // claim still creates a conflict on X old and must be demoted cleanly.
        val conflicts = AppLinksParser.computeConflicts(listOf(officialXLinksOff, xOld))
        assertTrue(conflicts.containsKey("com.twitter.androie"))
        assertEquals(
            setOf("x.com", "twitter.com"),
            conflicts["com.twitter.androie"]!!.map { it.domain }.toSet()
        )

        val competing = AppLinksParser.findCompetingPackagesByDomain(
            targetPackage = "com.twitter.androie",
            targetDomains = listOf("x.com", "twitter.com", "t.co"),
            allApps = listOf(officialXLinksOff, xOld)
        )
        assertEquals(
            mapOf("com.twitter.android" to listOf("x.com", "twitter.com")),
            competing
        )

        val claims = AppLinksParser.indexDomainClaims(listOf(officialXLinksOff, xOld))["x.com"]!!
        val officialClaim = claims.first { it.packageName == "com.twitter.android" }
        val oldClaim = claims.first { it.packageName == "com.twitter.androie" }
        assertFalse(officialClaim.isHandlingDomain)
        assertTrue(officialClaim.holdsDomainClaim)
        assertFalse(oldClaim.holdsDomainClaim)
    }

    @Test
    fun detailBannerAndActionableDomains_enforceThreeStateMutualExclusionAndDisableAll() {
        val baseApp = AppLinkInfo(
            packageName = "com.twitter.androie",
            appLabel = "X old",
            isSystemApp = false,
            linkHandlingAllowed = true,
            domains = listOf(
                DomainEntry("x.com", "1024"),
                DomainEntry("twitter.com", "approved"),
                DomainEntry("static.x.com", "verified"),
                DomainEntry("*.twitter.com", "1024")
            )
        )
        val sampleConflict = listOf(DomainConflict("x.com", "com.twitter.android", "X"))

        // State 1: Conflict always wins and hides standalone Force approve
        assertEquals(
            DetailPrimaryBannerState.CONFLICT,
            AppLinksParser.computeDetailPrimaryBannerState(
                app = baseApp,
                conflicts = sampleConflict,
                hasDomainToggleRejection = true
            )
        )
        // State 2a: No conflict + 1024 domain -> Force approve
        assertEquals(
            DetailPrimaryBannerState.FORCE_APPROVE,
            AppLinksParser.computeDetailPrimaryBannerState(app = baseApp, conflicts = emptyList())
        )
        // State 2b: No conflict + denied domain -> Force approve
        val deniedApp = baseApp.copy(domains = listOf(DomainEntry("x.com", "denied")))
        assertEquals(
            DetailPrimaryBannerState.FORCE_APPROVE,
            AppLinksParser.computeDetailPrimaryBannerState(app = deniedApp, conflicts = emptyList())
        )
        // State 2c: No conflict + clean domains + rejected toggle -> Force approve
        val cleanApp = baseApp.copy(
            domains = listOf(
                DomainEntry("x.com", "approved"),
                DomainEntry("static.x.com", "verified")
            )
        )
        assertEquals(
            DetailPrimaryBannerState.FORCE_APPROVE,
            AppLinksParser.computeDetailPrimaryBannerState(
                app = cleanApp,
                conflicts = emptyList(),
                hasDomainToggleRejection = true
            )
        )
        // State 3: No conflict + all clean & active -> NONE
        assertEquals(
            DetailPrimaryBannerState.NONE,
            AppLinksParser.computeDetailPrimaryBannerState(app = cleanApp, conflicts = emptyList())
        )

        // Actionable toggle & Enable/Disable all semantics (approved IS disableable, verified & wildcard are NOT)
        assertEquals(listOf("x.com", "twitter.com"), baseApp.actionableDomains.map { it.domain })
        assertFalse(baseApp.areAllActionableDomainsEnabled)
        assertTrue(cleanApp.areAllActionableDomainsEnabled)
        assertFalse(cleanApp.copy(linkHandlingAllowed = false).areAllActionableDomainsEnabled)
    }

    @Test
    fun onboardingDefaultsAndReadmeAndStringsIntegrity() {
        assertFalse(com.linkfix.app.data.UserPreferences().hasCompletedOnboarding)

        val readme = listOf(File("../README.md"), File("README.md")).first { it.isFile }
        val readmeText = readme.readText()
        assertFalse("Arabic characters found in README.md", Regex("[\\u0600-\\u06FF]").containsMatchIn(readmeText))
        assertTrue("Missing home guide image in README.md", readmeText.contains("assets/guide-home-filters.png"))
        assertTrue("Missing detail guide image in README.md", readmeText.contains("assets/guide-detail-controls.png"))

        val repoRoot = readme.parentFile!!
        assertTrue(File(repoRoot, "assets/guide-home-filters.png").isFile)
        assertTrue(File(repoRoot, "assets/guide-detail-controls.png").isFile)

        // Verify 100% key parity across all 8 strings.xml files
        val resDir = listOf(File("src/main/res"), File("app/src/main/res")).first { it.isDirectory }
        val keyRegex = Regex("""<string\s+name="([^"]+)">""")
        val baseKeys = keyRegex.findAll(File(resDir, "values/strings.xml").readText())
            .map { it.groupValues[1] }
            .toSet()
        val locales = listOf("values-ar", "values-es", "values-fr", "values-hi", "values-pt", "values-ru", "values-zh-rCN")
        for (locale in locales) {
            val localeKeys = keyRegex.findAll(File(resDir, "$locale/strings.xml").readText())
                .map { it.groupValues[1] }
                .toSet()
            assertEquals("String key mismatch in $locale", baseKeys, localeKeys)
        }
    }

    @Test
    fun repositoryStringsAndReadme_attributeMazenV500WithoutLegacyCredits() {
        val resDir = listOf(File("src/main/res"), File("app/src/main/res")).first { it.isDirectory }
        val stringFiles = resDir.listFiles { dir -> dir.isDirectory && dir.name.startsWith("values") }
            .orEmpty()
            .map { File(it, "strings.xml") }
            .filter { it.isFile }
        assertEquals(8, stringFiles.size)

        val legacyPattern = Regex(
            listOf("vi" + "be\\s*cod" + "ing", "gem" + "ini\\s*ne" + "on").joinToString("|"),
            RegexOption.IGNORE_CASE
        )
        for (file in stringFiles) {
            val content = file.readText()
            assertFalse("Legacy credit found in ${file.path}", legacyPattern.containsMatchIn(content))
            assertTrue("Missing Mazen_v500 attribution in ${file.path}", content.contains("Mazen_v500"))
        }

        val readme = listOf(File("../README.md"), File("README.md")).first { it.isFile }
        val readmeText = readme.readText()
        assertFalse("Legacy credit found in README.md", legacyPattern.containsMatchIn(readmeText))
        assertTrue(
            "Missing Mazen-V500 attribution in README.md",
            readmeText.contains("Mazen-V500") || readmeText.contains("Mazen_v500")
        )
    }
}
