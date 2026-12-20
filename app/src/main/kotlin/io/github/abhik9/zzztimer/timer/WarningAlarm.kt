package io.github.abhik9.zzztimer.timer

import android.app.AlarmManager
import android.app.AlarmManager.ELAPSED_REALTIME_WAKEUP
import android.content.Context
import io.github.abhik9.zzztimer.system.scheduleReminder

/**
 * The alarm warning that a timer ends soon, see [io.github.abhik9.zzztimer.core.SleepTimer.isRunning]. Shared by every
 * [AndroidSleepTrigger].
 */
internal object WarningAlarm {

    /** Schedules the warning of the timer of [deadline] at [warnAt], or cancels it when `null`. */
    fun update(context: Context, deadline: Long, warnAt: Long?) {
        if (warnAt == null) return cancel(context)
        context.scheduleReminder(ELAPSED_REALTIME_WAKEUP, warnAt, TimerActionReceiver.warningIntent(context, deadline))
    }

    fun cancel(context: Context) {
        TimerActionReceiver.existingWarningIntent(context)?.let(context.getSystemService(AlarmManager::class.java)::cancel)
    }
}
