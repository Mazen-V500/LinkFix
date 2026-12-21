/*
 * SPDX-FileCopyrightText: Copyright (C) 2026 Mazen (Mazen-V500)
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This file is part of LinkFix.
 * LinkFix is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 */

package com.linkfix.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.automirrored.rounded.Launch
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumTopAppBar
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.linkfix.app.BuildConfig
import com.linkfix.app.R
import com.linkfix.app.data.AppLanguage
import com.linkfix.app.data.ThemeMode
import com.linkfix.app.data.UserPreferences
import com.linkfix.app.shizuku.ShizukuManager
import com.linkfix.app.ui.components.LINKFIX_LICENSE_URL
import com.linkfix.app.ui.components.LINKFIX_RELEASES_URL
import com.linkfix.app.ui.components.LINKFIX_REPO_URL
import com.linkfix.app.ui.components.LinkFixBrandMark
import com.linkfix.app.ui.components.LtrContent
import com.linkfix.app.ui.components.MazenBrandMark
import com.linkfix.app.ui.components.SHIZUKU_REPO_URL
import com.linkfix.app.ui.components.launchPackage
import com.linkfix.app.ui.components.openExternalHttpUrl
import com.linkfix.app.ui.theme.AdaptiveLayoutInfo
import com.linkfix.app.ui.theme.WindowWidthClass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    preferences: UserPreferences,
    currentLanguage: AppLanguage,
    canManageLinks: Boolean,
    hasApps: Boolean,
    isBusy: Boolean,
    logCount: Int,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onSelectTheme: (ThemeMode) -> Unit,
    onToggleDynamicColor: (Boolean) -> Unit,
    onToggleShellLogs: (Boolean) -> Unit,
    onSelectLanguage: (AppLanguage) -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onOpenLogs: () -> Unit,
    onOpenGuide: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
    widthClass: WindowWidthClass = WindowWidthClass.COMPACT,
    isCompactHeight: Boolean = false
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val topAppBarState = rememberTopAppBarState()
    val scrollBehavior = if (isCompactHeight) {
        TopAppBarDefaults.pinnedScrollBehavior(topAppBarState)
    } else {
        TopAppBarDefaults.exitUntilCollapsedScrollBehavior(topAppBarState)
    }
    var showThemeDialog by rememberSaveable { mutableStateOf(false) }
    var showLanguageDialog by rememberSaveable { mutableStateOf(false) }
    var shizukuCheckTick by remember { mutableIntStateOf(0) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                shizukuCheckTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val isShizukuLaunchable by produceState(initialValue = false, shizukuCheckTick) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                context.packageManager.getLaunchIntentForPackage(ShizukuManager.SHIZUKU_PACKAGE) != null
            }.getOrDefault(false)
        }
    }

    val launchFailedMsg = stringResource(R.string.error_launch_app_failed)
    val noUrlHandlerMsg = stringResource(R.string.test_link_no_handler)

    LaunchedEffect(isCompactHeight) {
        if (isCompactHeight) {
            topAppBarState.heightOffset = 0f
        }
    }

    if (showThemeDialog) {
        ThemePickerDialog(
            selected = preferences.themeMode,
            onSelect = { mode ->
                showThemeDialog = false
                onSelectTheme(mode)
            },
            onDismiss = { showThemeDialog = false }
        )
    }

    if (showLanguageDialog) {
        LanguagePickerDialog(
            selected = currentLanguage,
            onSelect = { lang ->
                showLanguageDialog = false
                onSelectLanguage(lang)
            },
            onDismiss = { showLanguageDialog = false }
        )
    }

    val topBarInsets = WindowInsets.safeDrawing.only(
        WindowInsetsSides.Top + WindowInsetsSides.Horizontal
    )

    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            val navIcon: @Composable () -> Unit = {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.action_back)
                    )
                }
            }
            val titleContent: @Composable () -> Unit = {
                Text(
                    text = stringResource(R.string.settings_title),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = FontWeight.SemiBold
                )
            }
            if (isCompactHeight) {
                TopAppBar(
                    scrollBehavior = scrollBehavior,
                    windowInsets = topBarInsets,
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer
                    ),
                    navigationIcon = navIcon,
                    title = titleContent
                )
            } else {
                MediumTopAppBar(
                    scrollBehavior = scrollBehavior,
                    windowInsets = topBarInsets,
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer
                    ),
                    navigationIcon = navIcon,
                    title = titleContent
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (isBusy) {
                LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = WindowWidthClass.MAX_CONTENT_WIDTH)
                        .fillMaxWidth()
                        .padding(horizontal = widthClass.horizontalPadding, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                // Appearance
                SettingsSection(title = stringResource(R.string.settings_section_appearance)) {
                    SettingsActionRow(
                        icon = Icons.Rounded.DarkMode,
                        title = stringResource(R.string.settings_theme_title),
                        subtitle = stringResource(preferences.themeMode.labelRes),
                        onClick = { showThemeDialog = true }
                    )
                    SettingsDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onToggleDynamicColor(!preferences.dynamicColor) }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ColorLens,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(16.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.settings_dynamic_color_title),
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Text(
                                text = stringResource(R.string.settings_dynamic_color_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(
                            checked = preferences.dynamicColor,
                            onCheckedChange = onToggleDynamicColor
                        )
                    }
                }

                // Language
                SettingsSection(title = stringResource(R.string.settings_section_language)) {
                    SettingsActionRow(
                        icon = Icons.Rounded.Language,
                        title = stringResource(R.string.settings_language_title),
                        subtitle = currentLanguage.nativeName ?: stringResource(R.string.language_system),
                        onClick = { showLanguageDialog = true }
                    )
                }

                // Backup & restore
                SettingsSection(title = stringResource(R.string.settings_section_backup)) {
                    val exportEnabled = canManageLinks && hasApps && !isBusy
                    val importEnabled = canManageLinks && !isBusy
                    SettingsActionRow(
                        icon = Icons.Rounded.Upload,
                        title = stringResource(R.string.action_export_backup),
                        subtitle = if (canManageLinks) {
                            stringResource(R.string.settings_export_subtitle)
                        } else {
                            stringResource(R.string.settings_requires_shizuku)
                        },
                        enabled = exportEnabled,
                        onClick = onExportBackup
                    )
                    SettingsDivider()
                    SettingsActionRow(
                        icon = Icons.Rounded.Download,
                        title = stringResource(R.string.action_import_backup),
                        subtitle = if (canManageLinks) {
                            stringResource(R.string.settings_import_subtitle)
                        } else {
                            stringResource(R.string.settings_requires_shizuku)
                        },
                        enabled = importEnabled,
                        onClick = onImportBackup
                    )
                }

                // Diagnostics
                SettingsSection(title = stringResource(R.string.settings_section_diagnostics)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onToggleShellLogs(!preferences.shellLogsEnabled) }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Terminal,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(16.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.settings_shell_logs_toggle_title),
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Text(
                                text = stringResource(R.string.settings_shell_logs_toggle_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(
                            checked = preferences.shellLogsEnabled,
                            onCheckedChange = onToggleShellLogs
                        )
                    }
                    AnimatedVisibility(visible = preferences.shellLogsEnabled) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            SettingsDivider()
                            SettingsActionRow(
                                icon = Icons.AutoMirrored.Rounded.Article,
                                title = stringResource(R.string.settings_view_shell_logs),
                                subtitle = if (logCount > 0) {
                                    stringResource(R.string.settings_logs_count, logCount)
                                } else {
                                    stringResource(R.string.settings_logs_subtitle)
                                },
                                onClick = onOpenLogs
                            )
                        }
                    }
                }

                // Shizuku
                SettingsSection(title = stringResource(R.string.settings_section_shizuku)) {
                    SettingsActionRow(
                        icon = Icons.AutoMirrored.Rounded.Launch,
                        title = stringResource(R.string.shizuku_open),
                        subtitle = stringResource(
                            if (isShizukuLaunchable) {
                                R.string.settings_open_shizuku_subtitle
                            } else {
                                R.string.settings_shizuku_not_installed
                            }
                        ),
                        enabled = isShizukuLaunchable,
                        onClick = {
                            if (!launchPackage(context, ShizukuManager.SHIZUKU_PACKAGE)) {
                                onShowMessage(launchFailedMsg)
                            }
                        }
                    )
                    SettingsDivider()
                    SettingsActionRow(
                        icon = Icons.Rounded.Code,
                        title = stringResource(R.string.settings_shizuku_repo_title),
                        subtitle = "RikkaApps/Shizuku",
                        forceLtrSubtitle = true,
                        isExternal = true,
                        onClick = {
                            if (!openExternalHttpUrl(context, SHIZUKU_REPO_URL)) {
                                onShowMessage(noUrlHandlerMsg)
                            }
                        }
                    )
                }

                // About & updates
                SettingsSection(title = stringResource(R.string.settings_section_about)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LinkFixBrandMark(size = 42.dp)
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            LtrContent {
                                Text(
                                    text = stringResource(
                                        R.string.about_version_format,
                                        BuildConfig.VERSION_NAME,
                                        BuildConfig.VERSION_CODE
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                MazenBrandMark(
                                    size = 15.dp,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = stringResource(R.string.about_credit),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    SettingsDivider(startPadding = 16.dp)
                    SettingsActionRow(
                        icon = Icons.AutoMirrored.Rounded.MenuBook,
                        title = stringResource(R.string.settings_user_guide_title),
                        subtitle = stringResource(R.string.settings_user_guide_subtitle),
                        onClick = onOpenGuide
                    )
                    SettingsDivider()
                    SettingsActionRow(
                        icon = Icons.Rounded.NewReleases,
                        title = stringResource(R.string.about_check_updates),
                        subtitle = stringResource(R.string.about_releases_subtitle),
                        isExternal = true,
                        onClick = {
                            if (!openExternalHttpUrl(context, LINKFIX_RELEASES_URL)) {
                                onShowMessage(noUrlHandlerMsg)
                            }
                        }
                    )
                    SettingsDivider()
                    SettingsActionRow(
                        icon = Icons.Rounded.Code,
                        title = stringResource(R.string.about_github_repo),
                        subtitle = "Mazen-V500/LinkFix",
                        forceLtrSubtitle = true,
                        showMazenSubtitleLogo = true,
                        isExternal = true,
                        onClick = {
                            if (!openExternalHttpUrl(context, LINKFIX_REPO_URL)) {
                                onShowMessage(noUrlHandlerMsg)
                            }
                        }
                    )
                    SettingsDivider()
                    SettingsActionRow(
                        icon = Icons.Rounded.Gavel,
                        title = stringResource(R.string.about_license_title),
                        subtitle = stringResource(R.string.about_license_value),
                        isExternal = true,
                        onClick = {
                            if (!openExternalHttpUrl(context, LINKFIX_LICENSE_URL)) {
                                onShowMessage(noUrlHandlerMsg)
                            }
                        }
                    )
                }

                Spacer(Modifier.height(12.dp))
                }
            }
        }
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
        )
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(content = content)
        }
    }
}

