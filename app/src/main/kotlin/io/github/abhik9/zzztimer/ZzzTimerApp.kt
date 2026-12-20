package io.github.abhik9.zzztimer

import android.app.Application
import android.content.Context
import android.os.SystemClock
import io.github.abhik9.zzztimer.bedtime.BedtimeReceiver
import io.github.abhik9.zzztimer.control.requestControlsUpdate
import io.github.abhik9.zzztimer.core.DeviceClock
import io.github.abhik9.zzztimer.core.SleepTimer
import io.github.abhik9.zzztimer.core.Timer
import io.github.abhik9.zzztimer.diagnostics.DiagnosticsLog
import io.github.abhik9.zzztimer.diagnostics.diagnostics
import io.github.abhik9.zzztimer.settings.SettingsStore
import io.github.abhik9.zzztimer.timer.AndroidSleepTrigger
import io.github.abhik9.zzztimer.timer.TimerNotification
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

// Receivers, the service and the activity share a process. Carry the result of each operation to visible
// observers. A new observer reads the posted notification, which also survives process recreation.
private val timerUpdates = MutableSharedFlow<Timer?>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
internal val timerChanges = timerUpdates.asSharedFlow()

/** Extra holding a [io.github.abhik9.zzztimer.core.Timer.deadline], in intents and in the timer notification. */
internal const val EXTRA_DEADLINE = "io.github.abhik9.zzztimer.extra.DEADLINE"

private object SystemDeviceClock : DeviceClock {
    override fun wallMillis() = System.currentTimeMillis()
    override fun elapsedMillis() = SystemClock.elapsedRealtime()
}

/**
 * Entry point of all timer operations, wired to their Android implementations.
 * Cheap to create: the state lives in the system (notification, alarm) and the preferences.
 */
fun Context.sleepTimer(): SleepTimer {
    val context = applicationContext
    val settings = SettingsStore.from(context)
    val trigger = AndroidSleepTrigger.create(context)
    return SleepTimer(
        display = TimerNotification(context, trigger, settings),
        trigger = trigger,
        clock = SystemDeviceClock,
        settings = settings::timerSettings,
        onChange = { timer ->
            timerUpdates.tryEmit(timer)
            context.requestControlsUpdate(timer)
        },
        log = context.diagnostics,
    )
}

/** Prepares the channel and bedtime alarm even when a receiver starts the process before the activity opens. */
class ZzzTimerApp : Application() {

    /** Share one ordered writer across all entry points, scoped to this application's files and settings. */
    internal val diagnosticsLog by lazy {
        val settings = SettingsStore.from(this)
        DiagnosticsLog(noBackupFilesDir.resolve("diagnostics")) { settings.diagnosticsEnabled }
    }

    override fun onCreate() {
        super.onCreate()
        recordCrashes()
        TimerNotification.createChannel(this)
        // Its alarm is lost when the app is force stopped.
        BedtimeReceiver.schedule(this)
    }

    /** Crashes are recorded in the diagnostics log (when enabled), then handled as usual. */
    private fun recordCrashes() {
        val log = diagnostics
        val default = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                log.recordNow { "crash: ${error.javaClass.name}" }
            } finally {
                // The original exception must reach Android even when diagnostics fail.
                default?.uncaughtException(thread, error)
            }
        }
    }
}
