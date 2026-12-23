package com.cehome.app.ui

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import com.ce.kit.ui.CeLeaving
import kotlin.math.roundToInt
import com.ce.kit.ui.PlaceIcon
import com.ce.kit.ui.PaletteIcon
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.ce.kit.ui.AccentButton
import com.ce.kit.ui.GlassSheet
import com.ce.kit.ui.GlassTextField
import com.ce.kit.ui.SegmentedControl
import com.ce.kit.ui.SelectableChip
import com.ce.kit.ui.SoftButton
import com.ce.kit.ui.Stepper
import com.ce.kit.ui.WheelPicker
import com.ce.kit.ui.glass.GlassSlider
import com.cehome.app.CehomeApp
import com.cehome.app.R
import com.cehome.app.home.LightColor
import com.cehome.app.home.Room
import com.cehome.app.hub.HubLink
import com.cehome.app.hub.HubMode
import com.cehome.app.routines.ALL_DAYS
import com.cehome.app.routines.Condition
import com.cehome.app.routines.DeviceRef
import com.cehome.app.routines.DeviceState
import com.cehome.app.routines.LightMode
import com.cehome.app.routines.Routine
import com.cehome.app.routines.RoutineText
import com.cehome.app.routines.Starter
import com.cehome.app.routines.Step
import com.cehome.app.routines.TimeOfDay
import java.time.LocalDate

// The sheets of the routine screen: choosing what to add, and editing a "when", a condition or a step.

