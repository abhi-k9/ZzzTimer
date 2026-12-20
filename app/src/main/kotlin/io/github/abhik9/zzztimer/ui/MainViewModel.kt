package io.github.abhik9.zzztimer.ui

import android.app.Application
import android.app.UiModeManager
import android.net.Uri
import android.os.Build.VERSION.SDK_INT
import android.os.Build.VERSION_CODES.S
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.abhik9.zzztimer.R
import io.github.abhik9.zzztimer.bedtime.BedtimeReceiver
import io.github.abhik9.zzztimer.core.DurationSetting
import io.github.abhik9.zzztimer.core.Requirement
import io.github.abhik9.zzztimer.core.StartResult
import io.github.abhik9.zzztimer.core.Timer
import io.github.abhik9.zzztimer.core.TimerEndTest
import io.github.abhik9.zzztimer.core.WarningSetting
import io.github.abhik9.zzztimer.core.WarningVibration
import io.github.abhik9.zzztimer.diagnostics.DiagnosticsReport
import io.github.abhik9.zzztimer.diagnostics.diagnostics
import io.github.abhik9.zzztimer.settings.SettingsStore
import io.github.abhik9.zzztimer.settings.ThemeMode
import io.github.abhik9.zzztimer.settings.UserSettings
import io.github.abhik9.zzztimer.sleep.MediaAccessService
import io.github.abhik9.zzztimer.sleepTimer
import io.github.abhik9.zzztimer.system.exactAlarmsAllowed
import io.github.abhik9.zzztimer.system.isBackgroundRestricted
import io.github.abhik9.zzztimer.system.toast
import io.github.abhik9.zzztimer.system.vibrate
import io.github.abhik9.zzztimer.timerChanges
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.minutes

/** Everything the screen needs for one render. The countdown derives its remaining time from [Timer.deadline]. */
@Immutable
data class MainUiState(
    /** The running timer, `null` when there is none. */
    val timer: Timer? = null,
    val settings: UserSettings = UserSettings(),
    /** What prevents a timer from running, `null` when nothing does. */
    val missingRequirement: Requirement? = null,
    /** Material You colors extracted from the wallpaper, since Android 12. */
    val dynamicColorAvailable: Boolean = SDK_INT >= S,
    /** Size of the recorded diagnostics log, in bytes. */
    val diagnosticsLogBytes: Long = 0,
    /** Whether Notification access is granted, which lets ZzzTimer rewind the playing media. */
    val mediaAccess: Boolean = false,
    /** Whether the app is restricted in the background, which may keep the timer from pausing playback. */
    val backgroundRestricted: Boolean = false,
    /** Whether the warning that a timer ends soon comes on time: it needs exact alarms. */
    val warningOnTime: Boolean = true,
) {
    /** Whether the user is warned that a timer ends soon. */
    val warns: Boolean get() = WarningSetting.enabled(settings.warningVibration, settings.shakeEnabled)
}

/** Handles screen actions and combines Android state into snapshots that [MainActivity] collects while visible. */
class MainViewModel(application: Application) : AndroidViewModel(application), MainActions {

    private val settings = SettingsStore.from(application)
    private val timer = application.sleepTimer()
    private val diagnostics = application.diagnostics

    private val refreshes = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val permissions = refreshes.onSubscription { emit(Unit) }.map { readPermissions() }

    // Timer broadcasts and other controls can run while the screen is closed. Read the notification when collection
    // starts or the activity resumes. Between those reads, use the timer supplied by each operation.
    private val visibleTimer = merge(
        timerChanges.onSubscription { emit(timer.current()) },
        refreshes.map { timer.current() },
    )

