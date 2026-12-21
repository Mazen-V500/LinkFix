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

import com.linkfix.app.data.BackupCodec
import com.linkfix.app.security.InputValidator
import com.linkfix.app.shizuku.ShellUserService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

class SecurityFuzzTest {

    @Test
    fun packageValidation_rejectsShellInjectionControlCharsAndOversizedInputs() {
        val maliciousPackages = listOf(
            "",
            "a",
            "ab",
            "android",
            "--all",
            "-p",
            "com.example;id",
            "com.example|cat",
            "com.example&rm",
            "com.example$(id)",
            "com.example`id`",
            "com.example'quote",
            "com.example\"quote",
            "com.example\nid",
            "com.example\rid",
            "com.example\u0000id",
            "com.example\u0085id",
            "com.example\u202Eid",
            "com.example\\path",
            "../com.example",
            "com..example",
            "123.numeric.start",
            "com.example." + "a".repeat(250)
        )
        for (pkg in maliciousPackages) {
            assertFalse("Expected package rejection for: $pkg", InputValidator.isValidPackageName(pkg))
        }
    }

    @Test
    fun domainValidation_rejectsIpLiteralsInjectionControlCharsAndAcceptsPunycode() {
        // Valid DNS and Punycode domains
        assertTrue(InputValidator.isValidDomain("x.com"))
        assertTrue(InputValidator.isValidDomain("xn--bcher-kva.example"))
        assertTrue(InputValidator.isValidDomain("xn--mgbh0fb.xn--kgbechtv"))
        assertTrue(InputValidator.isValidDomain("*.sub-1.example.co.uk", allowWildcard = true))

        val maliciousDomains = listOf(
            "",
            "all",
            "--all",
            "-flag.com",
            "127.0.0.1",
            "169.254.169.254",
            "192.168.1.1",
            "10.0.0.1",
            "[::1]",
            "::1",
            "example.1",
            "example.c",
            "bücher.example",
            "x.com;id",
            "x.com|sh",
            "x.com&id",
            "x.com\$HOME",
            "x.com`id`",
            "x.com\nid",
            "x.com\r\n",
            "x.com\u0000.evil",
            "x.com\u202E.com",
            "x.com\\evil.com",
            "../etc/passwd",
            "*.x.com", // allowWildcard=false default
            "sub.*.x.com",
            "a".repeat(64) + ".com",
            ("a".repeat(50) + ".").repeat(6) + "com" // >253 chars
        )
        for (domain in maliciousDomains) {
            assertFalse("Expected domain rejection for: $domain", InputValidator.isValidDomain(domain))
        }
    }

    @Test
    fun urlValidation_rejectsDangerousSchemesIpv4Ipv6BidiBackslashAndOversized() {
        // Valid URLs including punycode, ports, query, fragment, UTF-8 path
        assertEquals("https://xn--bcher-kva.example/", InputValidator.normalizeAndValidateHttpUrl("xn--bcher-kva.example"))
        assertEquals(
            "https://github.com/Mazen-V500/LinkFix/releases/tag/v1.5.3",
            InputValidator.normalizeAndValidateHttpUrl("https://GITHUB.COM/Mazen-V500/LinkFix/releases/tag/v1.5.3")
        )

        val maliciousUrls = listOf(
            "",
            "   ",
            "javascript:alert(1)",
            "JAVASCRIPT:alert(1)",
            "file:///etc/passwd",
            "content://com.linkfix.app.shizuku/data",
            "intent://scan/#Intent;scheme=zxing;package=com.google.zxing.client.android;end",
            "data:text/html,<script>alert(1)</script>",
            "tel:+1234567890",
            "mailto:user@example.com",
            "ftp://example.com/file",
            "http:example.com/path",
            "https://127.0.0.1/admin",
            "https://169.254.169.254/latest/meta-data/",
            "http://[::1]:8080/",
            "https://user:pass@x.com/status/1",
            "https://x.com@evil.com/status/1",
            "https://evil.com\\@x.com/status/1",
            "https://x.com\\evil.com",
            "https://x.com/path\nid",
            "https://x.com/path\u0000null",
            "https://x.com/path\u0085nel",
            "https://x.com/path\u202Espoof",
            "https://x.com/path\u2066bidi",
            "https://x.com:/path",
            "https://x.com:0/path",
            "https://x.com:65536/path",
            "https://x.com:80:80/path",
            "--flag=https://x.com",
            "https://x.com/" + "a".repeat(2050)
        )
        for (url in maliciousUrls) {
            assertNull("Expected URL rejection for: $url", InputValidator.normalizeAndValidateHttpUrl(url))
        }
    }

