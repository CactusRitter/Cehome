package com.cehome.app.ui

import com.ce.kit.ui.PlaceIcon
import com.ce.kit.ui.centeredContent
import android.Manifest
import android.annotation.SuppressLint
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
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
import com.ce.kit.ui.AccentButton
import com.ce.kit.ui.GlassDialog
import com.ce.kit.ui.GlassTextField
import com.ce.kit.ui.SoftButton
import com.ce.kit.ui.glass.onBackdrop
import com.ce.kit.ui.settings.IconBubble
import com.ce.kit.ui.settings.SettingsCard
import com.cehome.app.CehomeApp
import com.cehome.app.R
import com.cehome.app.routines.HomePlace
import com.cehome.app.routines.Routine
import com.cehome.app.routines.RoutineRunner
import com.cehome.app.routines.RoutineText
import com.cehome.app.routines.await
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The routines as cards: the ones run by hand (▶ runs one) and the automatic ones (the button switches one on or off). A tap opens it. */
@Composable
fun RoutinesTab(app: CehomeApp, padding: PaddingValues, onOpen: (String) -> Unit) {
    val context = LocalContext.current
    val store = app.routines
    val routines by store.routines.collectAsState()
    val place by store.place.collectAsState()
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    // The routine run last from its card and how it went (null while it runs).
    var result by remember { mutableStateOf<Pair<String, Boolean?>?>(null) }
    var allowedBackground by remember { mutableStateOf(RoutineRunner.locationAllowed(context, background = true)) }

    fun changed() = app.appScope.launch { RoutineRunner.sync(context) }

    @SuppressLint("MissingPermission")
    fun useHere() = scope.launch {
        busy = true
        val here = runCatching {
            LocationServices.getFusedLocationProviderClient(context).getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null).await()
        }.getOrNull()
        if (here != null) { store.setPlace(HomePlace(here.latitude, here.longitude)); changed() }
        busy = false
    }
    val background = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowedBackground = it; changed() }
    val foreground = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted -> if (granted.values.any { it }) useHere() }
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    fun run(r: Routine) {
        if (result?.first == r.id && result?.second == null) return
        result = r.id to null
        app.appScope.launch {
            val ok = RoutineRunner.run(context, r.id)
            result = r.id to ok
            delay(4_000)
            if (result == r.id to ok) result = null
        }
    }
    fun setEnabled(r: Routine, on: Boolean) {
        store.save(r.copy(enabled = on))
        if (on && !com.ce.kit.notify.Notifications.permissionGranted(context)) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        changed()
    }

    @Composable
    fun Tiles(list: List<Routine>) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            list.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { r ->
                        Box(Modifier.weight(1f)) {
                            val running = result?.let { it.first == r.id && it.second == null } == true
                            val outcome = result?.takeIf { it.first == r.id }?.second
                            CardRow(
                                if (r.manual) RoutineIcon else starterIcon(r.starters.first()),
                                r.name,
                                when {
                                    running -> stringResource(R.string.routines_running)
                                    outcome == true -> stringResource(R.string.routine_done)
                                    outcome == false -> stringResource(R.string.routine_incomplete)
                                    else -> RoutineText.summary(context, r)
                                },
                                lit = running || (!r.manual && r.enabled),
                                statusError = outcome == false,
                                onOpen = { onOpen(r.id) },
                            ) {
                                if (r.manual) {
                                    if (r.steps.isNotEmpty()) RoundButton(PlayIcon, running, stringResource(R.string.routine_run_now), { run(r) })
                                } else RoundButton(PowerIcon, r.enabled, r.name, { setEnabled(r, !r.enabled) }, state = if (r.enabled) "on" else "off")
                            }
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }

    val manual = routines.filter { it.manual }
    val automatic = routines.filter { !it.manual }
    val hint = MaterialTheme.typography.bodySmall
    LazyColumn(Modifier.centeredContent(), contentPadding = padding, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { BackdropTitle(stringResource(R.string.routines_manual)) }
        item {
            if (manual.isEmpty()) Text(stringResource(R.string.routines_manual_hint), Modifier.padding(horizontal = 8.dp), style = hint, color = onBackdrop(MaterialTheme.colorScheme.onSurfaceVariant))
            else Tiles(manual)
        }
        item { BackdropTitle(stringResource(R.string.routines_auto)) }
        item {
            if (automatic.isEmpty()) Text(stringResource(R.string.routines_auto_hint), Modifier.padding(horizontal = 8.dp), style = hint, color = onBackdrop(MaterialTheme.colorScheme.onSurfaceVariant))
            else Tiles(automatic)
        }
        item {
            SettingsCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBubble(40.dp) { Icon(PlaceIcon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer) }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.home_place_title), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(if (place == null) R.string.home_place_none else R.string.home_place_set), style = hint, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                SoftButton(stringResource(if (busy) R.string.loading else R.string.home_place_here), {
                    if (RoutineRunner.locationAllowed(context, background = false)) useHere()
                    else foreground.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                })
                if (place != null && !allowedBackground && routines.any(RoutineRunner::needsPlace)) {
                    Text(stringResource(R.string.location_background_body), style = hint, color = MaterialTheme.colorScheme.error)
                    AccentButton(stringResource(R.string.location_background_allow), { background.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION) })
                }
            }
        }
        item { Text(stringResource(R.string.routines_note), Modifier.padding(horizontal = 8.dp), style = hint, color = onBackdrop(MaterialTheme.colorScheme.onSurfaceVariant)) }
    }
}

/** The name of a new routine; [onCreated] receives its id, to open it. It starts run by hand and with no steps. */
@Composable
fun NewRoutineDialog(app: CehomeApp, onDismiss: () -> Unit, onCreated: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    GlassDialog(
        visible = true,
        title = stringResource(R.string.routine_new),
        message = "",
        confirmLabel = stringResource(R.string.add),
        onConfirm = {
            val routine = Routine("r" + System.currentTimeMillis(), name.trim())
            app.routines.save(routine)
            onCreated(routine.id)
        },
        onDismiss = onDismiss,
        confirmEnabled = name.isNotBlank(),
    ) {
        GlassTextField(name, { name = it }, placeholder = stringResource(R.string.routine_name_hint), singleLine = true)
    }
}
