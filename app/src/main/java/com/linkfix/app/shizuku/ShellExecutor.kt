/*
 * SPDX-FileCopyrightText: Copyright (C) 2026 Mazen (Mazen-V500)
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This file is part of LinkFix.
 * LinkFix is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 */

package com.linkfix.app.shizuku

import kotlinx.coroutines.flow.StateFlow

/**
 * Abstraction over privileged Shizuku command execution so repositories and ViewModels
 * can be verified end-to-end against deterministic fake OEM executors in JVM/Robolectric tests.
 */
interface ShellExecutor {
    val status: StateFlow<ShizukuStatus>
    val commandLogs: StateFlow<List<String>>

    fun start()
    fun stop()
    fun refreshStatus()
    fun requestPermission()
    fun setLoggingEnabled(enabled: Boolean)
    fun clearLogs()
    fun appendLog(entry: String)
    suspend fun runCommand(
        args: Array<String>,
        recordLog: Boolean = true
    ): Result<ShellResult>
}
