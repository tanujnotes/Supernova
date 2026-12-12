package com.supernova.launcher

import com.supernova.launcher.RootLock.Result
import com.supernova.launcher.data.LockMethod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

class RootLockTest {
    // A stand-in for su: exits with code, or never answers when hangs.
    private class FakeProcess(private val code: Int, private val hangs: Boolean = false) : Process() {
        var destroyed = false
        override fun getOutputStream(): OutputStream = ByteArrayOutputStream()
        override fun getInputStream(): InputStream = ByteArrayInputStream(ByteArray(0))
        override fun getErrorStream(): InputStream = ByteArrayInputStream(ByteArray(0))
        override fun waitFor(): Int = code
        override fun waitFor(timeout: Long, unit: TimeUnit): Boolean = !hangs
        override fun exitValue(): Int = code
        override fun destroy() { destroyed = true }
    }

    private fun shell(process: () -> Process) = RootLock.Shell(timeoutSeconds = 1) { process() }

    @Test
    fun grantedSuLocks() {
        var ran: List<String>? = null
        val result = RootLock.Shell(1) { ran = it; FakeProcess(0) }.run(RootLock.LOCK_COMMAND)
        assertEquals(Result.OK, result)
        assertEquals(listOf("su", "-c", "input keyevent 26"), ran)
        assertNull(RootLock.message(result))
    }

    // No su binary: the process can't start.
    @Test
    fun noSuIsNoRoot() {
        val result = shell { throw IOException("Cannot run program \"su\": error=2") }.run(RootLock.LOCK_COMMAND)
        assertEquals(Result.NO_ROOT, result)
        assertEquals(R.string.root_unavailable, RootLock.message(result))
    }

    @Test
    fun refusedSuIsDenied() {
        val result = shell { FakeProcess(1) }.run(RootLock.TEST_COMMAND)
        assertEquals(Result.DENIED, result)
        assertEquals(R.string.root_denied, RootLock.message(result))
    }

    // The root app's prompt left unanswered: timed out, and su is killed.
    @Test
    fun unansweredPromptTimesOutAndKillsSu() {
        val process = FakeProcess(0, hangs = true)
        val result = shell { process }.run(RootLock.LOCK_COMMAND)
        assertEquals(Result.TIMED_OUT, result)
        assertTrue(process.destroyed)
        assertEquals(R.string.root_timed_out, RootLock.message(result))
    }

    // A second press while su still waits is dropped, not queued, so a
    // pending prompt can't stack up locks.
    @Test
    fun pressWhileWaitingIsDropped() {
        val queued = mutableListOf<Runnable>()
        val executor = Executor { queued += it }
        val results = mutableListOf<Result>()
        val shell = shell { FakeProcess(0) }
        assertTrue(shell.runAsync(RootLock.LOCK_COMMAND, executor) { results += it })
        assertFalse(shell.runAsync(RootLock.LOCK_COMMAND, executor) { results += it })
        assertEquals(1, queued.size)
        queued.removeAt(0).run()
        assertEquals(listOf(Result.OK), results)
        // Once it has answered, the next press runs again.
        assertTrue(shell.runAsync(RootLock.LOCK_COMMAND, executor) { results += it })
    }

    // A failed run frees the shell too, so a missing su doesn't jam it.
    @Test
    fun failureFreesTheShell() {
        val shell = shell { throw IOException("no su") }
        val results = mutableListOf<Result>()
        assertTrue(shell.runAsync(RootLock.LOCK_COMMAND, Executor { it.run() }) { results += it })
        assertTrue(shell.runAsync(RootLock.LOCK_COMMAND, Executor { it.run() }) { results += it })
        assertEquals(listOf(Result.NO_ROOT, Result.NO_ROOT), results)
    }

    // Root is stored and read back by name, and an unknown name falls back
    // to the accessibility service.
    @Test
    fun rootMethodParses() {
        assertEquals(LockMethod.ROOT, LockMethod.Names.parse("ROOT"))
        assertEquals(LockMethod.ACCESSIBILITY, LockMethod.Names.parse("SOMETHING_ELSE"))
    }
}