    @Test
    fun commandAllowlistAndShellUserService_blockAllInjectionVectors() {
        val maliciousCommands: List<Array<String>> = listOf(
            emptyArray(),
            arrayOf("sh", "-c", "id"),
            arrayOf("/system/bin/sh", "-c", "pm get-app-links --user 0"),
            arrayOf("pm", "uninstall", "com.example.app"),
            arrayOf("pm", "install", "/data/local/tmp/evil.apk"),
            arrayOf("pm", "grant", "com.linkfix.app", "android.permission.WRITE_SECURE_SETTINGS"),
            arrayOf("pm", "get-app-links", "--user", "0;id"),
            arrayOf("pm", "get-app-links", "--user", "-1"),
            arrayOf("pm", "get-app-links", "--user", "0", "--all"),
            arrayOf("pm", "set-app-links", "--package", "com.example.app", "2", "*.x.com"),
            arrayOf("pm", "set-app-links", "--package", "com.example.app", "2", "127.0.0.1"),
            arrayOf("pm", "set-app-links", "--package", "com.example.app", "4", "all"),
            arrayOf("pm", "set-app-links-allowed", "--user", "0", "--package", "com.example.app", "1"),
            arrayOf("pm", "set-app-links-user-selection", "--user", "0", "--package", "com.example.app", "true", "all"),
            arrayOf("pm", "set-app-links-user-selection", "--user", "0", "--package", "com.example.app", "true", "x.com\nid"),
            arrayOf("pm", "reset-app-links", "--all"),
            arrayOf("pm", "verify-app-links", "--re-verify", "--all"),
            arrayOf("pm", "query-activities", "--brief", "--user", "0", "-a", "VIEW", "-c", "BROWSABLE", "-d", "https://x.com/"),
            arrayOf(
                "pm", "resolve-activity", "--brief", "--user", "0",
                "-a", "android.intent.action.VIEW", "-c", "android.intent.category.BROWSABLE",
                "-d", "javascript:alert(1)"
            ),
            arrayOf(
                "pm", "resolve-activity", "--brief", "--user", "0",
                "-a", "android.intent.action.VIEW", "-c", "android.intent.category.BROWSABLE",
                "-d", "https://127.0.0.1/"
            ),
            arrayOf("dumpsys", "package", "resolvers", "--extra"),
            arrayOf("dumpsys", "package", "../etc/passwd"),
            arrayOf("dumpsys", "activity", "services"),
            Array(20) { "pm" }
        )

        val userService = ShellUserService()
        assertTrue(userService.exec(null).startsWith("__ERROR__:"))

        for (cmd in maliciousCommands) {
            assertFalse(
                "Expected command rejection: ${cmd.joinToString(" ")}",
                InputValidator.isAllowedCommand(cmd)
            )
            assertTrue(
                "ShellUserService must reject disallowed command: ${cmd.joinToString(" ")}",
                userService.exec(cmd).startsWith("__ERROR__:")
            )
        }
    }

    @Test
    fun backupCodec_handlesCorruptedOversizedAndCaseInsensitiveEdgeCases() {
        // Blank, corrupted, non-object, missing arrays, oversized
        assertTrue(BackupCodec.decode("").isFailure)
        assertTrue(BackupCodec.decode("{not-json").isFailure)
        assertTrue(BackupCodec.decode("[]").isFailure)
        assertTrue(BackupCodec.decode("""{"format":"linkfix-backup","schemaVersion":1}""").isFailure)
        assertTrue(BackupCodec.decode("x".repeat(BackupCodec.MAX_BACKUP_BYTES + 10)).isFailure)

        // Too many packages (>2000) rejected
        val manyPkgs = (1..2001).joinToString(",") {
            """{"packageName":"com.test.p$it","linkHandlingAllowed":true}"""
        }
        assertTrue(
            BackupCodec.decode("""{"format":"linkfix-backup","schemaVersion":1,"packages":[$manyPkgs]}""").isFailure
        )

        // Case-insensitive deduplication and enabled-overrides-disabled across cases
        val mixedCaseJson = """
            {
              "format": "linkfix-backup",
              "schemaVersion": 1,
              "packages": [
                null,
                {"packageName": "com.valid.app", "linkHandlingAllowed": "not-a-bool"},
                {
                  "packageName": "com.valid.app",
                  "linkHandlingAllowed": true,
                  "enabledDomains": ["X.COM", "x.com", "127.0.0.1", "x.com;id"],
                  "disabledDomains": ["x.com", "TWITTER.COM", "twitter.com"]
                },
                {"packageName": "com.valid.app", "linkHandlingAllowed": false}
              ]
            }
        """.trimIndent()
        val parsed = BackupCodec.decode(mixedCaseJson).getOrThrow()
        assertEquals(3, parsed.invalidEntryCount) // null, non-boolean, duplicate package
        assertEquals(1, parsed.entries.size)
        val entry = parsed.entries.single()
        assertEquals(listOf("x.com"), entry.enabledDomains)
        assertEquals(listOf("twitter.com"), entry.disabledDomains)
    }

