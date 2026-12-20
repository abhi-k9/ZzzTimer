package io.github.abhik9.zzztimer

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Looper
import android.os.SystemClock
import io.github.abhik9.zzztimer.automation.AutomationReceiver
import io.github.abhik9.zzztimer.core.Automation
import io.github.abhik9.zzztimer.core.Requirement
import io.github.abhik9.zzztimer.core.StartResult
import io.github.abhik9.zzztimer.diagnostics.DiagnosticsReport
import io.github.abhik9.zzztimer.diagnostics.diagnostics
import io.github.abhik9.zzztimer.settings.SettingsStore
import io.github.abhik9.zzztimer.widget.SleepWidget
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.time.Duration.Companion.minutes

/** Exercise Android entry points against the same notification, preferences and system clock. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TimerIntegrationTest {
    private val app = RuntimeEnvironment.getApplication()
    private val settings = SettingsStore.from(app)
    private val timer = app.sleepTimer()

    @Test
    fun delayedNotificationActionsCannotChangeReplacement() {
        timer.start(30.minutes)
        val notifications = app.getSystemService(NotificationManager::class.java)
        val old = notifications.activeNotifications.single().notification.actions
        assertEquals(3, old.size)
        val replacement = (timer.start(45.minutes) as StartResult.Started).timer
        old.forEach { it.actionIntent.send() }
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(replacement, timer.current())

        // Ensure the test actually delivers the pending intent and that a current Stop still works.
        notifications.activeNotifications.single().notification.actions.last().actionIntent.send()
        shadowOf(Looper.getMainLooper()).idle()
        assertNull(timer.current())
    }

    @Test
    @Config(sdk = [37])
    fun android17RequiresExactAccessAndReplacesTheDeadlineAlarm() {
        val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        assertEquals(StartResult.Blocked(Requirement.EXACT_ALARMS), timer.start(30.minutes))
        assertNull(timer.current())
        assertTrue(alarms.scheduledAlarms.isEmpty())

        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        timer.start(30.minutes)
        val replacement = (timer.start(45.minutes) as StartResult.Started).timer
        // Only the replacement's warning and deadline remain.
        val deadline = replacement.deadline
        assertEquals(
            listOf(deadline - 1.minutes.inWholeMilliseconds, deadline),
            alarms.scheduledAlarms.map { it.triggerAtMs }.sorted(),
        )
        timer.stop()
        assertTrue(alarms.scheduledAlarms.isEmpty())
    }

    @Test
    fun automationRejectsMalformedExtrasAndRespectsTheOffSwitch() {
        val receiver = AutomationReceiver()
        val request = Intent(Automation.ACTION_START)
        receiver.onReceive(app, request.putExtra(Automation.EXTRA_DURATION, "600"))
        assertNull(timer.current())
        settings.automationEnabled = false
        receiver.onReceive(app, request.putExtra(Automation.EXTRA_DURATION, 600L))
        assertNull(timer.current())

        settings.automationEnabled = true
        receiver.onReceive(app, request)
        val deadline = SystemClock.elapsedRealtime() + 10.minutes.inWholeMilliseconds
        assertEquals(deadline, timer.current()?.deadline)
        receiver.onReceive(app, Intent(Automation.ACTION_UPDATE).putExtra(Automation.EXTRA_DURATION, -60))
        assertEquals(deadline - 1.minutes.inWholeMilliseconds, timer.current()?.deadline)
        receiver.onReceive(app, Intent(Automation.ACTION_START))
        assertEquals(30.minutes, timer.remaining())
    }

    @Test
    @Suppress("DEPRECATION")
    fun onlyAutomationAcceptsBroadcastsFromOrdinaryApps() {
        val info = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_RECEIVERS)
        // AndroidX also exports its profile installer, gated by the system's DUMP permission.
        val public = info.receivers.orEmpty().filter { it.exported && it.permission != android.Manifest.permission.DUMP }
        assertEquals(listOf(AutomationReceiver::class.java.name), public.map { it.name })
        val widget = ComponentName(app, SleepWidget::class.java)
        assertFalse(app.packageManager.getReceiverInfo(widget, 0).exported)
    }

    @Test
    fun clearReportsFailureAndStillRemovesTheOtherLog() = runBlocking {
        val log = app.diagnostics
        settings.diagnosticsEnabled = true
        log.recordNow { "current entry" }
        // A non-empty directory at the rotation path makes deletion fail even on a privileged test host.
        val directory = File(app.noBackupFilesDir, "diagnostics")
        val blocked = File(directory, "diagnostics.1.log")
        assertTrue(blocked.mkdir())
        val child = File(blocked, "entry")
        assertTrue(child.createNewFile())
        assertFalse(log.clear())
        assertFalse(File(directory, "diagnostics.log").exists())
        assertTrue(child.delete())
        assertTrue(log.clear())
    }

    @Test
    fun diagnosticsExcludeProviderDetailsAndClearingWaitsForQueuedWrites() = runBlocking {
        settings.diagnosticsEnabled = true
        val log = app.diagnostics
        log.record { "first line\nsecond line" }
        log.warn("media operation failed", IllegalArgumentException("private-provider-message"))
        val output = ByteArrayOutputStream()
        log.export(output, DiagnosticsReport.header(app))
        val report = output.toString(Charsets.UTF_8.name())
        assertTrue(report.contains("first line second line"))
        assertTrue(report.contains("IllegalArgumentException"))
        assertFalse(report.contains("private-provider-message"))
        assertFalse(report.contains("bedtimeMinute"))
        log.record { "pending write" }
        assertTrue(log.clear())
        settings.diagnosticsEnabled = false
        log.record { "recording is off" }
        output.reset()
        log.export(output, "After clearing")
        assertEquals("After clearing\n--- Log ---\n", output.toString(Charsets.UTF_8.name()))
    }
}
