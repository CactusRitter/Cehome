package com.cehome.app.ui

import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.saveable.rememberSaveable
import com.ce.kit.ui.PlaceIcon
import com.ce.kit.ui.PaletteIcon
import com.ce.kit.ui.centeredContent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.outlined.Delete
import com.ce.kit.ui.CopyIcon
import com.ce.kit.ui.glass.ActionPill
import com.ce.kit.ui.glass.PillAction
import com.ce.kit.ui.glass.PillHiddenBottom
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.ce.kit.ui.GlassDialog
import com.ce.kit.ui.GlassTextField
import com.ce.kit.ui.SegmentedControl
import com.ce.kit.ui.SoftButton
import com.ce.kit.ui.glass.GlassBackground
import com.ce.kit.ui.glass.GlassIconButton
import com.ce.kit.ui.glass.GlassKind
import com.ce.kit.ui.glass.GlassSwitch
import com.ce.kit.ui.glass.glass
import com.ce.kit.ui.glass.onBackdrop
import com.ce.kit.ui.springClickable
import com.cehome.app.CehomeApp
import com.cehome.app.R
import com.cehome.app.routines.Condition
import com.cehome.app.routines.Routine
import com.cehome.app.routines.RoutineRunner
import com.cehome.app.routines.RoutineText
import com.cehome.app.routines.Starter
import com.cehome.app.routines.Step
import com.cehome.app.routines.TimeOfDay
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Calendar
import java.util.Date
import kotlin.math.roundToInt

/**
 * A routine on a screen of its own, as in Google Home and SmartThings: when it starts, what must be true, its steps
 * in order, whether it is on and notifies, its last runs, and Try / Duplicate / Delete. Changes wait in a draft until Save;
 * leaving with some pending asks first. Trying runs what is saved, so it waits for Save too.
 */
