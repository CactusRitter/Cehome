package com.cehome.app.ui

import android.Manifest
import android.annotation.SuppressLint
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Box
import com.ce.kit.ui.AccentButton
import com.ce.kit.ui.GlassDialog
import com.ce.kit.ui.GlassTextField
import com.ce.kit.ui.SelectableChip
import com.ce.kit.ui.SoftButton
import com.ce.kit.ui.GlassSheet
import com.ce.kit.ui.glass.GlassIconButton
import com.ce.kit.ui.glass.GlassSwitch
import com.ce.kit.ui.settings.IconBubble
import com.ce.kit.ui.settings.SettingsCard
import com.cehome.app.CehomeApp
import com.cehome.app.R
import com.cehome.app.routines.Action
import com.cehome.app.routines.HomePlace
import com.cehome.app.routines.Routine
import com.cehome.app.routines.RoutineRunner
import com.cehome.app.routines.Trigger
import com.cehome.app.routines.await
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.launch

/** Arriving home and leaving home: what Cehome does by itself, and where home is. */
@Composable
fun RoutinesTab(app: CehomeApp, padding: PaddingValues, open: String?, onOpen: (String?) -> Unit) {
    val context = LocalContext.current
    val store = app.routines
    val routines by store.routines.collectAsState()
    val place by store.place.collectAsState()
    val scope = rememberCoroutineScope()
    val sheet = LocalSheet.current
    var busy by remember { mutableStateOf(false) }
    // The routine tried last and how it went (null while it runs).
    var result by remember { mutableStateOf<Pair<String, Boolean?>?>(null) }
    var allowedBackground by remember { mutableStateOf(RoutineRunner.locationAllowed(context, background = true)) }

    fun changed() = scope.launch { RoutineRunner.sync(context) }

    @SuppressLint("MissingPermission")
    fun useHere() = scope.launch {
        busy = true
        val here = runCatching {
            LocationServices.getFusedLocationProviderClient(context).getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null).await()
        }.getOrNull()
        if (here != null) { store.setPlace(HomePlace(here.latitude, here.longitude)); changed() }
        busy = false
    }
    val background = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        allowedBackground = it
        changed()
    }
    val foreground = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted.values.any { it }) useHere()
    }
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    fun run(routine: Routine) {
        result = routine.id to null
        scope.launch { result = routine.id to RoutineRunner.run(context, routine.id, waitForHome = false) }
    }
    fun setEnabled(routine: Routine, on: Boolean) {
        store.save(routine.copy(enabled = on))
        if (on && !com.ce.kit.notify.Notifications.permissionGranted(context)) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        changed()
    }

    @Composable
    fun Editor(routine: Routine) {
        RoutineCard(
            routine,
            status = result?.takeIf { it.first == routine.id },
            onEnabled = { on -> setEnabled(routine, on) },
            onRemove = { action -> store.save(routine.copy(actions = routine.actions - action)); changed() },
            onAdd = {
                val id = routine.id
                sheet.value = {
                    AddActionSheet(app, onDismiss = { sheet.value = null }) { action ->
                        store.routine(id)?.let { store.save(it.copy(actions = it.actions + action)) }
                        changed()
                        sheet.value = null
                    }
                }
            },
            onRun = { run(routine) },
            onDelete = {
                val id = routine.id
                val name = routine.name
                sheet.value = {
                    GlassDialog(
                        visible = true,
                        title = stringResource(R.string.routine_delete_title, name),
                        message = stringResource(R.string.routine_delete_body),
                        confirmLabel = stringResource(R.string.remove),
                        onConfirm = { store.delete(id); onOpen(null); sheet.value = null },
                        onDismiss = { sheet.value = null },
                        destructive = true,
                    )
                }
            },
        )
    }

    @Composable
    fun Tiles(list: List<Routine>) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            list.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { r ->
                        Box(Modifier.weight(1f)) {
                            val manual = r.trigger == Trigger.MANUAL
                            val running = result?.let { it.first == r.id && it.second == null } == true
                            val outcome = result?.takeIf { it.first == r.id }?.second
                            CardRow(
                                if (manual) RoutineIcon else PlaceIcon,
                                routineName(r),
                                when {
                                    running -> stringResource(R.string.routines_running)
                                    outcome == true -> stringResource(R.string.routine_done)
                                    outcome == false -> stringResource(R.string.routine_incomplete)
                                    else -> r.actions.map { actionText(it) }.joinToString().ifEmpty { stringResource(R.string.routine_no_steps) }
                                },
                                // A card lights up while its steps are open; an automatic one also while it is on.
                                lit = open == r.id || (!manual && r.enabled),
                                statusError = outcome == false,
                                onOpen = { onOpen(if (open == r.id) null else r.id) },
                            ) {
                                // The quick action: a manual routine runs; an automatic one is switched on or off.
                                if (manual) {
                                    if (r.actions.isNotEmpty()) RoundButton(PlayIcon, running, stringResource(R.string.routine_run_now), { if (!running) run(r) })
                                } else RoundButton(PowerIcon, r.enabled, routineName(r), { setEnabled(r, !r.enabled) }, state = if (r.enabled) "on" else "off")
                            }
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }

    val manual = routines.filter { it.trigger == Trigger.MANUAL }
    val automatic = routines.filter { it.trigger != Trigger.MANUAL }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = padding, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { BackdropTitle(stringResource(R.string.routines_manual)) }
        item {
            if (manual.isEmpty()) Text(
                stringResource(R.string.routines_manual_hint),
                Modifier.padding(horizontal = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            ) else Tiles(manual)
        }
        manual.firstOrNull { it.id == open }?.let { r -> item(key = "edit:" + r.id) { Editor(r) } }

        item { BackdropTitle(stringResource(R.string.routines_auto)) }
        item { Tiles(automatic) }
        automatic.firstOrNull { it.id == open }?.let { r -> item(key = "edit:" + r.id) { Editor(r) } }
        item {
            SettingsCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBubble(40.dp) { Icon(PlaceIcon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer) }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.home_place_title), style = MaterialTheme.typography.titleSmall)
                        Text(
                            stringResource(if (place == null) R.string.home_place_none else R.string.home_place_set),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                SoftButton(stringResource(if (busy) R.string.loading else R.string.home_place_here), {
                    if (RoutineRunner.locationAllowed(context, background = false)) useHere()
                    else foreground.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                })
                if (place != null && !allowedBackground) {
                    Text(stringResource(R.string.location_background_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    AccentButton(stringResource(R.string.location_background_allow), { background.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION) })
                }
            }
        }
        item {
            Text(
                stringResource(R.string.routines_note),
                Modifier.padding(horizontal = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** The name of a new manual routine; [onCreated] receives its id, to open it and add its steps. */
@Composable
fun NewRoutineDialog(app: CehomeApp, onDismiss: () -> Unit, onCreated: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    GlassDialog(
        visible = true,
        title = stringResource(R.string.routine_new),
        message = "",
        confirmLabel = stringResource(R.string.add),
        onConfirm = {
            val routine = Routine(Trigger.MANUAL, id = "m" + System.currentTimeMillis(), name = name.trim())
            app.routines.save(routine)
            onCreated(routine.id)
        },
        onDismiss = onDismiss,
        confirmEnabled = name.isNotBlank(),
    ) {
        GlassTextField(name, { name = it }, placeholder = stringResource(R.string.routine_name_hint), singleLine = true)
    }
}

@Composable
fun routineName(routine: Routine): String = when (routine.trigger) {
    Trigger.ARRIVE -> stringResource(R.string.routine_arrive)
    Trigger.LEAVE -> stringResource(R.string.routine_leave)
    Trigger.MANUAL -> routine.name
}

@Composable
private fun RoutineCard(
    routine: Routine,
    status: Pair<String, Boolean?>?,
    onEnabled: (Boolean) -> Unit,
    onRemove: (Action) -> Unit,
    onAdd: () -> Unit,
    onRun: () -> Unit,
    onDelete: () -> Unit,
) {
    SettingsCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBubble(40.dp) { Icon(RoutineIcon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer) }
            Spacer(Modifier.width(12.dp))
            Text(routineName(routine), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            if (routine.trigger == Trigger.MANUAL) GlassIconButton(Icons.Filled.Delete, stringResource(R.string.routine_delete), onDelete)
            else GlassSwitch(routine.enabled, onEnabled)
        }
        if (routine.actions.isEmpty()) Text(stringResource(R.string.routine_empty), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        routine.actions.forEach { action ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("•  " + actionText(action), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                GlassIconButton(Icons.Filled.Close, stringResource(R.string.remove), { onRemove(action) }, Modifier.size(36.dp))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SoftButton(stringResource(R.string.routine_add), onAdd)
            if (routine.actions.isNotEmpty()) SoftButton(stringResource(R.string.routine_run_now), onRun)
        }
        if (status != null) Text(
            stringResource(
                when (status.second) {
                    null -> R.string.routines_running
                    true -> R.string.routine_done
                    false -> R.string.routine_incomplete
                },
            ),
            style = MaterialTheme.typography.bodySmall,
            color = if (status.second == false) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
fun actionText(action: Action): String = when (action) {
    Action.AllOff -> stringResource(R.string.action_all_off)
    is Action.RoomOn -> if (action.scene != null) stringResource(R.string.action_room_scene, action.room, action.scene) else stringResource(R.string.action_room_on, action.room)
    is Action.RoomOff -> stringResource(R.string.action_room_off, action.room)
    is Action.Music -> stringResource(R.string.action_music, action.title, action.device)
    Action.MusicPause -> stringResource(R.string.action_music_pause)
}

/** Choosing a step: all off, a room on (with a scene) or off, music on a speaker, or pausing the music. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddActionSheet(app: CehomeApp, onDismiss: () -> Unit, onPick: (Action) -> Unit) {
    val house by app.home.state.collectAsState()
    val music by app.spotify.state.collectAsState()
    var kind by remember { mutableStateOf(0) }
    var room by remember { mutableStateOf<String?>(null) }
    var playlist by remember { mutableStateOf<com.cehome.app.spotify.Playlist?>(null) }
    GlassSheet(onDismissed = onDismiss, paneTitle = stringResource(R.string.routine_add)) {
        Column(Modifier.padding(horizontal = 20.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.routine_add), style = MaterialTheme.typography.titleLarge)
            val kinds = listOf(R.string.kind_all_off, R.string.kind_room_on, R.string.kind_room_off, R.string.kind_music, R.string.kind_music_pause)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                kinds.forEachIndexed { i, label -> SelectableChip(stringResource(label), kind == i, { kind = i; room = null; playlist = null }) }
            }
            when (kind) {
                0 -> AccentButton(stringResource(R.string.add), { onPick(Action.AllOff) })
                4 -> AccentButton(stringResource(R.string.add), { onPick(Action.MusicPause) })
                1, 2 -> {
                    Text(stringResource(R.string.pick_room), style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        house.rooms.forEach { r ->
                            SelectableChip(r.name, room == r.name, {
                                if (kind == 2) onPick(Action.RoomOff(r.name)) else room = r.name
                            })
                        }
                    }
                    val scenes = house.rooms.firstOrNull { it.name == room }?.scenes.orEmpty()
                    if (kind == 1 && room != null) {
                        Text(stringResource(R.string.pick_scene), style = MaterialTheme.typography.titleSmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SelectableChip(stringResource(R.string.just_on), false, { onPick(Action.RoomOn(room!!)) })
                            scenes.forEach { s -> SelectableChip(s.name, false, { onPick(Action.RoomOn(room!!, s.name)) }) }
                        }
                    }
                }
                3 -> {
                    if (!music.signedIn) Text(stringResource(R.string.spotify_connect_body), style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.pick_playlist), style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        music.playlists.forEach { p -> SelectableChip(p.name, playlist == p, { playlist = p }) }
                    }
                    playlist?.let { p ->
                        Text(stringResource(R.string.pick_speaker), style = MaterialTheme.typography.titleSmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            music.devices.forEach { d -> SelectableChip(d.name, false, { onPick(Action.Music(p.uri, p.name, d.name)) }) }
                        }
                    }
                }
            }
            Spacer(Modifier.size(12.dp))
        }
    }
}
