/*
 * SPDX-FileCopyrightText: 2026 Mazen-V500 and LinkFix contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This file is part of LinkFix.
 * LinkFix is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 */

package com.linkfix.app

import android.app.Application
import android.content.Context

class LinkFixApplication : Application() {

    companion object {
        private const val PREFS_NAME = "linkfix_crash_prefs"
        private const val KEY_LAST_CRASH = "last_crash_trace"
        private const val MAX_TRACE_CHARS = 6000

        fun getLastCrash(context: Context): String? {
            return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_LAST_CRASH, null)
        }

        fun clearLastCrash(context: Context) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_LAST_CRASH)
                .apply()
        }
    }

    override fun onCreate() {
        super.onCreate()
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val trace = buildString {
                    append("Thread: ").append(thread.name).append('\n')
                    append(throwable.stackTraceToString())
                }.take(MAX_TRACE_CHARS)
                getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_LAST_CRASH, trace)
                    .commit()
            }
            previousHandler?.uncaughtException(thread, throwable)
        }
    }
}
