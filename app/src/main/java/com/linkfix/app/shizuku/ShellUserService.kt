/*
 * SPDX-FileCopyrightText: 2026 Mazen-V500 and LinkFix contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This file is part of LinkFix.
 * LinkFix is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 */

package com.linkfix.app.shizuku

import androidx.annotation.Keep
import com.linkfix.app.IShellService
import com.linkfix.app.security.InputValidator
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.system.exitProcess

/**
 * Privileged Shizuku UserService fallback.
 *
 * Executes only strictly allowlisted `pm` / `dumpsys` commands via direct argv
 * invocation (never `sh -c`) and caps returned output to stay safely under
 * Android's 1 MB Binder transaction limit.
 */
@Keep
class ShellUserService : IShellService.Stub() {

    companion object {
        private const val COMMAND_TIMEOUT_MS = 20_000L
        private const val READER_JOIN_MS = 3_000L
        private const val MAX_OUTPUT_CHARS = 384_000
    }

    override fun destroy() {
        exitProcess(0)
    }

    override fun exec(args: Array<String>?): String {
        if (args == null || !InputValidator.isAllowedCommand(args)) {
            return "__ERROR__:Command rejected by security policy"
        }

        var process: Process? = null
        return try {
            val proc = ProcessBuilder(args.toList())
                .redirectErrorStream(true)
                .start()
            process = proc

            val output = StringBuilder()
            val readerThread = Thread {
                runCatching {
                    BufferedReader(InputStreamReader(proc.inputStream, Charsets.UTF_8)).use { reader ->
                        var line: String?
                        while (reader.readLine().also { line = it } != null) {
                            val current = line ?: break
                            if (output.length + current.length + 1 <= MAX_OUTPUT_CHARS) {
                                output.append(current).append('\n')
                            }
                        }
                    }
                }
            }

            val exited = AtomicBoolean(false)
            val exitCodeRef = AtomicInteger(-1)
            val waitErrRef = AtomicReference<Throwable?>(null)

            val waitThread = Thread {
                try {
                    exitCodeRef.set(proc.waitFor())
                    exited.set(true)
                } catch (t: Throwable) {
                    waitErrRef.set(t)
                }
            }

            readerThread.start()
            waitThread.start()
            waitThread.join(COMMAND_TIMEOUT_MS)

            if (!exited.get()) {
                terminateProcess(proc)
                val err = waitErrRef.get()
                return if (err != null) {
                    "__ERROR__:${err.javaClass.simpleName}: ${err.message}"
                } else {
                    "__ERROR__:Command timed out"
                }
            }

            readerThread.join(READER_JOIN_MS)
            "__EXIT__:${exitCodeRef.get()}\n$output"
        } catch (e: Throwable) {
            if (e is InterruptedException) {
                Thread.currentThread().interrupt()
            }
            "__ERROR__:${e.javaClass.simpleName}: ${e.message}"
        } finally {
            process?.let { terminateProcess(it) }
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