@Composable
fun RoutineEditor(app: CehomeApp, id: String, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val context = LocalContext.current
    val store = app.routines
    val routines by store.routines.collectAsState()
    val history by store.history.collectAsState()
    val place by store.place.collectAsState()
    // A deleted routine stays drawn while its screen slides away.
    val found = routines.firstOrNull { it.id == id }
    var last by remember(id) { mutableStateOf(found) }
    if (found != null && found != last) last = found
    androidx.compose.runtime.LaunchedEffect(found == null) { if (found == null) onBack() }
    // What was changed and not saved yet (null = nothing); it outlives a turn of the screen.
    var draft by rememberSaveable(id, stateSaver = DraftSaver) { mutableStateOf<Routine?>(null) }
    val dirty = draft != null && draft != found
    val routine = draft ?: found ?: last ?: return
    val sheet = LocalSheet.current
    val colors = MaterialTheme.colorScheme
    var running by remember { mutableStateOf<Boolean?>(null) }
    var tried by remember { mutableStateOf(false) }

    fun save(r: Routine) {
        store.save(r)
        app.appScope.launch { RoutineRunner.sync(context) }
    }
    fun change(r: Routine) { draft = r.takeIf { it != found } }
    fun runNow() {
        if (running == true) return
        running = true
        tried = true
        app.appScope.launch { running = RoutineRunner.byHand(context, routine.id); kotlinx.coroutines.delay(4_000); running = null }
    }
    fun close() { sheet.value = null }

    fun leave() {
        if (!dirty || found == null) onBack()
        else sheet.value = {
            GlassDialog(
                visible = true,
                title = stringResource(R.string.routine_discard_title),
                message = stringResource(R.string.routine_discard_body),
                confirmLabel = stringResource(R.string.routine_discard),
                onConfirm = { close(); onBack() },
                onDismiss = ::close,
                destructive = true,
            )
        }
    }

    BackHandler(onBack = ::leave)
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } }) {
        GlassBackground {}
        Column(
            Modifier.centeredContent().windowInsetsPadding(WindowInsets.safeDrawing).verticalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            com.ce.kit.ui.CeBackHeader(
                ::leave, stringResource(R.string.back), routine.name,
                subtitle = when (running) {
                            true -> stringResource(R.string.routines_running)
                            false -> stringResource(R.string.routine_incomplete)
                            null -> if (tried) stringResource(R.string.routine_done) else when {
                                routine.manual -> stringResource(R.string.routine_by_hand)
                                routine.enabled -> stringResource(R.string.routine_auto_on)
                                else -> stringResource(R.string.routine_auto_off)
                            }
                        },
                subtitleColor = if (running == false) colors.error else androidx.compose.ui.graphics.Color.Unspecified,
                titleModifier = Modifier.springClickable {
                    sheet.value = { RenameDialog(routine.name, ::close) { name -> change(routine.copy(name = name)); close() } }
                },
            )

            // --- When ---
            Section(stringResource(R.string.when_title), stringResource(R.string.when_hint).takeIf { routine.starters.size > 1 }) {
                if (routine.manual) ItemRow(PlayIcon, stringResource(R.string.starter_hand), stringResource(R.string.starter_hand_note), null) {}
                routine.starters.forEachIndexed { i, s ->
                    val (title, sub) = RoutineText.starter(context, s)
                    ItemRow(starterIcon(s), title, sub) {
                        sheet.value = {
                            StarterSheet(app, s, ::close, onRemove = { change(routine.copy(starters = routine.starters.filterIndexed { j, _ -> j != i })); close() }) { changed ->
                                change(routine.copy(starters = routine.starters.mapIndexed { j, old -> if (j == i) changed else old })); close()
                            }
                        }
                    }
                }
                AddRow(stringResource(R.string.when_add)) {
                    sheet.value = {
                        AddStarterSheet(app, routine, ::close) { changed -> change(changed); close() }
                    }
                }
                if (!routine.manual) {
                    ItemRow(null, stringResource(R.string.quiet_title), if (routine.quiet == 0) stringResource(R.string.quiet_none) else RoutineText.duration(routine.quiet * 60), null) {
                        sheet.value = { QuietSheet(routine.quiet, ::close) { q -> change(routine.copy(quiet = q)); close() } }
                    }
                }
            }

            // --- Only if (what starts by itself) ---
            if (!routine.manual) {
                Connector()
                Section(
                    stringResource(R.string.only_if_title),
                    if (routine.conditions.size > 1) stringResource(if (routine.anyCondition) R.string.only_if_any else R.string.only_if_all) else null,
                ) {
                    routine.conditions.forEachIndexed { i, c ->
                        val (title, sub) = RoutineText.condition(context, c)
                        ItemRow(conditionIcon(c), title, sub) {
                            sheet.value = {
                                ConditionSheet(app, c, ::close, onRemove = { change(routine.copy(conditions = routine.conditions.filterIndexed { j, _ -> j != i })); close() }) { changed ->
                                    change(routine.copy(conditions = routine.conditions.mapIndexed { j, old -> if (j == i) changed else old })); close()
                                }
                            }
                        }
                    }
                    AddRow(stringResource(R.string.condition_add)) {
                        sheet.value = { AddConditionSheet(app, ::close) { c -> change(routine.copy(conditions = routine.conditions + c)); close() } }
                    }
                    if (routine.conditions.size > 1) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.must_hold), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            SegmentedControl(
                                listOf(stringResource(R.string.must_all), stringResource(R.string.must_any)),
                                if (routine.anyCondition) 1 else 0,
                                { change(routine.copy(anyCondition = it == 1)) },
                                Modifier.width(200.dp),
                            )
                        }
                    }
                }
            }

            // --- Then ---
            Connector()
            Section(stringResource(R.string.then_title), stringResource(R.string.then_hint).takeIf { routine.steps.size > 1 }) {
                StepList(routine, onMove = { list -> change(routine.copy(steps = list)) }) { i, step ->
                    sheet.value = {
                        StepSheet(app, routine, step, ::close, onRemove = { change(routine.copy(steps = routine.steps.filterIndexed { j, _ -> j != i })); close() }) { changed ->
                            change(routine.copy(steps = routine.steps.mapIndexed { j, old -> if (j == i) changed else old })); close()
                        }
                    }
                }
                AddRow(stringResource(R.string.step_add)) {
                    sheet.value = { AddStepSheet(app, routine, ::close) { s -> change(routine.copy(steps = routine.steps + s)); close() } }
                }
            }

            // What the routine still needs from Cehome to start by itself.
            val notes = buildList {
                if (place == null && (RoutineRunner.needsSun(routine) || RoutineRunner.needsPlace(routine))) add(stringResource(R.string.routine_needs_place))
                else if (RoutineRunner.needsPlace(routine) && !RoutineRunner.locationAllowed(context, background = true)) add(stringResource(R.string.routine_needs_location))
                if (routine.steps.any { it is Step.Plug }) add(stringResource(R.string.routine_plug_note))
            }
            notes.forEach { Text(it, Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.bodySmall, color = onBackdrop(colors.onSurfaceVariant)) }

            // --- Switches ---
            Card {
                if (!routine.manual) SwitchLine(stringResource(R.string.routine_enabled), null, routine.enabled) { change(routine.copy(enabled = it)) }
                SwitchLine(stringResource(R.string.routine_notify), stringResource(R.string.routine_notify_note), routine.notify) { change(routine.copy(notify = it)) }
            }

            // --- History ---
            val runs = history[routine.id].orEmpty()
            if (runs.isNotEmpty()) Card {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Text(stringResource(R.string.history_title), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.history_hint), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
                runs.forEach { run ->
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (run.ok) Icons.Filled.Check else Icons.Filled.Close, null, Modifier.size(18.dp), tint = if (run.ok) colors.primary else colors.error)
                        Spacer(Modifier.width(10.dp))
                        Text(whenText(run.at), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Text(
                            if (run.ok) stringResource(R.string.history_ok) else run.failed ?: stringResource(R.string.routine_incomplete),
                            Modifier.weight(1f, fill = false),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (run.ok) colors.onSurfaceVariant else colors.error,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // Room for the last card to end above the pill.
            Spacer(Modifier.height(PillHiddenBottom + 12.dp))
        }
        // Save is always in sight, and lit once there is something to save. A routine is tried and copied as saved: save it first.
        ActionPill(
            Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
            hazeState = null,
        ) {
            PillAction(Icons.Filled.Check, stringResource(R.string.save), { draft?.let(::save); draft = null }, selected = dirty, enabled = dirty && found != null)
            PillAction(PlayIcon, stringResource(R.string.routine_try), ::runNow, selected = running == true, enabled = !dirty && routine.steps.isNotEmpty())
            PillAction(CopyIcon, stringResource(R.string.routine_duplicate), {
                val copy = routine.copy(id = "r" + System.currentTimeMillis(), name = context.getString(R.string.routine_copy_name, routine.name), enabled = false)
                save(copy)
                onOpen(copy.id)
            }, enabled = !dirty)
            PillAction(Icons.Outlined.Delete, stringResource(R.string.routine_delete), {
                sheet.value = {
                    GlassDialog(
                        visible = true,
                        title = stringResource(R.string.routine_delete_title, routine.name),
                        message = stringResource(R.string.routine_delete_body),
                        confirmLabel = stringResource(R.string.routine_delete),
                        onConfirm = { store.delete(routine.id); app.appScope.launch { RoutineRunner.sync(context) }; close(); onBack() },
                        onDismiss = ::close,
                        destructive = true,
                    )
                }
            }, danger = true)
        }
    }
}

