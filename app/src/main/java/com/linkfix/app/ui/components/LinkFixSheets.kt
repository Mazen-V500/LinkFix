/*
 * SPDX-FileCopyrightText: Copyright (C) 2026 Mazen (Mazen-V500)
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This file is part of LinkFix.
 * LinkFix is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 */

package com.linkfix.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.linkfix.app.R
import com.linkfix.app.model.BackupImportSummary
import com.linkfix.app.model.DomainClaim
import com.linkfix.app.model.LinkTestResult
import com.linkfix.app.model.ResolvedLinkHandler
import com.linkfix.app.model.TestLinkDiagnosis
import com.linkfix.app.security.InputValidator
import com.linkfix.app.ui.theme.AdaptiveLayoutInfo

const val LINKFIX_REPO_URL = "https://github.com/Mazen-V500/LinkFix"
const val LINKFIX_RELEASES_URL = "https://github.com/Mazen-V500/LinkFix/releases"
const val LINKFIX_LICENSE_URL = "https://www.gnu.org/licenses/gpl-3.0.html"
const val SHIZUKU_REPO_URL = "https://github.com/RikkaApps/Shizuku"

internal val NEUTRAL_EXAMPLE_URLS = listOf(
    "https://github.com/…",
    "https://en.wikipedia.org/…",
    "https://www.openstreetmap.org/…",
    "https://www.reddit.com/…",
    "https://example.com/…"
)

fun copyToClipboard(context: Context, label: String, text: String) {
    runCatching {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, text))
    }
}

fun readClipboardText(context: Context): String? {
    return runCatching {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val item = cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)
        item?.coerceToText(context)?.toString()?.trim()?.takeIf { it.isNotEmpty() }
    }.getOrNull()
}

fun launchPackage(context: Context, packageName: String): Boolean {
    return runCatching {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    }.getOrDefault(false)
}

internal fun resolveFullActivityClassName(packageName: String, activityName: String): String {
    val trimmed = activityName.trim()
    return if (trimmed.startsWith(".")) packageName + trimmed else trimmed
}

fun openExternalHttpUrl(context: Context, rawUrl: String): Boolean {
    val safeUrl = InputValidator.normalizeAndValidateHttpUrl(rawUrl) ?: return false
    return runCatching {
        val intent = Intent(Intent.ACTION_VIEW, safeUrl.toUri()).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        true
    }.getOrDefault(false)
}

/**
 * Launches the exact verbatim URL directly into a specific matched app's `Activity`
 * (`ComponentName`) so users can test deep-link sub-link navigation in that app
 * independently of system default routing. Falls back to package-scoped `ACTION_VIEW`
 * if the explicit component cannot be started directly.
 */