    @Test
    fun gplv3ComplianceBrandingAndManifestSecurityHygiene() {
        val repoRoot = listOf(File(".."), File(".")).first { File(it, "LICENSE").isFile }

        // 1. Exact unmodified GNU GPLv3 license SHA-256
        val licenseBytes = File(repoRoot, "LICENSE").readBytes()
        val sha256 = MessageDigest.getInstance("SHA-256").digest(licenseBytes)
            .joinToString("") { "%02x".format(it) }
        assertEquals(
            "3972dc9744f6499f0f9b2dbf76696f2ae7ad8af9b23dde66d6af86c9dfb36986",
            sha256
        )

        // 2. Every Kotlin/KTS/AIDL file has consistent GPL-3.0-or-later SPDX header + Mazen copyright
        val sourceDirs = listOf(
            File(repoRoot, "app/src"),
            File(repoRoot, "build.gradle.kts"),
            File(repoRoot, "settings.gradle.kts"),
            File(repoRoot, "app/build.gradle.kts")
        )
        val codeFiles = sourceDirs.flatMap { target ->
            if (target.isFile) listOf(target)
            else target.walkTopDown().filter { it.isFile && (it.extension == "kt" || it.extension == "aidl") }.toList()
        }
        assertTrue(codeFiles.isNotEmpty())
        for (file in codeFiles) {
            val txt = file.readText()
            assertTrue("Missing GPL-3.0-or-later SPDX in ${file.path}", txt.contains("SPDX-License-Identifier: GPL-3.0-or-later"))
            assertTrue("Missing Mazen copyright in ${file.path}", txt.contains("Copyright (C) 2026 Mazen (Mazen-V500)"))
        }

        // 3. Community files exist and are 100% English (0 Arabic characters)
        val arabicRegex = Regex("[\\u0600-\\u06FF]")
        val englishDocs = listOf(
            "README.md",
            "SECURITY.md",
            "CONTRIBUTING.md",
            "THIRD_PARTY_NOTICES.md",
            ".github/ISSUE_TEMPLATE/bug_report.yml",
            ".github/ISSUE_TEMPLATE/feature_request.yml"
        )
        for (rel in englishDocs) {
            val f = File(repoRoot, rel)
            assertTrue("Missing $rel", f.isFile)
            assertFalse("Arabic text found in $rel", arabicRegex.containsMatchIn(f.readText()))
        }

        // 4. Personal Mazen logo vector assets exist and are wired in README and Android
        assertTrue(File(repoRoot, "assets/mazen-logo-dark.svg").isFile)
        assertTrue(File(repoRoot, "assets/mazen-logo-light.svg").isFile)
        assertTrue(File(repoRoot, "app/src/main/res/drawable/ic_mazen_logo.xml").isFile)
        val readme = File(repoRoot, "README.md").readText()
        assertTrue(readme.contains("assets/mazen-logo-dark.svg"))
        assertTrue(readme.contains("assets/mazen-logo-light.svg"))
        assertTrue(readme.contains("sha256sum"))

        // 5. AndroidManifest security invariants
        val manifest = File(repoRoot, "app/src/main/AndroidManifest.xml").readText()
        assertFalse("App must not request INTERNET permission", manifest.contains("android.permission.INTERNET"))
        assertTrue(manifest.contains("""android:allowBackup="false""""))
        assertTrue(manifest.contains("""android:dataExtractionRules="@xml/data_extraction_rules""""))
        assertTrue(File(repoRoot, "app/src/main/res/xml/data_extraction_rules.xml").isFile)
        // Every activity/service/provider declares explicit android:exported
        val componentTags = Regex("<(?:activity|service|provider|receiver)\\b[^>]*>", RegexOption.DOT_MATCHES_ALL)
            .findAll(manifest)
            .map { it.value }
            .toList()
        assertTrue(componentTags.size >= 3)
        for (tag in componentTags) {
            assertTrue("Component missing explicit android:exported: $tag", tag.contains("android:exported="))
        }
        assertNotNull(File(repoRoot, "app/src/main/res/mipmap-anydpi/ic_launcher.xml").takeIf { it.isFile })
    }
}
