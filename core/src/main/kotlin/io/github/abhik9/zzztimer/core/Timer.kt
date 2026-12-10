package io.github.abhik9.zzztimer.core

import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * The two device clocks a timer relies on.
 */
interface DeviceClock {
    /** Milliseconds since the epoch. A clock correction changes this value. The time zone affects how it is displayed. */
    fun wallMillis(): Long

    /** Monotonic time since boot, in milliseconds, including deep sleep. */
    fun elapsedMillis(): Long
}

/**
 * A running timer.
 *
 * @property deadline end of the timer on the monotonic [DeviceClock.elapsedMillis] timeline: immune to wall clock
 * changes, it decides when the sleep is triggered.
 * @property endsAt end of the timer on the [DeviceClock.wallMillis] timeline, for display purposes only.
 */
data class Timer(val deadline: Long, val endsAt: Long) {
    fun remaining(clock: DeviceClock): Duration = (deadline - clock.elapsedMillis()).milliseconds
}