fun openUrlInComponent(
    context: Context,
    rawUrl: String,
    packageName: String,
    activityName: String
): Boolean {
    val safeUrl = InputValidator.normalizeAndValidateHttpUrl(rawUrl) ?: return false
    if (!InputValidator.isValidPackageName(packageName)) return false
    val uri = safeUrl.toUri()

    if (activityName.isNotBlank()) {
        val fullClass = resolveFullActivityClassName(packageName, activityName)
        val launchedDirect = runCatching {
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                component = ComponentName(packageName, fullClass)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
        if (launchedDirect) return true
    }

    return runCatching {
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            setPackage(packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        true
    }.getOrDefault(false)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DomainAppsSheet(
    domain: String,
    claims: List<DomainClaim>,
    preferredPackageName: String?,
    isBusy: Boolean,
    canMutate: Boolean,
    onOpenApp: (String) -> Unit,
    onAssignDomain: (targetPackage: String, targetLabel: String, domain: String, competingPackages: List<String>) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    val isWildcard = domain.startsWith("*")
    val claimedHolders = claims.filter { it.holdsDomainClaim }
    val preferredClaim = preferredPackageName?.let { pkg -> claims.firstOrNull { it.packageName == pkg } }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        sheetMaxWidth = AdaptiveLayoutInfo.MAX_SHEET_WIDTH,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (isBusy) {
                LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Language,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column(modifier = Modifier.weight(1f)) {
                    LtrContent {
                        Text(
                            text = domain,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = stringResource(R.string.domain_apps_subtitle, claims.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            val showTopPrimaryCta = preferredClaim != null &&
                canMutate &&
                !isWildcard &&
                !(preferredClaim.isHandlingDomain && claimedHolders.size == 1)

            if (preferredClaim != null) {
                val isSoleHandler = preferredClaim.isHandlingDomain && claimedHolders.size == 1
                if (showTopPrimaryCta) {
                    val competing = claimedHolders
                        .map { it.packageName }
                        .filter { it != preferredClaim.packageName }
                    Button(
                        onClick = {
                            onAssignDomain(
                                preferredClaim.packageName,
                                preferredClaim.appLabel,
                                domain,
                                competing
                            )
                        },
                        enabled = !isBusy,
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.domain_apps_make_handler, preferredClaim.appLabel),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else if (isSoleHandler) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = stringResource(R.string.domain_apps_sole_handler, preferredClaim.appLabel),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
            }

            if (isWildcard) {
                Text(
                    text = stringResource(R.string.domain_apps_wildcard_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                claims.forEach { claim ->
                    val isCurrent = claim.packageName == preferredPackageName
                    val isSoleOwner = claim.isHandlingDomain && claimedHolders.size == 1
                    val duplicatedByTopCta = isCurrent && showTopPrimaryCta
                    val showInlineSetDefault = canMutate &&
                        !isWildcard &&
                        !isSoleOwner &&
                        !duplicatedByTopCta
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenApp(claim.packageName) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            AppIcon(packageName = claim.packageName, size = 40.dp)
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = claim.appLabel,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (isCurrent) {
                                        Text(
                                            text = stringResource(R.string.badge_current),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                LtrContent {
                                    Text(
                                        text = claim.packageName,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(Modifier.height(5.dp))
                                DomainStatusPill(
                                    entry = claim.entry,
                                    linkHandlingAllowed = claim.linkHandlingAllowed
                                )
                            }
                            if (showInlineSetDefault) {
                                val competing = claimedHolders
                                    .map { it.packageName }
                                    .filter { it != claim.packageName }
                                TextButton(
                                    onClick = {
                                        onAssignDomain(
                                            claim.packageName,
                                            claim.appLabel,
                                            domain,
                                            competing
                                        )
                                    },
                                    enabled = !isBusy
                                ) {
                                    Text(stringResource(R.string.action_use))
                                }
                            } else {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalLayoutApi::class
)
@Composable
fun TestLinkBottomSheet(
    input: String,
    isLoading: Boolean,
    result: LinkTestResult?,
    error: String?,
    canInspectPackages: Boolean,
    onInputChange: (String) -> Unit,
    onRunTest: () -> Unit,
    onInspectPackage: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    val exampleUrl = remember { NEUTRAL_EXAMPLE_URLS.random() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        sheetMaxWidth = AdaptiveLayoutInfo.MAX_SHEET_WIDTH,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.test_link_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = stringResource(R.string.test_link_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            LtrContent {
                OutlinedTextField(
                    value = input,
                    onValueChange = onInputChange,
                    placeholder = { Text(exampleUrl) },
                    singleLine = true,
                    isError = error != null,
                    supportingText = error?.let { msg -> { Text(msg) } },
                    shape = MaterialTheme.shapes.medium,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Go,
                        autoCorrectEnabled = false
                    ),
                    keyboardActions = KeyboardActions(onGo = { onRunTest() }),
                    trailingIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (input.isNotEmpty()) {
                                IconButton(onClick = { onInputChange("") }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = stringResource(R.string.action_clear)
                                    )
                                }
                            } else {
                                IconButton(
                                    onClick = {
                                        readClipboardText(context)?.let { onInputChange(it) }
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ContentPaste,
                                        contentDescription = stringResource(R.string.action_paste)
                                    )
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Button(
                onClick = onRunTest,
                enabled = !isLoading && input.isNotBlank(),
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                if (isLoading) {
                    LoadingIndicator(
                        modifier = Modifier.size(24.dp),
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(Modifier.width(10.dp))
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(stringResource(R.string.test_link_check))
            }

            AnimatedVisibility(visible = result != null) {
                val res = result ?: return@AnimatedVisibility
                val appHandlers = res.appHandlers
                val browserHandlers = res.browserHandlers
                val genericUrlHandlers = res.genericUrlHandlers
                val defaultHandler = res.defaultHandler
                var showGenericHandlers by remember(res.normalizedUrl) { mutableStateOf(false) }

                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = stringResource(R.string.test_link_default_handler),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary
                    )

                    val isNonDedicatedDefault = defaultHandler != null && (
                        defaultHandler.isSystemChooser ||
                            defaultHandler.isBrowser ||
                            defaultHandler.isGenericUrlHandler
                        )
                    val cardColors = when {
                        defaultHandler == null -> CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        )
                        isNonDedicatedDefault -> CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer
                        )
                        else -> CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer
                        )
                    }
                    val cardContentColor = when {
                        defaultHandler == null -> MaterialTheme.colorScheme.onSurfaceVariant
                        isNonDedicatedDefault -> MaterialTheme.colorScheme.onSecondaryContainer
                        else -> MaterialTheme.colorScheme.onPrimaryContainer
                    }

                    Card(
                        shape = MaterialTheme.shapes.medium,
                        colors = cardColors,
                        modifier = Modifier
                            .fillMaxWidth()
                            .let { base ->
                                if (defaultHandler != null && !defaultHandler.isSystemChooser && canInspectPackages) {
                                    base.clickable { onInspectPackage(defaultHandler.packageName) }
                                } else {
                                    base
                                }
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            when {
                                defaultHandler == null -> {
                                    Icon(
                                        imageVector = Icons.Rounded.WarningAmber,
                                        contentDescription = null,
                                        tint = cardContentColor,
                                        modifier = Modifier.size(32.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.test_link_no_handler),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = cardContentColor
                                    )
                                }
                                defaultHandler.isSystemChooser -> {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                        contentDescription = null,
                                        tint = cardContentColor,
                                        modifier = Modifier.size(32.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = defaultHandler.appLabel,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = cardContentColor
                                        )
                                        Text(
                                            text = stringResource(R.string.test_link_system_chooser_desc),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = cardContentColor
                                        )
                                        res.resolvedComponentByPm?.let { component ->
                                            Spacer(Modifier.height(2.dp))
                                            LtrContent {
                                                Text(
                                                    text = component,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontFamily = FontFamily.Monospace,
                                                    color = cardContentColor.copy(alpha = 0.72f),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                                else -> {
                                    AppIcon(packageName = defaultHandler.packageName, size = 44.dp)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = defaultHandler.appLabel,
                                                style = MaterialTheme.typography.titleMedium,
                                                color = cardContentColor,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            if (defaultHandler.isBrowser) {
                                                StatusPill(
                                                    text = stringResource(R.string.badge_browser),
                                                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        LtrContent {
                                            Text(
                                                text = defaultHandler.packageName,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = cardContentColor.copy(alpha = 0.85f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        res.resolvedComponentByPm?.let { component ->
                                            Spacer(Modifier.height(2.dp))
                                            LtrContent {
                                                Text(
                                                    text = component,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontFamily = FontFamily.Monospace,
                                                    color = cardContentColor.copy(alpha = 0.72f),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                    Icon(
                                        imageVector = if (defaultHandler.isBrowser || defaultHandler.isGenericUrlHandler) {
                                            Icons.Rounded.Language
                                        } else {
                                            Icons.Rounded.CheckCircle
                                        },
                                        contentDescription = null,
                                        tint = cardContentColor
                                    )
                                }
                            }
                        }
                    }

                    val diagnosisText = when (res.diagnosis) {
                        TestLinkDiagnosis.DIRECT_TO_APP -> null
                        TestLinkDiagnosis.NO_MATCHING_APP ->
                            stringResource(R.string.test_link_no_matching_apps)
                        TestLinkDiagnosis.LINK_HANDLING_DISABLED ->
                            stringResource(R.string.test_link_diag_links_disabled)
                        TestLinkDiagnosis.DOMAIN_NOT_APPROVED ->
                            stringResource(R.string.test_link_diag_domain_not_approved, res.host)
                        TestLinkDiagnosis.HOST_VARIANT_MISSING ->
                            stringResource(R.string.test_link_diag_host_mismatch, res.host)
                        TestLinkDiagnosis.COMPETING_HANDLERS ->
                            stringResource(R.string.test_link_diag_competing, res.host)
                        TestLinkDiagnosis.BROWSER_OVERRIDE -> {
                            val activeApp = appHandlers.firstOrNull { it.isDomainActiveForHost }
                                ?: appHandlers.firstOrNull()
                            stringResource(
                                R.string.test_link_diag_browser_override,
                                activeApp?.appLabel ?: res.host,
                                res.host
                            )
                        }
                    }
                    if (diagnosisText != null) {
                        val isActionable = res.diagnosis != TestLinkDiagnosis.NO_MATCHING_APP
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = if (isActionable) {
                                MaterialTheme.colorScheme.tertiaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = if (isActionable) {
                                        Icons.Rounded.WarningAmber
                                    } else {
                                        Icons.Rounded.Info
                                    },
                                    contentDescription = null,
                                    tint = if (isActionable) {
                                        MaterialTheme.colorScheme.onTertiaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier
                                        .padding(top = 1.dp)
                                        .size(18.dp)
                                )
                                Text(
                                    text = diagnosisText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isActionable) {
                                        MaterialTheme.colorScheme.onTertiaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        }
                    }

                    FilledTonalButton(
                        onClick = { openExternalHttpUrl(context, res.normalizedUrl) },
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.test_link_launch))
                    }

                    if (appHandlers.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.test_link_matching_apps, appHandlers.size),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 4.dp)
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            appHandlers.forEach { handler ->
                                TestLinkHandlerRow(
                                    handler = handler,
                                    canInspect = canInspectPackages,
                                    onInspect = { onInspectPackage(handler.packageName) },
                                    onDirectLaunch = {
                                        openUrlInComponent(
                                            context = context,
                                            rawUrl = res.normalizedUrl,
                                            packageName = handler.packageName,
                                            activityName = handler.activityName
                                        )
                                    }
                                )
                            }
                        }
                    }

                    if (browserHandlers.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.test_link_browsers, browserHandlers.size),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp)
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            browserHandlers.forEach { handler ->
                                TestLinkHandlerRow(
                                    handler = handler,
                                    canInspect = canInspectPackages,
                                    onInspect = { onInspectPackage(handler.packageName) },
                                    onDirectLaunch = {
                                        openUrlInComponent(
                                            context = context,
                                            rawUrl = res.normalizedUrl,
                                            packageName = handler.packageName,
                                            activityName = handler.activityName
                                        )
                                    }
                                )
                            }
                        }
                    }

                    if (genericUrlHandlers.isNotEmpty()) {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp)
                                .clickable { showGenericHandlers = !showGenericHandlers }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(
                                        R.string.test_link_other_handlers,
                                        genericUrlHandlers.size
                                    ),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(
                                    imageVector = if (showGenericHandlers) {
                                        Icons.Rounded.ExpandLess
                                    } else {
                                        Icons.Rounded.ExpandMore
                                    },
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        AnimatedVisibility(visible = showGenericHandlers) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                genericUrlHandlers.forEach { handler ->
                                    TestLinkHandlerRow(
                                        handler = handler,
                                        canInspect = canInspectPackages,
                                        onInspect = { onInspectPackage(handler.packageName) },
                                        onDirectLaunch = {
                                            openUrlInComponent(
                                                context = context,
                                                rawUrl = res.normalizedUrl,
                                                packageName = handler.packageName,
                                                activityName = handler.activityName
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TestLinkHandlerRow(
    handler: ResolvedLinkHandler,
    canInspect: Boolean,
    onInspect: () -> Unit,
    onDirectLaunch: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = Modifier
            .fillMaxWidth()
            .let { base ->
                if (canInspect) {
                    base.clickable(onClick = onInspect)
                } else {
                    base
                }
            }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 11.dp, bottom = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AppIcon(packageName = handler.packageName, size = 38.dp)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = handler.appLabel,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                LtrContent {
                    Text(
                        text = handler.packageName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (handler.activityName.isNotBlank() && !handler.isBrowser) {
                    val shortActivity = handler.activityName.substringAfterLast('.')
                    LtrContent {
                        Text(
                            text = shortActivity,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                val hasBadges = handler.isDefault ||
                    handler.matchedDomainEntry != null ||
                    handler.linkHandlingAllowed == false
                if (hasBadges) {
                    Spacer(Modifier.height(5.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (handler.isDefault) {
                            StatusPill(
                                text = stringResource(R.string.badge_default),
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        if (handler.matchedDomainEntry != null) {
                            DomainStatusPill(
                                entry = handler.matchedDomainEntry,
                                linkHandlingAllowed = handler.linkHandlingAllowed ?: true
                            )
                        } else if (handler.linkHandlingAllowed == false) {
                            StatusPill(
                                text = stringResource(R.string.domain_state_links_off),
                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            IconButton(onClick = onDirectLaunch) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = stringResource(R.string.test_link_direct_open, handler.appLabel),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            if (canInspect) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.padding(end = 6.dp)
                )
            }
        }
    }
}

@Composable
fun ImportSummaryDialog(
    summary: BackupImportSummary,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier
            .widthIn(max = AdaptiveLayoutInfo.MAX_SHEET_WIDTH)
            .imePadding(),
        title = { Text(stringResource(R.string.import_summary_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SummaryStatRow(
                    label = stringResource(R.string.import_summary_restored),
                    value = summary.restoredCount.toString()
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SummaryStatRow(
                    label = stringResource(R.string.import_summary_skipped_missing),
                    value = summary.skippedNotInstalled.toString()
                )
                if (summary.skippedInvalid > 0) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SummaryStatRow(
                        label = stringResource(R.string.import_summary_skipped_invalid),
                        value = summary.skippedInvalid.toString()
                    )
                }
                if (summary.failedCount > 0) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SummaryStatRow(
                        label = stringResource(R.string.import_summary_failed),
                        value = summary.failedCount.toString(),
                        isError = true
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text(stringResource(R.string.action_ok))
            }
        }
    )
}

@Composable
private fun SummaryStatRow(
    label: String,
    value: String,
    isError: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
fun ShellLogsDialog(
    logs: List<String>,
    onCopy: (String) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit
) {
    val windowHeightDp = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    val maxBoxHeight = (windowHeightDp * 0.45f).coerceIn(140.dp, 360.dp)
    val allLogs = if (logs.isEmpty()) {
        stringResource(R.string.logs_empty)
    } else {
        val divider = """

──────────

"""
        logs.joinToString(divider)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier
            .widthIn(max = AdaptiveLayoutInfo.MAX_SHEET_WIDTH)
            .imePadding(),
        title = { Text(stringResource(R.string.logs_title)) },
        text = {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxBoxHeight)
            ) {
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(12.dp)
                ) {
                    LtrContent {
                        Text(
                            text = allLogs,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onCopy(allLogs) }) {
                Text(stringResource(R.string.logs_copy))
            }
        },
        dismissButton = {
            Row {
                if (logs.isNotEmpty()) {
                    TextButton(onClick = onClear) {
                        Text(stringResource(R.string.action_clear))
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_close))
                }
            }
        }
    )
}

@Composable
fun CrashReportDialog(
    trace: String,
    onCopyAndDismiss: () -> Unit,
    onDismiss: () -> Unit
) {
    val windowHeightDp = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    val maxBoxHeight = (windowHeightDp * 0.45f).coerceIn(140.dp, 320.dp)
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier
            .widthIn(max = AdaptiveLayoutInfo.MAX_SHEET_WIDTH)
            .imePadding(),
        title = { Text(stringResource(R.string.crash_report_title)) },
        text = {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxBoxHeight)
            ) {
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(12.dp)
                ) {
                    LtrContent {
                        Text(
                            text = trace,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onCopyAndDismiss) {
                Text(stringResource(R.string.crash_report_copy_close))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        }
    )
}