@Composable
private fun SettingsDivider(startPadding: Dp = 56.dp) {
    HorizontalDivider(
        modifier = Modifier.padding(start = startPadding, end = 16.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    )
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    enabled: Boolean = true,
    forceLtrSubtitle: Boolean = false,
    showMazenSubtitleLogo: Boolean = false,
    isExternal: Boolean = false,
    onClick: () -> Unit
) {
    val contentAlpha = if (enabled) 1f else 0.42f
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary.copy(alpha = contentAlpha)
        )
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                val subtitleColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha)
                if (forceLtrSubtitle) {
                    LtrContent {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            if (showMazenSubtitleLogo) {
                                MazenBrandMark(
                                    size = 14.dp,
                                    tint = subtitleColor
                                )
                            }
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = subtitleColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                } else {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = subtitleColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        if (isExternal) {
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f * contentAlpha),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun ThemePickerDialog(
    selected: ThemeMode,
    onSelect: (ThemeMode) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier
            .widthIn(max = AdaptiveLayoutInfo.MAX_SHEET_WIDTH)
            .imePadding(),
        title = { Text(stringResource(R.string.settings_theme_title)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                ThemeMode.entries.forEach { mode ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(mode) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = mode == selected,
                            onClick = { onSelect(mode) }
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = stringResource(mode.labelRes),
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
private fun LanguagePickerDialog(
    selected: AppLanguage,
    onSelect: (AppLanguage) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier
            .widthIn(max = AdaptiveLayoutInfo.MAX_SHEET_WIDTH)
            .imePadding(),
        title = { Text(stringResource(R.string.settings_language_title)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                AppLanguage.entries.forEach { language ->
                    val label = language.nativeName ?: stringResource(R.string.language_system)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(language) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = language == selected,
                            onClick = { onSelect(language) }
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
