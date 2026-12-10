package io.github.abhik9.zzztimer.core

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.toJavaDuration

/** Starting a timer automatically at bedtime, see [Bedtime]. */
object BedtimeSetting {
    /** 23:00, in minutes of the day. */
    const val DEFAULT_MINUTE = 23 * 60
    val range = 0 until 24 * 60

    /** Brings a stored or user provided value back into [range]. */
    fun sanitize(minute: Int): Int = minute.coerceIn(range)
}

/** What a [Bedtime] check does. */
data class BedtimeCheck(
    /** Whether to start a timer of the default duration now. */
    val startTimer: Boolean,
    /** When to check next. */
    val next: ZonedDateTime,
)

/**
 * Bedtime: from [startMinute] (of the day, local time) and for [window], media playing without a timer gets one. Checked
 * every [interval] during the window.
 */
class Bedtime(
    startMinute: Int,
    window: Duration = 3.hours,
    interval: Duration = 5.minutes,
) {
    private val bedtime = LocalTime.ofSecondOfDay(BedtimeSetting.sanitize(startMinute) * 60L)
    private val windowLength = window.toJavaDuration()
    private val checkInterval = interval.toJavaDuration()

    private data class Bedtimes(val previous: ZonedDateTime, val next: ZonedDateTime)

    /** Resolve each calendar date independently. A clock change can move a skipped bedtime into the following day. */
    private fun bedtimesAround(now: ZonedDateTime): Bedtimes {
        fun start(date: LocalDate) = date.atTime(bedtime).atZone(now.zone)
        val date = now.toLocalDate()
        val today = start(date)
        if (!now.isBefore(today)) return Bedtimes(today, start(date.plusDays(1)))
        val yesterday = start(date.minusDays(1))
        return if (now.isBefore(yesterday)) Bedtimes(start(date.minusDays(2)), yesterday) else Bedtimes(yesterday, today)
    }

    fun isWithin(now: ZonedDateTime): Boolean = now.isBefore(bedtimesAround(now).previous.plus(windowLength))

    /** The next start of a window, after [now]. */
    fun nextStart(now: ZonedDateTime): ZonedDateTime = bedtimesAround(now).next

    /** During a window, in an [interval] while it lasts; otherwise at the next start. */
    fun nextCheck(now: ZonedDateTime): ZonedDateTime = check(now, timerRunning = false, playing = false).next

    fun check(now: ZonedDateTime, timerRunning: Boolean, playing: Boolean): BedtimeCheck {
        val (previous, next) = bedtimesAround(now)
        val end = previous.plus(windowLength)
        if (!now.isBefore(end)) return BedtimeCheck(startTimer = false, next = next)
        val poll = now.plus(checkInterval)
        return BedtimeCheck(startTimer = playing && !timerRunning, next = if (poll.isBefore(end)) poll else next)
    }
}
