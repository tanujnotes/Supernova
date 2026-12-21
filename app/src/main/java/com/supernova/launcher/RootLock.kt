package com.supernova.launcher

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

// The Root lock method (#599), as the reference launcher has: the power key
// sent through su turns the screen off, and unlike device admin it leaves
// biometric unlock on. su runs on a worker thread under a timeout, since the
// root app may hold it open on its own prompt; nothing asks for root until
// the user picks the method or the action runs.
object RootLock {
    enum class Result { OK, NO_ROOT, DENIED, TIMED_OUT }

    // The power key; `input` ships on every device.
    val LOCK_COMMAND = listOf("su", "-c", "input keyevent 26")

    // Asked once when Root is picked: does su run and grant?
    val TEST_COMMAND = listOf("su", "-c", "id")

    // Longer than a root app's own prompt countdown (Magisk's is 10 s).
    const val TIMEOUT_SECONDS = 15L

    private val worker = Executors.newSingleThreadExecutor { r ->
        Thread(r, "super-launcher-root").apply { isDaemon = true }
    }
    private val main by lazy { Handler(Looper.getMainLooper()) }
    private val shell = Shell()

    // Locks; says why in a short message when root won't. A press while su
    // is still waiting on the root app is dropped, not queued.
    fun lock(context: Context) {
        val app = context.applicationContext
        shell.runAsync(LOCK_COMMAND, worker) { result ->
            main.post { message(result)?.let { Toast.makeText(app, it, Toast.LENGTH_SHORT).show() } }
        }
    }

    // Runs `su -c id` once and hands the result back on the main thread;
    // false when a request is already waiting.
    fun test(onResult: (Result) -> Unit): Boolean =
        shell.runAsync(TEST_COMMAND, worker) { result -> main.post { onResult(result) } }

    fun message(result: Result): Int? = when (result) {
        Result.OK -> null
        Result.NO_ROOT -> R.string.root_unavailable
        Result.DENIED -> R.string.root_denied
        Result.TIMED_OUT -> R.string.root_timed_out
    }

    // The process side, apart from Android so tests can hand it a fake su.
    class Shell(
        private val timeoutSeconds: Long = TIMEOUT_SECONDS,
        private val start: (List<String>) -> Process = { ProcessBuilder(it).redirectErrorStream(true).start() }
    ) {
        private val busy = AtomicBoolean(false)

        fun runAsync(command: List<String>, executor: java.util.concurrent.Executor, done: (Result) -> Unit): Boolean {
            if (!busy.compareAndSet(false, true)) return false
            executor.execute {
                val result = try { run(command) } finally { busy.set(false) }
                done(result)
            }
            return true
        }

        // No su binary is no root; su that exits non-zero was refused (or
        // the command under it failed); no answer in time is a timeout, and
        // the process is killed so it can't linger.
        fun run(command: List<String>): Result {
            val process = try {
                start(command)
            } catch (_: IOException) {
                null
            } catch (_: SecurityException) {
                null
            } ?: return Result.NO_ROOT
            return try {
                runCatching { process.outputStream.close() }
                if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
                    Result.TIMED_OUT
                } else if (process.exitValue() == 0) {
                    Result.OK
                } else {
                    Result.DENIED
                }
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                Result.TIMED_OUT
            } finally {
                process.destroy()
            }
        }
    }
}
