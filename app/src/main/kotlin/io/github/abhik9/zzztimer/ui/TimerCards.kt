package io.github.abhik9.zzztimer.ui

import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.abhik9.zzztimer.R
import io.github.abhik9.zzztimer.core.DurationSetting
import io.github.abhik9.zzztimer.core.MAX_TIMER_DURATION
import io.github.abhik9.zzztimer.core.Timer
import io.github.abhik9.zzztimer.core.ceilMinutes
import io.github.abhik9.zzztimer.core.countdownSeconds
import io.github.abhik9.zzztimer.core.formatCountdown
import kotlinx.coroutines.delay
import java.util.Date
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private val PRESETS_MINUTES = listOf(15, 30, 45, 60, 90, 120)

/**
 * Updates the visible countdown on second boundaries. On resume, recompute from [timer]'s deadline to include
 * time spent off screen. Expiry is delivered independently by Android.
 * @param elapsedNow the `elapsedRealtime` clock.
 */
@Composable
private fun rememberRemaining(timer: Timer, elapsedNow: () -> Long): Duration {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val remaining by produceState((timer.deadline - elapsedNow()).milliseconds, timer.deadline, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = (timer.deadline - elapsedNow()).milliseconds
                if (!value.isPositive()) break
                val untilNextSecond = value.inWholeMilliseconds % 1_000
                delay(if (untilNextSecond > 0) untilNextSecond.milliseconds else 1.seconds)
            }
        }
    }
    return remaining
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TimerCard(state: MainUiState, actions: MainActions, elapsedNow: () -> Long, modifier: Modifier = Modifier) = Card(
    modifier = modifier,
    colors = if (state.timer != null) {
        CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        )
    } else {
        CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
    },
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val timer = state.timer
        if (timer == null) {
            Text(stringResource(R.string.timer_idle_title), style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.timer_idle_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            return@Column
        }
        val remaining = rememberRemaining(timer, elapsedNow)
        // Keep short timers, including the ten-second playback test, meaningful to screen readers.
        val timeLeft = if (remaining < 1.minutes) {
            formatSeconds(countdownSeconds(remaining).toInt())
        } else {
            formatMinutes(ceilMinutes(remaining))
        }
        val remainingDescription = stringResource(R.string.timer_remaining_description, timeLeft)
        val context = LocalContext.current
        val endsAt = remember(timer.endsAt) { DateFormat.getTimeFormat(context).format(Date(timer.endsAt)) }
        val increment = state.settings.minutes(DurationSetting.INCREMENT)
        val decrement = state.settings.minutes(DurationSetting.DECREMENT)

        val display = MaterialTheme.typography.displayLarge
        val countdownSize = remember(display.fontSize) {
            TextAutoSize.StepBased(minFontSize = 18.sp, maxFontSize = display.fontSize, stepSize = 1.sp)
        }
        Text(stringResource(R.string.timer_remaining), style = MaterialTheme.typography.labelLarge)
        Text(
            text = formatCountdown(remaining),
            style = display.copy(fontFeatureSettings = "tnum"),
            autoSize = countdownSize,
            maxLines = 1,
            // Keep the label available on focus without announcing every tick as a live region.
            modifier = Modifier.semantics { contentDescription = remainingDescription },
        )
        Text(stringResource(R.string.ends_at, endsAt), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(16.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilledTonalButton(onClick = actions::reduce, enabled = remaining > decrement.minutes) {
                Text(stringResource(R.string.action_reduce, decrement))
            }
            FilledTonalButton(onClick = actions::extend) { Text(stringResource(R.string.action_extend, increment)) }
            // Dynamic themes can give the card a much stronger background than a regular surface.
            val ink = MaterialTheme.colorScheme.onPrimaryContainer
            OutlinedButton(
                onClick = actions::stop,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = ink),
                border = BorderStroke(1.dp, ink),
            ) { Text(stringResource(R.string.action_stop)) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StartTimerCard(state: MainUiState, elapsedNow: () -> Long, onStart: (Int) -> Unit, modifier: Modifier = Modifier) = Card(
    modifier = modifier,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val running = state.timer != null
        Text(
            text = stringResource(if (running) R.string.start_timer_title_running else R.string.start_timer_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() },
        )
        // Scope the saved draft to this timer (or idle default). Countdown ticks and rotation preserve edits.
        val timer = state.timer
        val defaultMinutes = state.settings.minutes(DurationSetting.INITIAL)
        key(timer?.deadline ?: -defaultMinutes.toLong()) {
            val initial = remember { timer?.let { ceilMinutes((it.deadline - elapsedNow()).milliseconds) } ?: defaultMinutes }
            var hours by rememberSaveable { mutableStateOf((initial / 60).toString()) }
            var minutes by rememberSaveable { mutableStateOf((initial % 60).toString()) }
            val minutePart = minutes.toIntOrNull() ?: 0
            val total = (hours.toIntOrNull() ?: 0) * 60 + minutePart
            val maxMinutes = MAX_TIMER_DURATION.inWholeMinutes.toInt()
            val tooLong = total > maxMinutes
            val valid = minutePart < 60 && total in 1..maxMinutes
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PRESETS_MINUTES.forEach { preset ->
                    FilterChip(
                        selected = valid && total == preset,
                        onClick = {
                            hours = (preset / 60).toString()
                            minutes = (preset % 60).toString()
                        },
                        label = { Text(formatMinutes(preset)) },
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                DurationField(
                    value = hours,
                    label = stringResource(R.string.duration_hours),
                    onValueChange = { hours = it },
                    isError = tooLong,
                    imeAction = ImeAction.Next,
                    modifier = Modifier.weight(1f),
                )
                DurationField(
                    value = minutes,
                    label = stringResource(R.string.duration_minutes),
                    onValueChange = { minutes = it },
                    isError = minutePart >= 60 || tooLong,
                    imeAction = ImeAction.Done,
                    modifier = Modifier.weight(1f),
                )
            }
            if (minutePart >= 60 || tooLong) {
                Text(
                    text = if (minutePart >= 60) {
                        stringResource(R.string.duration_minute_range)
                    } else {
                        stringResource(R.string.duration_maximum, formatMinutes(maxMinutes))
                    },
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Button(onClick = { onStart(total) }, enabled = valid, modifier = Modifier.fillMaxWidth()) {
                val action = if (running) R.string.action_set else R.string.action_start
                Text(if (valid) stringResource(action, formatMinutes(total)) else stringResource(R.string.duration_choose))
            }
        }
    }
}

@Composable
private fun DurationField(
    value: String,
    label: String,
    onValueChange: (String) -> Unit,
    isError: Boolean,
    imeAction: ImeAction,
    modifier: Modifier = Modifier,
) = OutlinedTextField(
    value = value,
    onValueChange = { if (it.length <= 2 && it.all(Char::isDigit)) onValueChange(it) },
    label = { Text(label) },
    singleLine = true,
    isError = isError,
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = imeAction),
    modifier = modifier,
)
