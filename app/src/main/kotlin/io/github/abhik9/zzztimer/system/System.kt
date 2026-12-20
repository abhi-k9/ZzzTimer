package io.github.abhik9.zzztimer.system

import android.app.ActivityManager
import android.app.AlarmManager
import android.app.PendingIntent
import android.app.usage.UsageStatsManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build.VERSION.SDK_INT
import android.os.Build.VERSION_CODES
import android.os.Build.VERSION_CODES.P
import android.os.Build.VERSION_CODES.S
import android.provider.Settings
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.core.net.toUri
import io.github.abhik9.zzztimer.R
import io.github.abhik9.zzztimer.core.Requirement
import io.github.abhik9.zzztimer.core.StartResult
import io.github.abhik9.zzztimer.diagnostics.diagnostics
import io.github.abhik9.zzztimer.sleep.MediaAccessService

/** Where the user can resolve a [Requirement]. */
fun Context.settingsIntent(requirement: Requirement): Intent = when (requirement) {
    Requirement.NOTIFICATIONS -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
    Requirement.EXACT_ALARMS ->
        if (SDK_INT >= S) {
            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, "package:$packageName".toUri())
        } else {
            appDetailsIntent()
        }
}

/**
 * Where the user grants Notification access to the [MediaAccessService], which lets ZzzTimer rewind the playing media:
 * its own screen, or the list of all the notification listeners.
 */
fun Context.mediaAccessSettingsIntents(): Array<Intent> {
    val listeners = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    return if (SDK_INT >= VERSION_CODES.R) {
        val detail = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, MediaAccessService.component(this).flattenToString())
        arrayOf(detail, listeners)
    } else {
        arrayOf(listeners)
    }
}

/** Whether exact alarms may be scheduled: since Android 12, only with the Alarms & reminders permission. */
fun Context.exactAlarmsAllowed(): Boolean = SDK_INT < S || getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

/**
 * Bedtime and the pre-fade warning may run late if exact access is unavailable or revoked mid-call.
 * The Android 17 playback deadline has stricter requirements and uses its own exact trigger.
 */
internal fun Context.scheduleReminder(type: Int, atMillis: Long, operation: PendingIntent) {
    val alarms = getSystemService(AlarmManager::class.java)
    if (exactAlarmsAllowed()) {
        try {
            alarms.setExactAndAllowWhileIdle(type, atMillis, operation)
            return
        } catch (e: SecurityException) {
            diagnostics.warn("reminder: exact alarm denied", e)
        }
    }
    try {
        alarms.setAndAllowWhileIdle(type, atMillis, operation)
    } catch (e: SecurityException) {
        diagnostics.warn("reminder: alarm denied", e)
    }
}

fun Context.appDetailsIntent(): Intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri())

/**
 * Starts the first of [intents] that can be started, or else the app details settings.
 */
fun Context.startSettings(vararg intents: Intent, start: (Intent) -> Unit = { startActivity(it) }) {
    for (intent in listOf(*intents, appDetailsIntent())) {
        try {
            start(intent)
            return
        } catch (e: ActivityNotFoundException) {
            diagnostics.warn("settings: no activity for ${intent.action}", e)
        } catch (e: SecurityException) {
            diagnostics.warn("settings: not allowed to start ${intent.action}", e)
        }
    }
}

/**
 * Whether the user restricted the app in the background (battery usage "Restricted", Samsung "Deep sleeping apps"…):
 * the system may then stop the timer's alarm or service, so that playback is never paused.
 */
fun Context.isBackgroundRestricted(): Boolean {
    if (SDK_INT >= P && getSystemService(ActivityManager::class.java).isBackgroundRestricted) return true
    return SDK_INT >= VERSION_CODES.R &&
        getSystemService(UsageStatsManager::class.java).appStandbyBucket == UsageStatsManager.STANDBY_BUCKET_RESTRICTED
}

@get:StringRes
val Requirement.title: Int
    get() = when (this) {
        Requirement.NOTIFICATIONS -> R.string.requirement_notifications_title
        Requirement.EXACT_ALARMS -> R.string.requirement_alarms_title
    }

@get:StringRes
val Requirement.explanation: Int
    get() = when (this) {
        Requirement.NOTIFICATIONS -> R.string.requirement_notifications_explanation
        Requirement.EXACT_ALARMS -> R.string.requirement_alarms_explanation
    }

fun Context.toast(@StringRes message: Int) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

/** Tells the user why a timer operation could not run, when it was [StartResult.Blocked]. */
fun Context.reportBlocked(result: StartResult?) {
    if (result is StartResult.Blocked) toast(result.requirement.title)
}