private val DraftSaver = androidx.compose.runtime.saveable.Saver<Routine?, String>(
    save = { r -> r?.let { com.cehome.app.routines.RoutineJson.toJson(it).toString() } },
    restore = { com.cehome.app.routines.RoutineJson.fromJson(org.json.JSONObject(it), "", "") },
)

/** "Today, 7:15", "Yesterday, 7:15" or the date. */
@Composable
private fun whenText(at: Long): String {
    val context = LocalContext.current
    val time = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(at))
    val day = Calendar.getInstance().apply { timeInMillis = at }
    val today = Calendar.getInstance()
    fun same(a: Calendar, b: Calendar) = a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
    val yesterday = (today.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
    return when {
        same(day, today) -> context.getString(R.string.today_at, time)
        same(day, yesterday) -> context.getString(R.string.yesterday_at, time)
        else -> DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(at)) + ", " + time
    }
}

fun starterIcon(s: Starter): ImageVector = when (s) {
    is Starter.At -> if (s.time is TimeOfDay.Sun) SunIcon else ClockIcon
    Starter.Arrive, Starter.Leave -> PlaceIcon
    is Starter.Changes -> if (s.device.name == null) LightGroupIcon else LightIcon
}

fun conditionIcon(c: Condition): ImageVector = when (c) {
    is Condition.Between, is Condition.Days, is Condition.Dates -> ClockIcon
    is Condition.Daylight -> if (c.day) SunIcon else MoonIcon
    is Condition.Presence -> Icons.Filled.Home
    is Condition.DeviceIs -> LightIcon
}

fun stepIcon(s: Step): ImageVector = when (s) {
    is Step.Lights -> if (s.targets.size == 1 && s.targets[0].name == null) LightGroupIcon else LightIcon
    is Step.Scene -> PaletteIcon
    Step.AllOff -> PowerIcon
    is Step.Plug -> PlugIcon
    is Step.Wait -> WaitIcon
    is Step.Music, Step.MusicPause, is Step.MusicVolume -> MusicIcon
    is Step.Media -> SpeakerIcon
    is Step.Hub -> SubwooferIcon
    is Step.Notify -> BellIcon
    is Step.Run -> RoutineIcon
}