/** A sheet with a title, its controls and, at the bottom, Remove (when editing) and the main button. */
@Composable
private fun EditSheet(
    title: String,
    onDismiss: () -> Unit,
    confirm: String? = null,
    confirmEnabled: Boolean = true,
    onConfirm: () -> Unit = {},
    onRemove: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    GlassSheet(onDismissed = onDismiss, paneTitle = title, expandable = true) {
        Column(Modifier.padding(horizontal = 20.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            content()
            if (confirm != null || onRemove != null) Row(verticalAlignment = Alignment.CenterVertically) {
                if (onRemove != null) SoftButton(stringResource(R.string.remove), onRemove, contentColor = MaterialTheme.colorScheme.error)
                Spacer(Modifier.weight(1f))
                if (confirm != null) AccentButton(confirm, onConfirm, enabled = confirmEnabled)
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun Label(text: String) = Text(text, style = MaterialTheme.typography.titleSmall)

@Composable
private fun Note(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chips(content: @Composable () -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }

@Composable
private fun <T> Choice(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) = Chips {
    options.forEach { (value, label) -> SelectableChip(label, value == selected, { onSelect(value) }) }
}

// --- Times ---

@Composable
private fun TimeWheels(minutes: Int, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        WheelPicker((0..23).toList(), minutes / 60, { onChange(it * 60 + minutes % 60) }, { "%02d".format(it) },
            stringResource(R.string.hour), stringResource(R.string.later), stringResource(R.string.earlier), Modifier.width(80.dp))
        Text(":", style = MaterialTheme.typography.headlineMedium)
        WheelPicker((0..59).toList(), minutes % 60, { onChange(minutes / 60 * 60 + it) }, { "%02d".format(it) },
            stringResource(R.string.minute), stringResource(R.string.later), stringResource(R.string.earlier), Modifier.width(80.dp))
    }
}

@Composable
private fun OffsetStepper(offset: Int, onChange: (Int) -> Unit) {
    val context = LocalContext.current
    val label = when {
        offset < 0 -> context.getString(R.string.minutes_before, -offset)
        offset > 0 -> context.getString(R.string.minutes_after, offset)
        else -> context.getString(R.string.on_the_dot)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.offset), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Stepper(offset / 5, { onChange(it * 5) }, -24..24, label)
    }
}

/** A clock time or the sun ± minutes. */
@Composable
private fun TimePoint(time: TimeOfDay, onChange: (TimeOfDay) -> Unit) {
    val index = when { time is TimeOfDay.Clock -> 0; (time as TimeOfDay.Sun).rise -> 1; else -> 2 }
    SegmentedControl(
        listOf(stringResource(R.string.kind_clock), stringResource(R.string.noun_sunrise_cap), stringResource(R.string.noun_sunset_cap)),
        index,
        { i ->
            onChange(when (i) { 0 -> TimeOfDay.Clock((time as? TimeOfDay.Clock)?.minutes ?: (22 * 60)); 1 -> TimeOfDay.Sun(true, (time as? TimeOfDay.Sun)?.offset ?: 0); else -> TimeOfDay.Sun(false, (time as? TimeOfDay.Sun)?.offset ?: 0) })
        },
        Modifier.fillMaxWidth(),
    )
    when (time) {
        is TimeOfDay.Clock -> TimeWheels(time.minutes) { onChange(TimeOfDay.Clock(it)) }
        is TimeOfDay.Sun -> OffsetStepper(time.offset) { onChange(time.copy(offset = it)) }
    }
}

@Composable
private fun DaysChips(days: Set<Int>, onChange: (Set<Int>) -> Unit) {
    val context = LocalContext.current
    // One letter each, so the seven days fit on one line on any phone; TalkBack says the whole name.
    androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        (1..7).forEach { d -> DayDot(RoutineText.dayLetter(context, d), RoutineText.dayName(context, d), d in days, Modifier.weight(1f)) { onChange(if (d in days) (days - d).ifEmpty { days } else days + d) } }
    }
    Choice(listOf(ALL_DAYS to stringResource(R.string.days_all), (1..5).toSet() to stringResource(R.string.days_weekdays), setOf(6, 7) to stringResource(R.string.days_weekend)), days, onChange)
}

@Composable
private fun DayDot(letter: String, name: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = com.ce.kit.ui.theme.LocalSkin.current.shape(androidx.compose.foundation.shape.CircleShape)
    androidx.compose.foundation.layout.Box(
        modifier.height(40.dp).clip(shape)
            .background(com.ce.kit.ui.animatedFill(if (selected) colors.primary else colors.surface.copy(alpha = 0.5f)))
            .border(1.dp, if (selected) colors.primary else colors.outline, shape)
            .selectable(selected = selected, role = Role.Checkbox, onClick = onClick)
            .semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) { Text(letter, style = MaterialTheme.typography.labelLarge, color = if (selected) colors.onPrimary else colors.onSurfaceVariant) }
}

/** A day of the year (MMdd) with two wheels. */
@Composable
private fun DayOfYear(mmdd: Int, onChange: (Int) -> Unit) {
    val context = LocalContext.current
    val month = mmdd / 100
    val day = mmdd % 100
    val days = LocalDate.of(2000, month, 1).lengthOfMonth()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        WheelPicker((1..days).toList(), day.coerceAtMost(days), { onChange(month * 100 + it) }, { "$it" },
            stringResource(R.string.day), stringResource(R.string.later), stringResource(R.string.earlier), Modifier.width(70.dp))
        WheelPicker((1..12).toList(), month, { m -> onChange(m * 100 + day.coerceAtMost(LocalDate.of(2000, m, 1).lengthOfMonth())) },
            { java.time.Month.of(it).getDisplayName(java.time.format.TextStyle.SHORT, context.resources.configuration.locales[0]) },
            stringResource(R.string.month), stringResource(R.string.later), stringResource(R.string.earlier), Modifier.width(100.dp))
    }
}

// --- Devices ---

private enum class Pick { LAMPS_AND_ROOMS, LAMPS, PLUGS, ANY }

/** Chips of the house's rooms (the whole room) and lights or plugs, room by room. */
@Composable
private fun DevicePicker(rooms: List<Room>, pick: Pick, selected: Set<DeviceRef>, onToggle: (DeviceRef) -> Unit) {
    if (rooms.isEmpty()) { Note(stringResource(R.string.house_not_seen)); return }
    val context = LocalContext.current
    rooms.forEach { room ->
        val lights = when (pick) {
            Pick.PLUGS -> room.lights.filter { it.plug && !it.asLight }
            Pick.ANY -> room.lights
            else -> room.lamps
        }
        val wholeRoom = pick != Pick.PLUGS && room.lamps.isNotEmpty() && pick != Pick.LAMPS
        if (lights.isEmpty() && !wholeRoom) return@forEach
        Note(room.name)
        Chips {
            if (wholeRoom) DeviceRef(room.name).let { ref -> SelectableChip(context.getString(R.string.room_all, room.name), ref in selected, { onToggle(ref) }, role = Role.Checkbox) }
            lights.forEach { l -> DeviceRef(room.name, l.name).let { ref -> SelectableChip(l.name, ref in selected, { onToggle(ref) }, role = Role.Checkbox) } }
        }
    }
}

// --- When ---

/** "Add when": the kinds of start, as in Google Home. */
@Composable
fun AddStarterSheet(app: CehomeApp, routine: Routine, onDismiss: () -> Unit, onDone: (Routine) -> Unit) {
    var editing by remember { mutableStateOf<Starter?>(null) }
    // The list slides away while the sheet of what was chosen comes up.
    CeLeaving(editing) { s -> StarterSheet(app, s, onDismiss, onRemove = null) { onDone(routine.copy(starters = routine.starters + it)) } }
    CeLeaving(Unit.takeIf { editing == null }) { EditSheet(stringResource(R.string.when_add), onDismiss) {
        if (!routine.manual) ItemRow(PlayIcon, stringResource(R.string.starter_hand), stringResource(R.string.starter_hand_pick), null) { onDone(routine.copy(starters = emptyList())) }
        ItemRow(ClockIcon, stringResource(R.string.starter_kind_time), stringResource(R.string.starter_kind_time_note)) { editing = Starter.At(TimeOfDay.Clock(7 * 60)) }
        ItemRow(SunIcon, stringResource(R.string.starter_kind_sun), stringResource(R.string.starter_kind_sun_note)) { editing = Starter.At(TimeOfDay.Sun(false)) }
        if (Starter.Arrive !in routine.starters) ItemRow(PlaceIcon, stringResource(R.string.starter_arrive), "") { onDone(routine.copy(starters = routine.starters + Starter.Arrive)) }
        if (Starter.Leave !in routine.starters) ItemRow(PlaceIcon, stringResource(R.string.starter_leave), "") { onDone(routine.copy(starters = routine.starters + Starter.Leave)) }
        ItemRow(LightIcon, stringResource(R.string.starter_kind_device), stringResource(R.string.starter_changes_note)) { editing = Starter.Changes(DeviceRef(""), true) }
    } }
}

@Composable
fun StarterSheet(app: CehomeApp, starter: Starter, onDismiss: () -> Unit, onRemove: (() -> Unit)?, onDone: (Starter) -> Unit) {
    val house by app.home.state.collectAsState()
    var s by remember { mutableStateOf(starter) }
    val context = LocalContext.current
    val title = when (val x = s) {
        is Starter.At -> stringResource(if (x.time is TimeOfDay.Sun) R.string.starter_kind_sun else R.string.starter_kind_time)
        is Starter.Changes -> stringResource(R.string.starter_kind_device)
        else -> RoutineText.starter(context, x).first
    }
    val ready = (s as? Starter.Changes)?.device?.room?.isNotEmpty() ?: true
    EditSheet(title, onDismiss, stringResource(if (onRemove == null) R.string.add else R.string.done), ready, { onDone(s) }, onRemove) {
        when (val x = s) {
            is Starter.At -> {
                if (x.time is TimeOfDay.Clock) TimeWheels(x.time.minutes) { s = x.copy(time = TimeOfDay.Clock(it)) }
                else {
                    val sun = x.time as TimeOfDay.Sun
                    SegmentedControl(listOf(stringResource(R.string.noun_sunrise_cap), stringResource(R.string.noun_sunset_cap)), if (sun.rise) 0 else 1, { s = x.copy(time = sun.copy(rise = it == 0)) }, Modifier.fillMaxWidth())
                    OffsetStepper(sun.offset) { s = x.copy(time = sun.copy(offset = it)) }
                }
                SegmentedControl(listOf(stringResource(R.string.repeat_days), stringResource(R.string.repeat_once)), if (x.date == null) 0 else 1, { i ->
                    s = x.copy(date = if (i == 0) null else (x.date ?: LocalDate.now().plusDays(1).toString()))
                }, Modifier.fillMaxWidth())
                if (x.date == null) DaysChips(x.days) { s = x.copy(days = it) }
                else {
                    val date = LocalDate.parse(x.date)
                    DayOfYear(date.monthValue * 100 + date.dayOfMonth) { mmdd ->
                        val today = LocalDate.now()
                        var next = LocalDate.of(today.year, mmdd / 100, mmdd % 100)
                        if (next.isBefore(today)) next = next.plusYears(1)
                        s = x.copy(date = next.toString())
                    }
                    Note(RoutineText.date(context, x.date))
                }
            }
            is Starter.Changes -> {
                DevicePicker(house.rooms, Pick.ANY, setOf(x.device)) { s = x.copy(device = it) }
                Label(stringResource(R.string.when_it))
                SegmentedControl(listOf(stringResource(R.string.turns_on), stringResource(R.string.turns_off)), if (x.on) 0 else 1, { s = x.copy(on = it == 0) }, Modifier.fillMaxWidth())
                Note(stringResource(R.string.starter_changes_long))
            }
            else -> Unit
        }
    }
}

@Composable
fun QuietSheet(quiet: Int, onDismiss: () -> Unit, onDone: (Int) -> Unit) {
    EditSheet(stringResource(R.string.quiet_title), onDismiss) {
        Note(stringResource(R.string.quiet_note))
        Choice(listOf(0 to stringResource(R.string.quiet_none), 15 to "15 min", 60 to "1 h", 180 to "3 h", 720 to "12 h"), quiet, onDone)
    }
}

// --- Only if ---

@Composable
fun AddConditionSheet(app: CehomeApp, onDismiss: () -> Unit, onDone: (Condition) -> Unit) {
    var editing by remember { mutableStateOf<Condition?>(null) }
    var plug by remember { mutableStateOf(false) }
    CeLeaving(editing) { c -> ConditionSheet(app, c, onDismiss, onRemove = null, plugs = plug, onDone = onDone) }
    CeLeaving(Unit.takeIf { editing == null }) { EditSheet(stringResource(R.string.condition_add), onDismiss) {
        ItemRow(ClockIcon, stringResource(R.string.cond_kind_between), stringResource(R.string.cond_kind_between_note)) { editing = Condition.Between(TimeOfDay.Sun(false), TimeOfDay.Sun(true)) }
        ItemRow(MoonIcon, stringResource(R.string.cond_kind_daylight), stringResource(R.string.cond_sun_note)) { editing = Condition.Daylight(false) }
        ItemRow(ClockIcon, stringResource(R.string.cond_kind_days), stringResource(R.string.cond_kind_days_note)) { editing = Condition.Days((1..5).toSet()) }
        ItemRow(Icons.Filled.Home, stringResource(R.string.cond_kind_presence), "") { editing = Condition.Presence(true) }
        ItemRow(LightIcon, stringResource(R.string.cond_kind_device), stringResource(R.string.cond_kind_device_note)) { plug = false; editing = Condition.DeviceIs(DeviceRef(""), DeviceState.ON) }
        ItemRow(PlugIcon, stringResource(R.string.cond_kind_plug), stringResource(R.string.cond_kind_plug_note)) { plug = true; editing = Condition.DeviceIs(DeviceRef(""), DeviceState.ON) }
        ItemRow(ClockIcon, stringResource(R.string.cond_kind_dates), stringResource(R.string.cond_kind_dates_note)) { editing = Condition.Dates(1201, 106) }
    } }
}

@Composable
fun ConditionSheet(app: CehomeApp, condition: Condition, onDismiss: () -> Unit, onRemove: (() -> Unit)?, plugs: Boolean = false, onDone: (Condition) -> Unit) {
    val house by app.home.state.collectAsState()
    var c by remember { mutableStateOf(condition) }
    val title = stringResource(
        when (c) {
            is Condition.Between -> R.string.cond_kind_between
            is Condition.Daylight -> R.string.cond_kind_daylight
            is Condition.Days -> R.string.cond_kind_days
            is Condition.Dates -> R.string.cond_kind_dates
            is Condition.Presence -> R.string.cond_kind_presence
            is Condition.DeviceIs -> if (plugs) R.string.cond_kind_plug else R.string.cond_kind_device
        },
    )
    val ready = (c as? Condition.DeviceIs)?.device?.room?.isNotEmpty() ?: true
    EditSheet(title, onDismiss, stringResource(if (onRemove == null) R.string.add else R.string.done), ready, { onDone(c) }, onRemove) {
        when (val x = c) {
            is Condition.Between -> {
                Label(stringResource(R.string.from)); TimePoint(x.from) { c = x.copy(from = it) }
                Label(stringResource(R.string.to)); TimePoint(x.to) { c = x.copy(to = it) }
            }
            is Condition.Daylight -> SegmentedControl(listOf(stringResource(R.string.cond_day), stringResource(R.string.cond_night)), if (x.day) 0 else 1, { c = Condition.Daylight(it == 0) }, Modifier.fillMaxWidth())
            is Condition.Days -> DaysChips(x.days) { c = Condition.Days(it) }
            is Condition.Dates -> {
                Label(stringResource(R.string.from)); DayOfYear(x.from) { c = x.copy(from = it) }
                Label(stringResource(R.string.to)); DayOfYear(x.to) { c = x.copy(to = it) }
            }
            is Condition.Presence -> SegmentedControl(listOf(stringResource(R.string.cond_home), stringResource(R.string.cond_away)), if (x.home) 0 else 1, { c = Condition.Presence(it == 0) }, Modifier.fillMaxWidth())
            is Condition.DeviceIs -> {
                val isPlug = plugs || house.rooms.any { r -> r.name == x.device.room && r.lights.any { it.name == x.device.name && it.plug && !it.asLight } }
                DevicePicker(house.rooms, if (isPlug) Pick.PLUGS else Pick.LAMPS_AND_ROOMS, setOf(x.device)) { c = x.copy(device = it) }
                val states = listOf(DeviceState.ON to stringResource(R.string.state_on), DeviceState.OFF to stringResource(R.string.state_off)) +
                    if (isPlug) emptyList() else listOf(DeviceState.ABOVE to stringResource(R.string.brighter_than), DeviceState.BELOW to stringResource(R.string.dimmer_than))
                Choice(states, x.state) { c = x.copy(state = it) }
                if (x.state == DeviceState.ABOVE || x.state == DeviceState.BELOW) {
                    Text("${x.level} %", style = MaterialTheme.typography.bodyMedium)
                    GlassSlider(x.level / 100f, { c = x.copy(level = (it * 100).roundToInt().coerceIn(1, 99)) })
                }
            }
        }
    }
}

// --- Then ---

private enum class StepKind { LIGHTS, SCENE, PLUG, WAIT, MUSIC, MEDIA, HUB, NOTIFY, RUN }

@Composable
fun AddStepSheet(app: CehomeApp, routine: Routine, onDismiss: () -> Unit, onDone: (Step) -> Unit) {
    var kind by remember { mutableStateOf<StepKind?>(null) }
    CeLeaving(kind) { k ->
        val fresh: Step = when (k) {
            StepKind.LIGHTS -> Step.Lights(emptyList())
            StepKind.SCENE -> Step.Scene("", "")
            StepKind.PLUG -> Step.Plug(DeviceRef(""), true)
            StepKind.WAIT -> Step.Wait(20)
            StepKind.MUSIC -> Step.Music("", "", "")
            StepKind.MEDIA -> Step.Media("", on = true)
            StepKind.HUB -> Step.Hub(on = true)
            StepKind.NOTIFY -> Step.Notify("")
            StepKind.RUN -> Step.Run("", "")
        }
        StepSheet(app, routine, fresh, onDismiss, onRemove = null, onDone = onDone)
    }
    CeLeaving(Unit.takeIf { kind == null }) { EditSheet(stringResource(R.string.step_add), onDismiss) {
        ItemRow(LightIcon, stringResource(R.string.step_kind_lights), stringResource(R.string.step_kind_lights_note)) { kind = StepKind.LIGHTS }
        ItemRow(PaletteIcon, stringResource(R.string.step_kind_scene), stringResource(R.string.step_kind_scene_note)) { kind = StepKind.SCENE }
        ItemRow(PowerIcon, stringResource(R.string.action_all_off), stringResource(R.string.all_off_note)) { onDone(Step.AllOff) }
        ItemRow(PlugIcon, stringResource(R.string.step_kind_plug), stringResource(R.string.step_kind_plug_note)) { kind = StepKind.PLUG }
        ItemRow(WaitIcon, stringResource(R.string.step_kind_wait), stringResource(R.string.step_kind_wait_note)) { kind = StepKind.WAIT }
        ItemRow(MusicIcon, stringResource(R.string.step_kind_music), stringResource(R.string.step_kind_music_note)) { kind = StepKind.MUSIC }
        ItemRow(SpeakerIcon, stringResource(R.string.step_kind_media), stringResource(R.string.step_kind_media_note)) { kind = StepKind.MEDIA }
        // Only with the Hub turned on (Connections), or when the routine already has a Hub step.
        val hubOn by app.hub.state.collectAsState()
        if (hubOn.enabled || routine.steps.any { it is Step.Hub }) ItemRow(SubwooferIcon, "Surround Hub X", stringResource(R.string.step_kind_hub_note)) { kind = StepKind.HUB }
        ItemRow(BellIcon, stringResource(R.string.step_notify), stringResource(R.string.step_kind_notify_note)) { kind = StepKind.NOTIFY }
        ItemRow(RoutineIcon, stringResource(R.string.step_kind_run), stringResource(R.string.step_kind_run_note)) { kind = StepKind.RUN }
        Note(stringResource(R.string.routine_plug_note))
    } }
}

@Composable
fun StepSheet(app: CehomeApp, routine: Routine, step: Step, onDismiss: () -> Unit, onRemove: (() -> Unit)?, onDone: (Step) -> Unit) {
    val house by app.home.state.collectAsState()
    val music by app.spotify.state.collectAsState()
    val hub by app.hub.state.collectAsState()
    val routines by app.routines.routines.collectAsState()
    val context = LocalContext.current
    var s by remember { mutableStateOf(step) }
    val ready = when (val x = s) {
        is Step.Lights -> x.targets.isNotEmpty()
        is Step.Scene -> x.scene.isNotEmpty()
        is Step.Plug -> x.device.room.isNotEmpty()
        is Step.Music -> x.uri.isNotEmpty() && x.device.isNotEmpty()
        is Step.Media -> x.name.isNotEmpty() && (x.on != null || x.volume != null)
        is Step.Hub -> x.on != null || x.source != null || x.mode != null || x.volume != null
        is Step.Notify -> x.text.isNotBlank()
        is Step.Run -> x.id.isNotEmpty()
        else -> true
    }
    val title = when (s) {
        is Step.Lights -> stringResource(R.string.step_kind_lights)
        is Step.Scene -> stringResource(R.string.step_kind_scene)
        is Step.Plug -> stringResource(R.string.step_kind_plug)
        is Step.Wait -> stringResource(R.string.step_kind_wait)
        is Step.Music, Step.MusicPause, is Step.MusicVolume -> stringResource(R.string.step_kind_music)
        is Step.Media -> stringResource(R.string.step_kind_media)
        is Step.Hub -> "Surround Hub X"
        is Step.Notify -> stringResource(R.string.step_notify)
        is Step.Run -> stringResource(R.string.step_kind_run)
        Step.AllOff -> stringResource(R.string.action_all_off)
    }
    EditSheet(title, onDismiss, stringResource(if (onRemove == null) R.string.add else R.string.done), ready, { onDone(s) }, onRemove) {
        when (val x = s) {
            is Step.Lights -> {
                Label(stringResource(R.string.what_lights))
                DevicePicker(house.rooms, Pick.LAMPS_AND_ROOMS, x.targets.toSet()) { ref -> s = x.copy(targets = if (ref in x.targets) x.targets - ref else x.targets + ref) }
                Label(stringResource(R.string.what_do))
                Choice(listOf(LightMode.ON to stringResource(R.string.turn_on), LightMode.OFF to stringResource(R.string.turn_off), LightMode.ADJUST to stringResource(R.string.adjust_only)), x.mode) { s = x.copy(mode = it) }
                if (x.mode == LightMode.ADJUST) Note(stringResource(R.string.adjust_only_note))
                if (x.mode != LightMode.OFF) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Label(stringResource(R.string.brightness))
                        Spacer(Modifier.weight(1f))
                        SelectableChip(stringResource(R.string.as_it_was_cap), x.level == null, { s = x.copy(level = if (x.level == null) 70 else null) }, role = Role.Checkbox)
                    }
                    if (x.level != null) {
                        Text("${x.level} %", style = MaterialTheme.typography.bodyMedium)
                        GlassSlider(x.level / 100f, { s = x.copy(level = (it * 100).roundToInt().coerceIn(1, 100)) })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Label(stringResource(R.string.color))
                        Spacer(Modifier.weight(1f))
                        SelectableChip(stringResource(R.string.as_it_was_cap), x.color == null, { s = x.copy(color = if (x.color == null) LightColor.White(370) else null) }, role = Role.Checkbox)
                    }
                    if (x.color != null) ColorCard(x.color, hasWhites = true, hasColors = true) { s = x.copy(color = it) }
                    Label(stringResource(R.string.fade))
                    Choice(listOf(0 to stringResource(R.string.fade_none), 10 to "10 s", 60 to "1 min", 300 to "5 min", 900 to "15 min", 1800 to "30 min"), x.fade) { s = x.copy(fade = it) }
                    Label(stringResource(R.string.off_after))
                    Choice(listOf(null to stringResource(R.string.never), 10 to "10 min", 30 to "30 min", 60 to "1 h", 120 to "2 h"), x.offAfter) { s = x.copy(offAfter = it) }
                    if (x.fade > 0) Note(stringResource(R.string.fade_note))
                }
            }
            is Step.Scene -> {
                if (house.rooms.isEmpty()) Note(stringResource(R.string.house_not_seen))
                Choice(house.rooms.filter { it.scenes.isNotEmpty() }.map { it.name to it.name }, x.room) { s = Step.Scene(it, "") }
                house.rooms.firstOrNull { it.name == x.room }?.let { room -> Label(stringResource(R.string.pick_scene)); Choice(room.scenes.map { it.name to it.name }, x.scene) { s = x.copy(scene = it) } }
            }
            is Step.Plug -> {
                DevicePicker(house.rooms, Pick.PLUGS, setOf(x.device)) { s = x.copy(device = it) }
                SegmentedControl(listOf(stringResource(R.string.turn_on), stringResource(R.string.turn_off)), if (x.on) 0 else 1, { s = x.copy(on = it == 0) }, Modifier.fillMaxWidth())
                Note(stringResource(R.string.routine_plug_note))
            }
            is Step.Wait -> {
                val values = listOf(5, 10, 15, 20, 30, 45, 60, 90, 120, 180, 300, 600, 900, 1800, 3600, 7200)
                WheelPicker(values, values.minBy { kotlin.math.abs(it - x.seconds) }, { s = Step.Wait(it) }, { RoutineText.duration(it) },
                    stringResource(R.string.step_kind_wait), stringResource(R.string.later), stringResource(R.string.earlier), Modifier.fillMaxWidth())
                if (x.seconds > 120) Note(stringResource(R.string.wait_long_note))
            }
            is Step.Music, Step.MusicPause, is Step.MusicVolume -> {
                val index = when (x) { is Step.Music -> 0; Step.MusicPause -> 1; else -> 2 }
                SegmentedControl(listOf(stringResource(R.string.music_play), stringResource(R.string.music_pause), stringResource(R.string.volume)), index, { i ->
                    s = when (i) { 0 -> Step.Music("", "", ""); 1 -> Step.MusicPause; else -> Step.MusicVolume(30) }
                }, Modifier.fillMaxWidth())
                when (x) {
                    is Step.Music -> {
                        if (!music.signedIn) Note(stringResource(R.string.spotify_connect_body))
                        Label(stringResource(R.string.pick_playlist))
                        Choice(music.playlists.map { it.uri to it.name }, x.uri) { uri -> s = x.copy(uri = uri, title = music.playlists.first { it.uri == uri }.name) }
                        Label(stringResource(R.string.pick_speaker))
                        Choice(music.devices.map { it.name to it.name }, x.device) { s = x.copy(device = it) }
                    }
                    is Step.MusicVolume -> {
                        Text("${x.percent} %", style = MaterialTheme.typography.bodyMedium)
                        GlassSlider(x.percent / 100f, { s = Step.MusicVolume((it * 100).roundToInt()) })
                    }
                    else -> Unit
                }
            }
            is Step.Media -> {
                if (house.media.isEmpty()) Note(stringResource(R.string.house_not_seen))
                Choice(house.media.map { it.name to it.name }, x.name) { s = x.copy(name = it) }
                Choice(listOf(true to stringResource(R.string.turn_on), false to stringResource(R.string.turn_off), null to stringResource(R.string.leave_as_is)), x.on) { s = x.copy(on = it) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Label(stringResource(R.string.volume))
                    Spacer(Modifier.weight(1f))
                    SelectableChip(stringResource(R.string.leave_as_is), x.volume == null, { s = x.copy(volume = if (x.volume == null) 30 else null) }, role = Role.Checkbox)
                }
                if (x.volume != null) {
                    Text("${x.volume} %", style = MaterialTheme.typography.bodyMedium)
                    GlassSlider(x.volume / 100f, { s = x.copy(volume = (it * 100).roundToInt()) })
                }
            }
            is Step.Hub -> {
                Note(stringResource(R.string.step_kind_hub_note))
                Choice(listOf(true to stringResource(R.string.turn_on), false to stringResource(R.string.turn_off), null to stringResource(R.string.leave_as_is)), x.on) { s = x.copy(on = it) }
                if (x.on != false) {
                    Label(stringResource(R.string.hub_input))
                    if (hub.link != HubLink.CONNECTED && hub.sources.isEmpty()) Note(stringResource(R.string.hub_inputs_unknown))
                    Choice(listOf<Pair<Int?, String>>(null to stringResource(R.string.leave_as_is)) + hub.sources.map { it.index to hub.nameOf(it) }, x.source) { i ->
                        s = x.copy(source = i, sourceName = hub.sources.firstOrNull { it.index == i }?.let(hub::nameOf).orEmpty())
                    }
                    Label(stringResource(R.string.hub_mode))
                    Choice(listOf<Pair<HubMode?, String>>(null to stringResource(R.string.leave_as_is)) + HubMode.entries.map { it to RoutineText.mode(context, it) }, x.mode) { s = x.copy(mode = it) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Label(stringResource(R.string.volume))
                        Spacer(Modifier.weight(1f))
                        if (x.volume != null) Stepper(x.volume, { s = x.copy(volume = it) }, 0..hub.limit, "${x.volume}")
                        Spacer(Modifier.width(8.dp))
                        SelectableChip(stringResource(R.string.leave_as_is), x.volume == null, { s = x.copy(volume = if (x.volume == null) 20.coerceAtMost(hub.limit) else null) }, role = Role.Checkbox)
                    }
                }
            }
            is Step.Notify -> GlassTextField(x.text, { s = Step.Notify(it) }, placeholder = stringResource(R.string.notify_hint), singleLine = true)
            is Step.Run -> {
                val others = routines.filter { it.id != routine.id && it.steps.none { st -> st is Step.Run } }
                if (others.isEmpty()) Note(stringResource(R.string.no_other_routines))
                Choice(others.map { it.id to it.name }, x.id) { id -> s = Step.Run(id, others.first { it.id == id }.name) }
            }
            Step.AllOff -> Note(stringResource(R.string.all_off_note))
        }
    }
}
