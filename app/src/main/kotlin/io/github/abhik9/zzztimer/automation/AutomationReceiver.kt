package io.github.abhik9.zzztimer.automation

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.abhik9.zzztimer.core.Automation
import io.github.abhik9.zzztimer.core.TimerCommand
import io.github.abhik9.zzztimer.diagnostics.diagnostics
import io.github.abhik9.zzztimer.settings.SettingsStore
import io.github.abhik9.zzztimer.sleepTimer
import io.github.abhik9.zzztimer.system.reportBlocked

/**
 * Receives the [Automation] broadcasts. Any app can send them, so:
 * - they can be disabled from the app settings,
 * - they only expose timer operations (no settings, no data),
 * - every input is validated and clamped.
 */
class AutomationReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (!SettingsStore.from(context).automationEnabled) return
        val command = try {
            intent.command()
        } catch (e: RuntimeException) {
            // Unparcelling data from another app may fail. Never turn a malformed request into a default start.
            context.diagnostics.warn("automation: invalid extras", e)
            return
        } ?: return
        context.diagnostics.record { "automation: $command" }
        context.reportBlocked(context.sleepTimer().execute(command))
    }

    /** Typed getters return the same fallback for an absent key and a wrong type. Only absence selects the default. */
    @Suppress("DEPRECATION")
    private fun Intent.command(): TimerCommand? {
        if (action != Automation.ACTION_START && action != Automation.ACTION_UPDATE) return Automation.parse(action, null)
        val key = Automation.EXTRA_DURATION
        if (!hasExtra(key)) return Automation.parse(action, null)
        val seconds = when (val value = extras?.get(key)) {
            is Long -> value
            is Int -> value.toLong()
            else -> return null
        }
        return Automation.parse(action, seconds)
    }
}
