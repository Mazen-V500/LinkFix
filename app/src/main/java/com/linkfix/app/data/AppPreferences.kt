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

import android.content.Context
import androidx.annotation.StringRes
import androidx.core.content.edit
import com.linkfix.app.R
import java.util.Locale

enum class ThemeMode(val storageKey: String, @StringRes val labelRes: Int) {
    SYSTEM("system", R.string.theme_system),
    LIGHT("light", R.string.theme_light),
    DARK("dark", R.string.theme_dark);

    companion object {
        fun fromStorageKey(key: String?): ThemeMode {
            val normalized = key?.trim()?.lowercase(Locale.ROOT)
            return entries.firstOrNull { it.storageKey == normalized } ?: SYSTEM
        }
    }
}

enum class AppLanguage(val tag: String, val nativeName: String?) {
    SYSTEM("", null),
    EN("en", "English"),
    AR("ar", "العربية"),
    ZH_CN("zh-CN", "中文"),
    HI("hi", "हिन्दी"),
    ES("es", "Español"),
    FR("fr", "Français"),
    PT("pt", "Português"),
    RU("ru", "Русский");

    companion object {
        fun fromLanguageTags(tags: String?): AppLanguage {
            val primary = tags
                ?.split(',')
                ?.firstOrNull()
                ?.trim()
                ?.lowercase(Locale.ROOT)
                .orEmpty()
            if (primary.isEmpty()) return SYSTEM
            return when {
                primary.startsWith("zh") -> ZH_CN
                primary.startsWith("ar") -> AR
                primary.startsWith("hi") -> HI
                primary.startsWith("es") -> ES
                primary.startsWith("fr") -> FR
                primary.startsWith("pt") -> PT
                primary.startsWith("ru") -> RU
                primary.startsWith("en") -> EN
                else -> SYSTEM
            }
        }
    }
}

data class UserPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val shellLogsEnabled: Boolean = false,
    val hasCompletedOnboarding: Boolean = false
)

class AppPreferences(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun read(): UserPreferences {
        return UserPreferences(
            themeMode = ThemeMode.fromStorageKey(prefs.getString(KEY_THEME_MODE, null)),
            dynamicColor = prefs.getBoolean(KEY_DYNAMIC_COLOR, true),
            shellLogsEnabled = prefs.getBoolean(KEY_SHELL_LOGS_ENABLED, false),
            hasCompletedOnboarding = prefs.getBoolean(KEY_ONBOARDING_COMPLETED, false)
        )
    }

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit { putString(KEY_THEME_MODE, mode.storageKey) }
    }

    fun setDynamicColor(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_DYNAMIC_COLOR, enabled) }
    }

    fun setShellLogsEnabled(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_SHELL_LOGS_ENABLED, enabled) }
    }

    fun setOnboardingCompleted(completed: Boolean) {
        prefs.edit { putBoolean(KEY_ONBOARDING_COMPLETED, completed) }
    }

    companion object {
        private const val PREFS_NAME = "linkfix_prefs"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_DYNAMIC_COLOR = "dynamic_color"
        private const val KEY_SHELL_LOGS_ENABLED = "shell_logs_enabled"
        private const val KEY_ONBOARDING_COMPLETED = "onboarding_completed"
    }
}