@Composable
private fun Card(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().glass(tileShape(), GlassKind.Card).padding(vertical = 6.dp), content = content)
}

/** A card with a title ("When", "Only if", "Then") and a hint on the right. */
@Composable
private fun Section(title: String, hint: String?, content: @Composable ColumnScope.() -> Unit) {
    Card {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        content()
    }
}

/** The thin line between two sections: one leads to the next. */
@Composable
private fun Connector() {
    Box(Modifier.fillMaxWidth().height(4.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.width(2.dp).requiredHeight(24.dp).background(MaterialTheme.colorScheme.outline))
    }
}

/** One line of a section: icon, title, a line under it and, on the right, an arrow or [trailing]. */
@Composable
fun ItemRow(icon: ImageVector?, title: String, subtitle: String, trailing: (@Composable () -> Unit)? = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier.fillMaxWidth().clip(tileShape()).springClickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Box(Modifier.size(32.dp).clip(androidx.compose.foundation.shape.CircleShape).background(colors.primaryContainer), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(18.dp), tint = colors.onPrimaryContainer)
            }
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotEmpty()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (trailing != null) { Spacer(Modifier.width(8.dp)); trailing() }
    }
}

@Composable
private fun AddRow(text: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clip(tileShape()).springClickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Add, null, Modifier.size(20.dp), tint = colors.primary)
        Spacer(Modifier.width(12.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = colors.primary)
    }
}

@Composable
private fun SwitchLine(title: String, body: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    // The whole row is the touch target, as in the other screens.
    Row(
        Modifier.fillMaxWidth().toggleable(value = checked, role = androidx.compose.ui.semantics.Role.Switch, onValueChange = onChange).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (body != null) Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        GlassSwitch(checked, null)
    }
}

/** The steps, each with a handle (≡) to drag it to another place. */
@Composable
private fun StepList(routine: Routine, onMove: (List<Step>) -> Unit, onOpen: (Int, Step) -> Unit) {
    val context = LocalContext.current
    var list by remember(routine.steps) { mutableStateOf(routine.steps) }
    var dragging by remember { mutableIntStateOf(-1) }
    var offset by remember { mutableFloatStateOf(0f) }
    var rowHeight by remember { mutableFloatStateOf(1f) }
    // The gesture outlives the recompositions a move causes: it reads the latest routine and list.
    val saved by androidx.compose.runtime.rememberUpdatedState(routine.steps)
    val move by androidx.compose.runtime.rememberUpdatedState(onMove)
    list.forEachIndexed { i, step ->
        val (title, sub) = RoutineText.step(context, step)
        val moving = i == dragging
        ItemRow(
            stepIcon(step), title, sub,
            trailing = {
                Icon(
                    Icons.Filled.Menu, stringResource(R.string.step_move),
                    Modifier.size(32.dp).pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = { dragging = i; offset = 0f },
                            onDragEnd = { dragging = -1; offset = 0f; if (list != saved) move(list) },
                            onDragCancel = { dragging = -1; offset = 0f; list = saved },
                        ) { change, amount ->
                            change.consume()
                            offset += amount.y
                            val from = dragging
                            val to = (from + (offset / rowHeight).roundToInt()).coerceIn(0, list.lastIndex)
                            if (from >= 0 && to != from) {
                                list = list.toMutableList().apply { add(to, removeAt(from)) }
                                offset -= (to - from) * rowHeight
                                dragging = to
                            }
                        }
                    }.padding(4.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            modifier = Modifier
                .onSizeChanged { rowHeight = it.height.toFloat().coerceAtLeast(1f) }
                .zIndex(if (moving) 1f else 0f)
                .graphicsLayer { translationY = if (moving) offset else 0f }
                .then(if (moving) Modifier.glass(tileShape(), GlassKind.Pinned) else Modifier),
        ) { onOpen(i, step) }
    }
}

@Composable
private fun RenameDialog(current: String, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    var name by remember { mutableStateOf(current) }
    GlassDialog(
        visible = true,
        title = stringResource(R.string.routine_rename),
        message = "",
        confirmLabel = stringResource(R.string.save),
        onConfirm = { onDone(name.trim()) },
        onDismiss = onDismiss,
        confirmEnabled = name.isNotBlank(),
    ) {
        GlassTextField(name, { name = it }, placeholder = stringResource(R.string.routine_name_hint), singleLine = true)
    }
}
