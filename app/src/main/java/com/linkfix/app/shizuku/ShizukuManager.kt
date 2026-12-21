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

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.DeadObjectException
import android.os.IBinder
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import com.linkfix.app.BuildConfig
import com.linkfix.app.IShellService
import com.linkfix.app.R
import com.linkfix.app.security.InputValidator
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku
import java.io.BufferedReader
import java.io.InputStreamReader
import java.lang.reflect.Method
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

sealed interface ShizukuStatus {
    data object Checking : ShizukuStatus
    data object NotInstalled : ShizukuStatus
    data object NotRunning : ShizukuStatus
    data object PermissionRequired : ShizukuStatus
    data object Connecting : ShizukuStatus
    data object Ready : ShizukuStatus
    data class Error(@StringRes val messageRes: Int, val detail: String? = null) : ShizukuStatus
}

data class ShellResult(
    val command: String,
    val exitCode: Int,
    val stdout: String,
    val stderr: String = ""
) {
    companion object {
        private val MUTATION_ERROR_LINE = Regex(
            """^(?:Error\b|Failure\b|Exception\b|SecurityException\b|IllegalArgumentException\b|""" +
                """IllegalStateException\b|Unknown package\b|Unknown command\b|Unknown option\b|""" +
                """Invalid\s+(?:state|user|package|domain|option|argument)\b|""" +
                """Not allowed\b|Permission denial\b|Failed to\b|Usage:)""",
            RegexOption.IGNORE_CASE
        )
    }

    val combinedOutput: String
        get() = listOf(stdout.trim(), stderr.trim())
            .filter { it.isNotEmpty() }
            .joinToString("\n")

    val isSuccess: Boolean
        get() = exitCode == 0

    /**
     * `pm` App Links mutation commands sometimes print `Error:` / `Unknown package`
     * while still exiting with status 0 on Android 12–17 OEM builds.
     */
    val hasMutationErrorOutput: Boolean
        get() = combinedOutput.lineSequence().any { line ->
            val trimmed = line.trim()
            trimmed.isNotEmpty() && MUTATION_ERROR_LINE.containsMatchIn(trimmed)
        }

    val isMutationSuccess: Boolean
        get() = exitCode == 0 && !hasMutationErrorOutput
}

