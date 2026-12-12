package io.github.abhik9.zzztimer.core

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ServiceLifecycleTest {

    private val lifecycle = ServiceLifecycle()

    @Test
    fun `stops when nothing keeps it running`() {
        assertTrue(lifecycle.canStop)
        lifecycle.onHold(inForeground = false)
        assertTrue(lifecycle.canStop)
    }

    @Test
    fun `a held service runs until released`() {
        lifecycle.onHold(inForeground = true)
        assertFalse(lifecycle.canStop)
        lifecycle.onRelease()
        assertTrue(lifecycle.canStop)
    }

    @Test
    fun `a held service fades out in the long foreground, then stops`() {
        lifecycle.onHold(inForeground = true)
        assertEquals(ForegroundMode.LONG, lifecycle.onDeadline(requested = true))
        assertFalse(lifecycle.held)
        lifecycle.onSleepStarted(deadline = 42)
        assertFalse(lifecycle.canStop)
        lifecycle.onSleepFinished(deadline = 42)
        assertTrue(lifecycle.canStop)
    }

    @Test
    fun `an alarm alone gets a short foreground, a notification timeout none`() {
        assertEquals(ForegroundMode.SHORT, lifecycle.onDeadline(requested = true))
        assertNull(lifecycle.onDeadline(requested = false))
    }

    @Test
    fun `a release during a sleep lets it finish`() {
        lifecycle.onHold(inForeground = true)
        lifecycle.onDeadline(requested = true)
        lifecycle.onSleepStarted(deadline = 42)
        lifecycle.onRelease()
        assertFalse(lifecycle.canStop)
        lifecycle.onSleepFinished(deadline = 42)
        assertTrue(lifecycle.canStop)
    }

    @Test
    fun `a new timer during a sleep keeps the service once the sleep is done`() {
        lifecycle.onDeadline(requested = true)
        lifecycle.onSleepStarted(deadline = 42)
        lifecycle.onHold(inForeground = true)
        lifecycle.onSleepFinished(deadline = 42)
        assertFalse(lifecycle.canStop)
    }

    @Test
    fun `watching keeps the service in the long foreground until the sleep is done`() {
        lifecycle.onWatch(deadline = 42)
        assertFalse(lifecycle.canStop)
        assertEquals(ForegroundMode.LONG, lifecycle.onDeadline(requested = false))
        lifecycle.onSleepStarted(deadline = 42)
        assertEquals(42L, lifecycle.watched)
        lifecycle.onSleepFinished(deadline = 42)
        assertNull(lifecycle.watched)
        assertTrue(lifecycle.canStop)
    }

    @Test
    fun `a shake before the deadline extends the watched timer only`() {
        lifecycle.onWatch(deadline = 42)
        assertEquals(ShakeAction.EXTEND, lifecycle.onShake(current = 42))
        assertTrue(lifecycle.canStop)
        lifecycle.onWatch(deadline = 42)
        assertEquals(ShakeAction.NONE, lifecycle.onShake(current = 99))
        assertEquals(ShakeAction.NONE, lifecycle.onShake(current = null))
    }

    @Test
    fun `a shake during the fade stops it`() {
        lifecycle.onWatch(deadline = 42)
        lifecycle.onDeadline(requested = true)
        lifecycle.onSleepStarted(deadline = 42)
        assertEquals(ShakeAction.STOP_SLEEP, lifecycle.onShake(current = null))
        // Once only.
        assertEquals(ShakeAction.NONE, lifecycle.onShake(current = null))
    }

    @Test
    fun `a shake from an earlier fade cannot replace a new timer`() {
        lifecycle.onWatch(deadline = 42)
        lifecycle.onSleepStarted(deadline = 42)
        assertEquals(ShakeAction.NONE, lifecycle.onShake(current = 99))
        assertNull(lifecycle.watched)
        assertFalse(lifecycle.canStop)
        lifecycle.onSleepFinished(deadline = 42)
        assertTrue(lifecycle.canStop)
    }

    @Test
    fun `an earlier fade finishing preserves the next watch`() {
        lifecycle.onSleepStarted(deadline = 42)
        lifecycle.onWatch(deadline = 99)
        lifecycle.onSleepFinished(deadline = 42)
        assertEquals(99L, lifecycle.watched)
        assertEquals(ShakeAction.EXTEND, lifecycle.onShake(current = 99))
    }

    @Test
    fun `a shake extends the watched timer while a different fade is running`() {
        lifecycle.onSleepStarted(deadline = 42)
        lifecycle.onWatch(deadline = 99)
        assertEquals(ShakeAction.EXTEND, lifecycle.onShake(current = 99))
    }

    @Test
    fun `disabling shakes does not release a held timer or interrupt a fade`() {
        lifecycle.onHold(inForeground = true)
        lifecycle.onWatch(deadline = 42)
        lifecycle.stopWatching()
        assertTrue(lifecycle.held)
        assertEquals(ShakeAction.NONE, lifecycle.onShake(current = 42))
        lifecycle.onWatch(deadline = 42)
        lifecycle.onDeadline(requested = true)
        lifecycle.onSleepStarted(deadline = 42)
        lifecycle.stopWatching()
        assertFalse(lifecycle.canStop)
        assertEquals(ShakeAction.NONE, lifecycle.onShake(current = null))
        lifecycle.onSleepFinished(deadline = 42)
        assertTrue(lifecycle.canStop)
    }

    @Test
    fun `watching ends with a release, a dismissal, or when it expires`() {
        lifecycle.onWatch(deadline = 42)
        lifecycle.onRelease()
        assertTrue(lifecycle.canStop)
        lifecycle.onWatch(deadline = 42)
        lifecycle.onWatchExpired(deadline = 42)
        assertTrue(lifecycle.canStop)
        lifecycle.onWatch(deadline = 42)
        lifecycle.onWatchExpired(deadline = 7)
        assertFalse(lifecycle.canStop)
        lifecycle.onWatchExpired(deadline = 42)
        assertTrue(lifecycle.canStop)
    }

    @Test
    fun `an expired watch lets a running sleep be stopped`() {
        lifecycle.onWatch(deadline = 42)
        lifecycle.onSleepStarted(deadline = 42)
        lifecycle.onWatchExpired(deadline = 42)
        assertEquals(ShakeAction.STOP_SLEEP, lifecycle.onShake(current = null))
    }

    @Test
    fun `duplicate deliveries keep the watch until both fades finish`() {
        lifecycle.onWatch(deadline = 42)
        lifecycle.onSleepStarted(deadline = 42)
        lifecycle.onSleepStarted(deadline = 42)
        lifecycle.onSleepFinished(deadline = 42)
        assertEquals(1, lifecycle.runningSleeps)
        assertEquals(42L, lifecycle.watched)
        lifecycle.onSleepFinished(deadline = 42)
        assertTrue(lifecycle.canStop)
        assertFailsWith<IllegalStateException> { lifecycle.onSleepFinished(deadline = 42) }
    }
}
