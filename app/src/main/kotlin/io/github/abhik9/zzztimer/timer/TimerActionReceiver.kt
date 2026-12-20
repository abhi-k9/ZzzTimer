package io.github.abhik9.zzztimer.timer

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import io.github.abhik9.zzztimer.EXTRA_DEADLINE
import io.github.abhik9.zzztimer.diagnostics.diagnostics
import io.github.abhik9.zzztimer.settings.SettingsStore
import io.github.abhik9.zzztimer.sleep.SleepService
import io.github.abhik9.zzztimer.sleepTimer
import io.github.abhik9.zzztimer.system.reportBlocked
import io.github.abhik9.zzztimer.system.vibrate

/**
 * Handles the notification actions. Not exported: only reachable through the app's own [PendingIntent]s.
 */
class TimerActionReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_EXTEND = "io.github.abhik9.zzztimer.timer.EXTEND"
        const val ACTION_REDUCE = "io.github.abhik9.zzztimer.timer.REDUCE"
        const val ACTION_STOP = "io.github.abhik9.zzztimer.timer.STOP"

        /** The notification has been removed by a timeout or the user, see [dismissIntent]. */
        private const val ACTION_DISMISSED = "io.github.abhik9.zzztimer.timer.DISMISSED"

        /** The timer ends soon, see [warningIntent]. */
        private const val ACTION_WARN = "io.github.abhik9.zzztimer.timer.WARN"

        private fun intent(context: Context, action: String) = Intent(context, TimerActionReceiver::class.java).setAction(action)

        /** A delayed tap or dismissal must belong to its original timer. Extras alone do not distinguish pending intents. */
        fun pendingIntent(context: Context, action: String, deadline: Long): PendingIntent = PendingIntent.getBroadcast(
            context,
            0,
            intent(context, action).setData("zzztimer:deadline/$deadline".toUri()).putExtra(EXTRA_DEADLINE, deadline),
            PendingIntent.FLAG_IMMUTABLE,
        )

        fun dismissIntent(context: Context, deadline: Long) = pendingIntent(context, ACTION_DISMISSED, deadline)

        /** Sent by the [WarningAlarm]. Its stable identity lets the next warning replace it. */
        fun warningIntent(context: Context, deadline: Long): PendingIntent = PendingIntent.getBroadcast(
            context,
            0,
            intent(context, ACTION_WARN).putExtra(EXTRA_DEADLINE, deadline),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        fun existingWarningIntent(context: Context): PendingIntent? = PendingIntent.getBroadcast(
            context,
            0,
            intent(context, ACTION_WARN),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE,
        )
    }

    override fun onReceive(context: Context, intent: Intent) {
        context.diagnostics.record { "notification: ${intent.action}" }
        val timer = context.sleepTimer()
        val deadline = intent.getLongExtra(EXTRA_DEADLINE, 0L)
        // A dismissal arrives after Android removes the display. Only the exact alarm starts the fade in this mode.
        if (intent.action == ACTION_DISMISSED) {
            timer.onDeadline(deadline)
            return
        }
        if (!timer.isRunning(deadline)) return
        when (intent.action) {
            ACTION_EXTEND -> context.reportBlocked(timer.extend())
            ACTION_REDUCE -> context.reportBlocked(timer.reduce())
            ACTION_STOP -> timer.stop()
            ACTION_WARN -> {
                val settings = SettingsStore.from(context)
                context.vibrate(settings.warningVibration)
                if (settings.shakeEnabled) SleepService.watch(context, deadline)
            }
        }
    }
}