class ShizukuManager(
    private val context: Context,
    initialLoggingEnabled: Boolean = false
) : ShellExecutor {

    companion object {
        const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
        private const val REQUEST_CODE_PERMISSION = 1001
        private const val COMMAND_TIMEOUT_MS = 20_000L
        private const val READER_JOIN_MS = 3_000L
        private const val SERVICE_BIND_TIMEOUT_MS = 4_000L
        private const val MAX_LOG_ENTRIES = 80
        private const val MAX_STREAM_CHARS = 6_000_000
    }

    private fun str(@StringRes id: Int, vararg args: Any): String {
        val localized = ContextCompat.getContextForLanguage(context)
        return if (args.isEmpty()) localized.getString(id) else localized.getString(id, *args)
    }

    private val _status = MutableStateFlow<ShizukuStatus>(ShizukuStatus.Checking)
    override val status: StateFlow<ShizukuStatus> = _status.asStateFlow()

    private val _commandLogs = MutableStateFlow<List<String>>(emptyList())
    override val commandLogs: StateFlow<List<String>> = _commandLogs.asStateFlow()

    @Volatile
    private var loggingEnabled: Boolean = initialLoggingEnabled

    @Volatile
    private var shellService: IShellService? = null

    @Volatile
    private var isBound = false
    private var started = false
    private val serviceLock = Any()
    private var pendingBind: CompletableDeferred<IShellService?>? = null

    private val newProcessMethod: Method? by lazy {
        runCatching {
            Shizuku::class.java.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java
            ).apply { isAccessible = true }
        }.getOrNull()
    }

    private val userServiceArgs by lazy {
        Shizuku.UserServiceArgs(
            ComponentName(context.packageName, ShellUserService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("shell_service")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            if (service != null && service.pingBinder()) {
                val iface = IShellService.Stub.asInterface(service)
                synchronized(serviceLock) {
                    shellService = iface
                    isBound = true
                    pendingBind?.complete(iface)
                    pendingBind = null
                }
                _status.value = ShizukuStatus.Ready
            } else {
                synchronized(serviceLock) {
                    pendingBind?.complete(null)
                    pendingBind = null
                }
                _status.value = ShizukuStatus.Error(R.string.error_shizuku_bind_failed)
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            synchronized(serviceLock) {
                shellService = null
                isBound = false
                pendingBind?.complete(null)
                pendingBind = null
            }
            if (newProcessMethod == null) {
                refreshStatus()
            }
        }
    }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshStatus()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        synchronized(serviceLock) {
            shellService = null
            isBound = false
            pendingBind?.complete(null)
            pendingBind = null
        }
        _status.value = ShizukuStatus.NotRunning
    }

    private val permissionResultListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == REQUEST_CODE_PERMISSION) {
                if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    onPermissionGranted()
                } else {
                    _status.value = ShizukuStatus.PermissionRequired
                }
            }
        }

    override fun start() {
        if (started) {
            refreshStatus()
            return
        }
        started = true
        runCatching {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
            Shizuku.addRequestPermissionResultListener(permissionResultListener)
        }
        refreshStatus()
    }

    override fun stop() {
        if (!started) return
        started = false
        runCatching {
            Shizuku.removeBinderReceivedListener(binderReceivedListener)
            Shizuku.removeBinderDeadListener(binderDeadListener)
            Shizuku.removeRequestPermissionResultListener(permissionResultListener)
        }
        unbindShellService()
    }

    override fun setLoggingEnabled(enabled: Boolean) {
        loggingEnabled = enabled
        if (!enabled) {
            _commandLogs.value = emptyList()
        }
    }

    override fun clearLogs() {
        _commandLogs.value = emptyList()
    }

    override fun appendLog(entry: String) {
        if (!loggingEnabled) return
        _commandLogs.update { current -> (listOf(entry) + current).take(MAX_LOG_ENTRIES) }
    }

    fun isShizukuInstalled(): Boolean {
        return try {
            context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
            true
        } catch (_: Throwable) {
            false
        }
    }

    override fun refreshStatus() {
        // Check binder reachability before checking the Shizuku package so Sui and
        // compatible Shizuku forks work without requiring moe.shizuku.privileged.api.
        val alive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!alive) {
            _status.value = if (isShizukuInstalled()) {
                ShizukuStatus.NotRunning
            } else {
                ShizukuStatus.NotInstalled
            }
            return
        }

        if (runCatching { Shizuku.isPreV11() }.getOrDefault(false)) {
            _status.value = ShizukuStatus.Error(R.string.error_shizuku_outdated)
            return
        }

        val granted = runCatching {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrElse {
            _status.value = ShizukuStatus.NotRunning
            return
        }

        if (!granted) {
            _status.value = ShizukuStatus.PermissionRequired
            return
        }

        onPermissionGranted()
    }

    private fun onPermissionGranted() {
        if (newProcessMethod != null) {
            _status.value = ShizukuStatus.Ready
            return
        }

        if (shellService != null && isBound) {
            _status.value = ShizukuStatus.Ready
        } else {
            bindShellService()
        }
    }

    override fun requestPermission() {
        val alive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!alive) {
            _status.value = ShizukuStatus.NotRunning
            return
        }
        try {
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                onPermissionGranted()
            } else {
                Shizuku.requestPermission(REQUEST_CODE_PERMISSION)
            }
        } catch (e: Throwable) {
            _status.value = ShizukuStatus.Error(
                R.string.error_shizuku_permission_request,
                e.message
            )
        }
    }

    private fun bindShellService(): CompletableDeferred<IShellService?> {
        synchronized(serviceLock) {
            shellService?.let { existing ->
                if (isBound) {
                    _status.value = ShizukuStatus.Ready
                    return CompletableDeferred(existing)
                }
            }
            pendingBind?.let { return it }
            val deferred = CompletableDeferred<IShellService?>()
            pendingBind = deferred
            if (_status.value !is ShizukuStatus.Ready) {
                _status.value = ShizukuStatus.Connecting
            }
            try {
                Shizuku.bindUserService(userServiceArgs, serviceConnection)
            } catch (e: Throwable) {
                pendingBind = null
                deferred.complete(null)
                _status.value = ShizukuStatus.Error(
                    R.string.error_shizuku_service_start,
                    e.message
                )
            }
            return deferred
        }
    }

    private fun unbindShellService() {
        synchronized(serviceLock) {
            if (isBound) {
                runCatching {
                    Shizuku.unbindUserService(userServiceArgs, serviceConnection, true)
                }
                isBound = false
                shellService = null
            }
            pendingBind?.complete(null)
            pendingBind = null
        }
    }

    /**
     * Executes an allowlisted command directly via argv (no `sh -c` shell interpreter).
     */
    override suspend fun runCommand(
        args: Array<String>,
        recordLog: Boolean
    ): Result<ShellResult> = withContext(Dispatchers.IO) {
        val displayCmd = InputValidator.formatCommandForLog(args)

        if (!InputValidator.isAllowedCommand(args)) {
            val err = SecurityException(str(R.string.error_command_rejected))
            appendLog("> $displayCmd\n[blocked] ${err.message}")
            return@withContext Result.failure(err)
        }

        val alive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!alive) {
            _status.value = ShizukuStatus.NotRunning
            val err = IllegalStateException(str(R.string.error_shizuku_stopped))
            appendLog("> $displayCmd\n[error] ${err.message}")
            return@withContext Result.failure(err)
        }

        val granted = runCatching {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        if (!granted) {
            _status.value = ShizukuStatus.PermissionRequired
            val err = SecurityException(str(R.string.shizuku_permission_title))
            appendLog("> $displayCmd\n[error] ${err.message}")
            return@withContext Result.failure(err)
        }

        var lastError: Throwable? = null

        // 1. Primary path: Shizuku.newProcess with direct argv and a no-arg waitFor() thread
        // (avoids ShizukuRemoteProcess IllegalArgumentException in timed waitFor on some devices).
        val method = newProcessMethod
        if (method != null) {
            val directAttempt = runViaNewProcess(method, args, displayCmd)
            if (directAttempt.isSuccess) {
                val res = directAttempt.getOrThrow()
                logResult(displayCmd, res, recordLog)
                return@withContext Result.success(res)
            } else {
                lastError = directAttempt.exceptionOrNull()
                appendLog("> $displayCmd\n[newProcess error] ${lastError?.javaClass?.simpleName}: ${lastError?.message}")
            }
        }

        // 2. Fallback path: bind ShellUserService lazily if newProcess is unavailable or failed.
        val service = shellService ?: withTimeoutOrNull(SERVICE_BIND_TIMEOUT_MS) {
            bindShellService().await()
        }
        if (service != null) {
            return@withContext try {
                val raw = service.exec(args)
                when {
                    raw.startsWith("__ERROR__:") -> {
                        val msg = raw.removePrefix("__ERROR__:")
                        appendLog("> $displayCmd\n[error] $msg")
                        Result.failure(RuntimeException(msg))
                    }
                    raw.startsWith("__EXIT__:") -> {
                        val firstNl = raw.indexOf('\n')
                        val code = if (firstNl > 0) {
                            raw.substring(9, firstNl).trim().toIntOrNull() ?: 0
                        } else {
                            0
                        }
                        val body = if (firstNl >= 0) raw.substring(firstNl + 1) else ""
                        val res = ShellResult(displayCmd, code, body)
                        logResult(displayCmd, res, recordLog)
                        Result.success(res)
                    }
                    else -> {
                        val res = ShellResult(displayCmd, 0, raw)
                        logResult(displayCmd, res, recordLog)
                        Result.success(res)
                    }
                }
            } catch (e: Throwable) {
                if (e is DeadObjectException) {
                    synchronized(serviceLock) {
                        shellService = null
                        isBound = false
                    }
                    refreshStatus()
                }
                appendLog("> $displayCmd\n[service exception] ${e.message}")
                Result.failure(e)
            }
        }

        Result.failure(
            lastError ?: IllegalStateException(str(R.string.error_shizuku_exec_failed))
        )
    }

    private fun logResult(displayCmd: String, res: ShellResult, recordLog: Boolean) {
        if (!loggingEnabled) return
        if (recordLog) {
            val preview = res.combinedOutput.take(300)
                .ifEmpty { str(R.string.log_no_output) }
            appendLog("> $displayCmd\n[exit=${res.exitCode}] $preview")
        } else {
            val lineCount = res.stdout.lineSequence().count()
            appendLog("> $displayCmd\n[exit=${res.exitCode}] ${str(R.string.log_line_count, lineCount)}")
        }
    }

    private fun runViaNewProcess(
        method: Method,
        args: Array<String>,
        displayCmd: String
    ): Result<ShellResult> {
        var activeProcess: Process? = null
        return try {
            val proc: Process = method.invoke(null, args, null, null) as? Process
                ?: return Result.failure(
                    IllegalStateException(str(R.string.error_shizuku_process_create))
                )
            activeProcess = proc

            val stdoutBuilder = StringBuilder()
            val stderrBuilder = StringBuilder()

            val stdoutThread = Thread {
                runCatching {
                    BufferedReader(InputStreamReader(proc.inputStream, Charsets.UTF_8)).use { reader ->
                        var line: String?
                        while (reader.readLine().also { line = it } != null) {
                            val current = line ?: break
                            if (stdoutBuilder.length + current.length + 1 <= MAX_STREAM_CHARS) {
                                stdoutBuilder.append(current).append('\n')
                            }
                        }
                    }
                }
            }

            val stderrThread = Thread {
                runCatching {
                    BufferedReader(InputStreamReader(proc.errorStream, Charsets.UTF_8)).use { reader ->
                        var line: String?
                        while (reader.readLine().also { line = it } != null) {
                            val current = line ?: break
                            if (stderrBuilder.length + current.length + 1 <= 64_000) {
                                stderrBuilder.append(current).append('\n')
                            }
                        }
                    }
                }
            }

            val exited = AtomicBoolean(false)
            val exitCodeRef = AtomicInteger(-1)
            val waitErrorRef = AtomicReference<Throwable?>(null)

            val waitThread = Thread {
                try {
                    val code = proc.waitFor()
                    exitCodeRef.set(code)
                    exited.set(true)
                } catch (t: Throwable) {
                    waitErrorRef.set(t)
                }
            }

            stdoutThread.start()
            stderrThread.start()
            waitThread.start()

            waitThread.join(COMMAND_TIMEOUT_MS)

            if (!exited.get()) {
                val waitErr = waitErrorRef.get()
                terminateProcess(proc)
                if (waitErr != null) {
                    return Result.failure(waitErr)
                }
                return Result.failure(
                    RuntimeException(str(R.string.error_command_timeout))
                )
            }

            stdoutThread.join(READER_JOIN_MS)
            stderrThread.join(READER_JOIN_MS)

            Result.success(
                ShellResult(
                    command = displayCmd,
                    exitCode = exitCodeRef.get(),
                    stdout = stdoutBuilder.toString(),
                    stderr = stderrBuilder.toString()
                )
            )
        } catch (e: Throwable) {
            if (e is InterruptedException) {
                Thread.currentThread().interrupt()
            }
            Result.failure(e.cause ?: e)
        } finally {
            activeProcess?.let { terminateProcess(it) }
        }
    }

    private fun terminateProcess(proc: Process) {
        runCatching { proc.destroy() }
        runCatching {
            if (proc.isAlive) {
                proc.destroyForcibly()
            }
        }
    }
}
