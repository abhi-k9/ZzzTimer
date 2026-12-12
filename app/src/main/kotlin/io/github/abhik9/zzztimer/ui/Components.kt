package io.github.abhik9.zzztimer.ui

import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.text.format.DateFormat
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import io.github.abhik9.zzztimer.R
import java.util.Date
import java.util.TimeZone
import kotlin.math.roundToInt

@Composable
internal fun SectionHeader(@StringRes title: Int, modifier: Modifier = Modifier) = Text(
    text = stringResource(title),
    style = MaterialTheme.typography.titleSmall,
    color = MaterialTheme.colorScheme.primary,
    modifier = modifier
        .padding(start = 16.dp, top = 12.dp)
        .semantics { heading() },
)

/** A card holding a list of settings. */
@Composable
internal fun SettingsCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Card(
    modifier = modifier,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    content = content,
)

@Composable
internal fun settingsItemColors(): ListItemColors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)

@Composable
internal fun SettingsDivider(modifier: Modifier = Modifier) =
    HorizontalDivider(modifier = modifier, color = MaterialTheme.colorScheme.surfaceContainerHigh)

@Composable
internal fun WarningCard(@StringRes title: Int, @StringRes body: Int, onClick: () -> Unit, modifier: Modifier = Modifier) = Card(
    modifier = modifier,
    colors = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
    ),
) {
    Column(Modifier.padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 8.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(stringResource(body), style = MaterialTheme.typography.bodyMedium)
        TextButton(onClick = onClick, modifier = Modifier.align(Alignment.End)) {
            Text(stringResource(R.string.warning_action))
        }
    }
}

/**
 * A duration in whole minutes, localized by ICU, e.g. "1 hr, 30 min".
 */
@Composable
internal fun formatMinutes(minutes: Int): String = formatDuration(minutes, MeasureUnit.HOUR, MeasureUnit.MINUTE)

/**
 * A duration in whole seconds, localized by ICU, e.g. "45 sec" or "1 min".
 */
@Composable
internal fun formatSeconds(seconds: Int): String = formatDuration(seconds, MeasureUnit.MINUTE, MeasureUnit.SECOND)

/** Countdown ticks can reuse the same localized minute label until the next minute boundary. */
@Composable
private fun formatDuration(value: Int, large: MeasureUnit, small: MeasureUnit): String {
    val locale = LocalConfiguration.current.locales[0]
    val format = remember(locale) { MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.SHORT) }
    return remember(format, value, large, small) { format.formatParts(value, large, small) }
}

/** [value] [small] units, split into [large] units (worth 60 [small] units) and the rest, e.g. "1 hr, 30 min". */
private fun MeasureFormat.formatParts(value: Int, large: MeasureUnit, small: MeasureUnit): String {
    val whole = value / 60
    val rest = value % 60
    return when {
        whole == 0 -> format(Measure(rest, small))
        rest == 0 -> format(Measure(whole, large))
        else -> formatMeasures(Measure(whole, large), Measure(rest, small))
    }
}

/** Wrap whole choices so the last option stays discoverable at large font sizes. Each label is a tap target. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun <T> ChoiceRow(
    options: List<T>,
    selected: T,
    label: (T) -> Int,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) = FlowRow(
    modifier = modifier.fillMaxWidth().selectableGroup(),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    options.forEach { option ->
        val checked = selected == option
        Row(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .selectable(selected = checked, role = Role.RadioButton, onClick = { onSelect(option) }),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            RadioButton(selected = checked, onClick = null)
            Text(stringResource(label(option)), style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** The label and slider share the full row width so large text leaves room for the slider track. */
@Composable
internal fun SliderItem(
    @StringRes title: Int,
    @StringRes description: Int,
    value: Int,
    range: IntRange,
    step: Int,
    label: @Composable (Int) -> String,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) = ListItem(
    supportingContent = {
        Column {
            Text(stringResource(description))
            SettingSlider(title, value, range, step, label, onChange)
        }
    },
    colors = settingsItemColors(),
    modifier = modifier,
) { Text(stringResource(title)) }

/** Show the draft value while dragging and commit once on release, including when calibrating the shake detector. */
@Composable
internal fun SettingSlider(
    @StringRes title: Int,
    value: Int,
    range: IntRange,
    step: Int,
    label: @Composable (Int) -> String,
    onChange: (Int) -> Unit,
) {
    // Keep drag updates local. Preferences are written once at the end of the gesture.
    val slider = remember(value, range, step) {
        SliderState(
            value.toFloat(),
            steps = (range.last - range.first) / step - 1,
            trackRange = range.first.toFloat()..range.last.toFloat(),
        )
    }
    val currentLabel = label(slider.value.roundToInt())
    val name = stringResource(title)
    Column {
        Text(currentLabel, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Slider(
            state = slider,
            onValueChange = { slider.value = it },
            onValueChangeFinished = { onChange(slider.value.roundToInt()) },
            modifier = Modifier.semantics {
                contentDescription = name
                stateDescription = currentLabel
            },
        )
    }
}

/** The whole row owns the switch action so touch and accessibility users get a single target. */
@Composable
internal fun SwitchItem(
    @StringRes title: Int,
    @StringRes description: Int,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) = ListItem(
    supportingContent = { Text(stringResource(description)) },
    trailingContent = { Switch(checked = checked, onCheckedChange = null) },
    colors = settingsItemColors(),
    modifier = modifier.toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange),
) { Text(stringResource(title)) }

/** Format a recurring local time in the user's clock format. A fixed zone keeps today's DST gap out of the label. */
@Composable
internal fun formatTimeOfDay(minute: Int): String {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val use24Hours = DateFormat.is24HourFormat(context)
    return remember(minute, locale, use24Hours) {
        val format = DateFormat.getTimeFormat(context).apply { timeZone = TimeZone.getTimeZone("UTC") }
        format.format(Date(minute * 60_000L))
    }
}