    /** Initially null until settings, permissions, the posted timer and log size have all been read. */
    val state: StateFlow<MainUiState?> = combine(permissions, settings.changes, visibleTimer, diagnostics.sizes) {
            system,
            preferences,
            current,
            bytes,
        ->
        system.copy(settings = preferences, timer = current, diagnosticsLogBytes = bytes)
    }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), null)

    private val blockedRequirements = Channel<Requirement>(Channel.CONFLATED)

    /** One-shot requests to open a permission prompt. Re-rendering [state] must not relaunch the prompt. */
    val blocked: Flow<Requirement> = blockedRequirements.receiveAsFlow()

    private fun readPermissions() = MainUiState(
        missingRequirement = timer.missingRequirement(),
        mediaAccess = MediaAccessService.isGranted(getApplication<Application>()),
        backgroundRestricted = getApplication<Application>().isBackgroundRestricted(),
        warningOnTime = getApplication<Application>().exactAlarmsAllowed(),
    )

    /** Re-reads the timer and the permissions right away, e.g. when coming back from the system settings. */
    fun refresh() {
        refreshes.tryEmit(Unit)
    }

    private inline fun perform(operation: () -> StartResult?) {
        val result = operation()
        if (result is StartResult.Blocked) {
            blockedRequirements.trySend(result.requirement)
            refresh()
        }
    }

    override fun start(minutes: Int) = perform { timer.start(minutes.minutes) }

    override fun stop() = perform {
        timer.stop()
        null
    }

    override fun extend() = perform(timer::extend)

    override fun reduce() = perform(timer::reduce)

    override fun setMinutes(setting: DurationSetting, minutes: Int) = perform {
        settings.setMinutes(setting, minutes)
        // Refresh the notification actions ("+N", "−N") of a running timer.
        if (setting != DurationSetting.INITIAL) timer.refresh() else null
    }

    override fun testTimerEnd() = perform {
        timer.start(TimerEndTest.DURATION).also { result ->
            if (result is StartResult.Started) settings.testDeadline = result.timer.deadline
        }
    }

    // Re-arms the warning of a running timer.
    override fun setWarningVibration(vibration: WarningVibration) = perform {
        settings.warningVibration = vibration
        timer.refresh()
    }

    override fun setWarningMinutes(minutes: Int) = perform {
        settings.warningMinutes = minutes
        timer.refresh()
    }

    override fun testVibration() = getApplication<Application>().vibrate(settings.warningVibration)

    override fun setShakeEnabled(enabled: Boolean) = perform {
        settings.shakeEnabled = enabled
        timer.refresh()
    }

    override fun setShakeLevel(level: Int) {
        settings.shakeLevel = level
    }

    override fun setBedtimeEnabled(enabled: Boolean) {
        settings.bedtimeEnabled = enabled
        BedtimeReceiver.schedule(getApplication())
    }

    override fun setBedtimeMinute(minute: Int) {
        settings.bedtimeMinute = minute
        BedtimeReceiver.schedule(getApplication())
    }

    override fun setFadeSeconds(seconds: Int) {
        settings.fadeSeconds = seconds
    }

    override fun setThemeMode(mode: ThemeMode) {
        settings.themeMode = mode
        // Since Android 12 the system persists a per-app night mode, applied to every window (which are recreated).
        if (SDK_INT >= S) {
            getApplication<Application>().getSystemService(UiModeManager::class.java).setApplicationNightMode(mode.nightMode)
        }
    }

    override fun setDynamicColor(enabled: Boolean) {
        settings.dynamicColor = enabled
    }

    override fun setAutomationEnabled(enabled: Boolean) {
        settings.automationEnabled = enabled
    }

    override fun setDiagnosticsEnabled(enabled: Boolean) {
        // Recorded while enabled, so that both ends of a recording session are in the log.
        if (enabled) settings.diagnosticsEnabled = true
        diagnostics.record { "diagnostics: enabled=$enabled" }
        if (!enabled) settings.diagnosticsEnabled = false
    }

    override fun clearDiagnostics() {
        viewModelScope.launch {
            if (!diagnostics.clear()) getApplication<Application>().toast(R.string.diagnostics_clear_failed)
        }
    }

    /** Writes the diagnostics header and log to [destination], a document picked by the user. */
    fun exportDiagnostics(destination: Uri) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val exported = withContext(Dispatchers.IO) {
                try {
                    val output = checkNotNull(app.contentResolver.openOutputStream(destination, "wt")) { "No output stream" }
                    output.use { diagnostics.export(it, DiagnosticsReport.header(app)) }
                    true
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    diagnostics.warn("diagnostics: export failed", e)
                    false
                }
            }
            app.toast(if (exported) R.string.diagnostics_exported else R.string.diagnostics_export_failed)
        }
    }
}

private val ThemeMode.nightMode: Int
    get() = when (this) {
        ThemeMode.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
        ThemeMode.LIGHT -> UiModeManager.MODE_NIGHT_NO
        ThemeMode.DARK -> UiModeManager.MODE_NIGHT_YES
    }
