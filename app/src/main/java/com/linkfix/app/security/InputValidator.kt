/*
 * SPDX-FileCopyrightText: Copyright (C) 2026 Mazen (Mazen-V500)
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This file is part of LinkFix.
 * LinkFix is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 */

package com.linkfix.app.security

import java.util.Locale

/**
 * Strict input validation and command-allowlist policy shared across the UI,
 * repository, backup importer, and privileged Shizuku IPC boundary.
 *
 * Commands are executed strictly as argv arrays (never via `sh -c`), and
 * every argument is validated to prevent option/flag injection and path abuse.
 */
object InputValidator {

    private const val MAX_PACKAGE_LENGTH = 255
    private const val MAX_DOMAIN_LENGTH = 253
    private const val MAX_URL_LENGTH = 2048
    private const val MAX_ARG_COUNT = 16

    private val packageRegex = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z0-9_]+)+$")
    private val domainLabelRegex = Regex("^[a-zA-Z0-9]([a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?$")
    private val schemePrefixRegex = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:.*")
    private val allowedAppLinkStates = setOf("0", "1", "2", "3")
    private val allowedBooleans = setOf("true", "false")

    private const val ACTION_VIEW = "android.intent.action.VIEW"
    private const val CATEGORY_BROWSABLE = "android.intent.category.BROWSABLE"

    fun containsControlChars(value: String): Boolean {
        return value.any { ch ->
            val code = ch.code
            code < 0x20 ||
                code in 0x7F..0x9F ||
                code == 0x2028 ||
                code == 0x2029 ||
                code == 0x200E ||
                code == 0x200F ||
                code in 0x202A..0x202E ||
                code in 0x2066..0x2069
        }
    }

    fun isValidUserId(value: String): Boolean {
        return value.length in 1..5 && value.all { it.isDigit() }
    }

    /**
     * Validates an Android application ID / package name.
     * Requires at least two dot-separated segments and a leading ASCII letter
     * so CLI flags (e.g. `--all`) and traversal tokens (e.g. `..`) are rejected.
     */
    fun isValidPackageName(value: String): Boolean {
        if (value.length !in 3..MAX_PACKAGE_LENGTH) return false
        if (containsControlChars(value)) return false
        return packageRegex.matches(value)
    }

    /**
     * Validates a DNS host name. When [allowWildcard] is false (required for all
     * `pm` mutations and JSON backup restoration), leading `*.` is rejected.
     * Special tokens like `all`, leading hyphens like `--all`, and numeric IPv4 literals
     * (all-digit top-level labels) are rejected.
     */
    fun isValidDomain(value: String, allowWildcard: Boolean = false): Boolean {
        if (value.isEmpty() || containsControlChars(value)) return false
        val host = if (value.startsWith("*.")) {
            if (!allowWildcard) return false
            value.substring(2)
        } else {
            if (value.contains('*')) return false
            value
        }

        if (host.length !in 3..MAX_DOMAIN_LENGTH) return false
        if (!host.contains('.') || host.startsWith('.') || host.endsWith('.')) return false

        val labels = host.split('.')
        if (labels.size < 2) return false
        val tld = labels.last()
        if (tld.length < 2 || tld.all { it.isDigit() }) return false
        return labels.all { it.length in 1..63 && domainLabelRegex.matches(it) }
    }

    /**
     * Validates and normalizes an external HTTP/HTTPS URL for link testing and launching.
     * Non-web schemes (`file:`, `content:`, `intent:`, `javascript:`, etc.), backslashes,
     * control/bidi-override characters, and userinfo authorities (`user@host`) are rejected.
     * Only the scheme and host are lowercased so Android's case-sensitive IntentFilter matching
     * works reliably, while the exact path, query string, and fragment are preserved verbatim.
     */
    fun normalizeAndValidateHttpUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.length > MAX_URL_LENGTH) return null
        if (containsControlChars(trimmed) || trimmed.any { it.isWhitespace() || it == '\\' }) return null
        if (trimmed.startsWith("-")) return null

        val scheme: String
        val afterScheme: String
        if (schemePrefixRegex.matches(trimmed)) {
            val colonIdx = trimmed.indexOf(':')
            val rawScheme = trimmed.substring(0, colonIdx).lowercase(Locale.ROOT)
            if (rawScheme != "http" && rawScheme != "https") return null
            if (!trimmed.startsWith("://", startIndex = colonIdx)) return null
            scheme = rawScheme
            afterScheme = trimmed.substring(colonIdx + 3)
        } else {
            scheme = "https"
            afterScheme = trimmed
        }

        if (afterScheme.isEmpty()) return null

        val authorityEnd = afterScheme.indexOfFirst { it == '/' || it == '?' || it == '#' }
            .let { if (it < 0) afterScheme.length else it }
        val authority = afterScheme.substring(0, authorityEnd)
        val remainder = afterScheme.substring(authorityEnd)

        if (authority.isEmpty() || authority.contains('@')) return null

        val colonPortIdx = authority.indexOf(':')
        val rawHost: String
        val portSuffix: String
        if (colonPortIdx >= 0) {
            rawHost = authority.substring(0, colonPortIdx)
            val portStr = authority.substring(colonPortIdx + 1)
            if (portStr.isEmpty() || !portStr.all { it.isDigit() }) return null
            val port = portStr.toIntOrNull() ?: return null
            if (port !in 1..65535) return null
            portSuffix = ":$port"
        } else {
            rawHost = authority
            portSuffix = ""
        }

        if (!isValidDomain(rawHost, allowWildcard = false)) return null
        val normalizedHost = rawHost.lowercase(Locale.ROOT)
        // Bare domains (e.g. `x.com` or `https://x.com`) have an empty path (`""`), which
        // fails Android `<data android:pathPrefix="/" />` intent filters unless normalized
        // to include a leading `/`. Any existing path/query/fragment stays verbatim.
        val normalizedRemainder = when {
            remainder.isEmpty() -> "/"
            remainder.startsWith("/") -> remainder
            else -> "/$remainder"
        }
        val normalized = "$scheme://$normalizedHost$portSuffix$normalizedRemainder"
        if (normalized.length > MAX_URL_LENGTH) return null
        return normalized
    }

    /**
     * Extracts the lowercased DNS host (without port) from a validated HTTP/HTTPS URL.
     */
    fun extractHostFromUrl(raw: String): String? {
        val normalized = normalizeAndValidateHttpUrl(raw) ?: return null
        val afterScheme = normalized.substringAfter("://")
        val authority = afterScheme
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
        return authority.substringBefore(':').lowercase(Locale.ROOT).takeIf { it.isNotEmpty() }
    }

    /**
     * Verifies that an argv invocation matches one of the exact read/write
     * `pm` or `dumpsys` commands LinkFix is permitted to run via Shizuku.
     */
    fun isAllowedCommand(args: Array<String>): Boolean {
        if (args.isEmpty() || args.size > MAX_ARG_COUNT) return false
        if (args.any { it.isEmpty() || it.length > MAX_URL_LENGTH || containsControlChars(it) }) {
            return false
        }

        return when (args[0]) {
            "pm" -> isAllowedPmCommand(args)
            "dumpsys" -> isAllowedDumpsysCommand(args)
            else -> false
        }
    }

    private fun isAllowedPmCommand(args: Array<String>): Boolean {
        val subcommand = args.getOrNull(1) ?: return false
        return when (subcommand) {
            "list" -> isAllowedPmList(args)
            "get-app-links" -> isAllowedPmGetAppLinks(args)
            "set-app-links-allowed" -> isAllowedPmSetAllowed(args)
            "set-app-links" -> isAllowedPmSetState(args)
            "set-app-links-user-selection" -> isAllowedPmSetUserSelection(args)
            "reset-app-links" -> args.size == 3 && isValidPackageName(args[2])
            "verify-app-links" -> args.size == 4 && args[2] == "--re-verify" && isValidPackageName(args[3])
            "resolve-activity", "query-activities" -> isAllowedPmActivityQuery(args)
            else -> false
        }
    }

    private fun isAllowedPmList(args: Array<String>): Boolean {
        return args.size == 6 &&
            args[2] == "packages" &&
            args[3] == "-3" &&
            args[4] == "--user" &&
            isValidUserId(args[5])
    }

    private fun isAllowedPmGetAppLinks(args: Array<String>): Boolean {
        if (args.size !in 4..5 || args[2] != "--user" || !isValidUserId(args[3])) return false
        return args.size == 4 || isValidPackageName(args[4])
    }

    private fun isAllowedPmSetAllowed(args: Array<String>): Boolean {
        return args.size == 7 &&
            args[2] == "--user" &&
            isValidUserId(args[3]) &&
            args[4] == "--package" &&
            isValidPackageName(args[5]) &&
            args[6] in allowedBooleans
    }

    private fun isAllowedPmSetState(args: Array<String>): Boolean {
        return args.size == 6 &&
            args[2] == "--package" &&
            isValidPackageName(args[3]) &&
            args[4] in allowedAppLinkStates &&
            (args[5] == "all" || isValidDomain(args[5], allowWildcard = false))
    }

    private fun isAllowedPmSetUserSelection(args: Array<String>): Boolean {
        return args.size == 8 &&
            args[2] == "--user" &&
            isValidUserId(args[3]) &&
            args[4] == "--package" &&
            isValidPackageName(args[5]) &&
            args[6] in allowedBooleans &&
            isValidDomain(args[7], allowWildcard = false)
    }

    private fun isAllowedPmActivityQuery(args: Array<String>): Boolean {
        if (args.size != 11) return false
        val validFlags = args[2] == "--brief" &&
            args[3] == "--user" &&
            isValidUserId(args[4]) &&
            args[5] == "-a" &&
            args[6] == ACTION_VIEW &&
            args[7] == "-c" &&
            args[8] == CATEGORY_BROWSABLE &&
            args[9] == "-d"
        if (!validFlags) return false
        val normalized = normalizeAndValidateHttpUrl(args[10]) ?: return false
        return normalized == args[10] || normalized == "${args[10]}/"
    }

    private fun isAllowedDumpsysCommand(args: Array<String>): Boolean {
        if (args.size != 3 || args[1] != "package") return false
        return args[2] == "resolvers" || isValidPackageName(args[2])
    }

    fun formatCommandForLog(args: Array<String>): String {
        return args.joinToString(" ") { arg ->
            val sanitized = arg.filterNot { it.code < 0x20 || it.code == 0x7F }
            if (sanitized.any { it.isWhitespace() || it in "'\"$`;&|<>()[]{}" }) {
                "'" + sanitized.replace("'", "'\"'\"'") + "'"
            } else {
                sanitized
            }
        }
    }
}
