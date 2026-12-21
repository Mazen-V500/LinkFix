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

import com.linkfix.app.model.AppLinkInfo
import com.linkfix.app.security.InputValidator
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.format.DateTimeFormatter

data class PackageBackupEntry(
    val packageName: String,
    val linkHandlingAllowed: Boolean,
    val forceApproved: Boolean,
    val enabledDomains: List<String>,
    val disabledDomains: List<String>
)

data class ParsedBackup(
    val schemaVersion: Int,
    val appVersion: String,
    val exportedAt: String,
    val entries: List<PackageBackupEntry>,
    val invalidEntryCount: Int
)

/**
 * Lightweight, versioned JSON backup serializer and strict validator built on
 * Android's built-in `org.json` APIs (zero extra APK dependency).
 */
object BackupCodec {

    const val FORMAT_ID = "linkfix-backup"
    const val SCHEMA_VERSION = 1
    const val MAX_BACKUP_BYTES = 2 * 1024 * 1024 // 2 MiB
    private const val MAX_PACKAGES = 2_000
    private const val MAX_DOMAINS_PER_PACKAGE = 1_000

    fun encode(
        apps: List<AppLinkInfo>,
        appVersion: String,
        exportedAtIso: String = DateTimeFormatter.ISO_INSTANT.format(Instant.now())
    ): String {
        val packagesArray = JSONArray()

        val sortedApps = apps
            .filter { app ->
                !app.isSystemApp ||
                    !app.linkHandlingAllowed ||
                    app.domains.any { it.isUserEnabled || it.isUserDisabled || it.isForceApproved }
            }
            .sortedBy { it.packageName }

        for (app in sortedApps) {
            if (!InputValidator.isValidPackageName(app.packageName)) continue

            val enabled = app.domains
                .filter { (it.isUserEnabled || it.isForceApproved) && InputValidator.isValidDomain(it.domain) }
                .map { it.domain }
                .distinct()
                .sorted()

            val disabled = app.domains
                .filter { it.isUserDisabled && !it.isUserEnabled && InputValidator.isValidDomain(it.domain) }
                .map { it.domain }
                .distinct()
                .sorted()

            val forceApproved = app.domains.any { it.isForceApproved }

            val obj = JSONObject().apply {
                put("packageName", app.packageName)
                put("linkHandlingAllowed", app.linkHandlingAllowed)
                put("forceApproved", forceApproved)
                put("enabledDomains", JSONArray(enabled))
                put("disabledDomains", JSONArray(disabled))
            }
            packagesArray.put(obj)
        }

        val root = JSONObject().apply {
            put("format", FORMAT_ID)
            put("schemaVersion", SCHEMA_VERSION)
            put("appVersion", appVersion)
            put("exportedAt", exportedAtIso)
            put("packages", packagesArray)
        }
        return root.toString(2)
    }

    fun decode(rawJson: String): Result<ParsedBackup> = runCatching {
        val byteLen = rawJson.toByteArray(Charsets.UTF_8).size
        require(byteLen <= MAX_BACKUP_BYTES) { "Backup file exceeds 2 MB limit" }

        val root = JSONObject(rawJson)
        val format = root.optString("format", "")
        require(format == FORMAT_ID) { "Unsupported backup format" }

        val schemaVersion = root.optInt("schemaVersion", -1)
        require(schemaVersion == SCHEMA_VERSION) { "Unsupported backup version: $schemaVersion" }

        val packagesArray = root.optJSONArray("packages")
            ?: throw IllegalArgumentException("Missing packages array")
        require(packagesArray.length() <= MAX_PACKAGES) { "Too many package entries in backup" }

        val entries = mutableListOf<PackageBackupEntry>()
        val seenPackages = HashSet<String>()
        var invalidCount = 0

        for (i in 0 until packagesArray.length()) {
            val item = packagesArray.optJSONObject(i)
            if (item == null) {
                invalidCount++
                continue
            }

            val pkg = item.optString("packageName", "").trim()
            if (!InputValidator.isValidPackageName(pkg) || pkg in seenPackages) {
                invalidCount++
                continue
            }

            if (!item.has("linkHandlingAllowed") || item.opt("linkHandlingAllowed") !is Boolean) {
                invalidCount++
                continue
            }

            seenPackages.add(pkg)
            val allowed = item.getBoolean("linkHandlingAllowed")
            val forceApproved = item.optBoolean("forceApproved", false)

            val enabled = parseDomainList(item.optJSONArray("enabledDomains"))
            val enabledLower = enabled.mapTo(HashSet()) { it.lowercase(java.util.Locale.ROOT) }
            val disabled = parseDomainList(item.optJSONArray("disabledDomains"))
                .filterNot { it.lowercase(java.util.Locale.ROOT) in enabledLower }

            entries.add(
                PackageBackupEntry(
                    packageName = pkg,
                    linkHandlingAllowed = allowed,
                    forceApproved = forceApproved,
                    enabledDomains = enabled,
                    disabledDomains = disabled
                )
            )
        }

        ParsedBackup(
            schemaVersion = schemaVersion,
            appVersion = root.optString("appVersion", "").take(64),
            exportedAt = root.optString("exportedAt", "").take(64),
            entries = entries,
            invalidEntryCount = invalidCount
        )
    }

    private fun parseDomainList(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        val limit = minOf(array.length(), MAX_DOMAINS_PER_PACKAGE)
        val result = linkedSetOf<String>()
        for (i in 0 until limit) {
            val value = array.opt(i) as? String ?: continue
            val clean = value.trim().lowercase(java.util.Locale.ROOT)
            if (InputValidator.isValidDomain(clean, allowWildcard = false)) {
                result.add(clean)
            }
        }
        return result.toList()
    }
}
