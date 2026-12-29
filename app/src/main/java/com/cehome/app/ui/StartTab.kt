package com.cehome.app.ui

import com.ce.kit.ui.CeItem
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ce.kit.ui.AccentButton
import com.ce.kit.ui.WindowTokens
import com.ce.kit.ui.glass.onBackdrop
import com.ce.kit.ui.settings.SettingsCard
import com.ce.kit.ui.update.UpdateBanner
import com.cehome.app.CehomeApp
import com.cehome.app.R
import com.cehome.app.home.HomeState
import com.cehome.app.home.Problem
import com.cehome.app.routines.RoutineRunner
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * "Inicio": on a phone a small summary, the favourites tinted with their light's colour, what plays, the rooms and the
 * routines; on a tablet the same as a "centralita" of three columns (docs/diseno-cehome in the Ce folder).
 */
@Composable
fun rememberStartModel(app: CehomeApp, state: HomeState, onMusic: () -> Unit): StartModel {
    val home = app.home
    val open = LocalDetail.current
    val settings by app.settings.state.collectAsState()
    val routines by app.routines.routines.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // The routine just tapped: null while it runs, then whether every step worked.
    var ran by remember { mutableStateOf<Pair<String, Boolean?>?>(null) }
    val realMusic by app.spotify.state.collectAsState()
    val realHub by app.hub.state.collectAsState()
    val music = realMusic
    val hub = realHub
    // While Home is open, what plays is read again now and then (the Music tab does the same on its own).
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(realMusic.signedIn, owner) {
        if (realMusic.signedIn) owner.everyOnScreen(10_000) { runCatching { app.spotify.refresh(false) } }
    }
    val wide = LocalConfiguration.current.screenWidthDp >= WindowTokens.expandedWidth.value
    // The tablet shows the speakers and the playlists too: read them once.
    LaunchedEffect(realMusic.signedIn, wide) { if (wide && realMusic.signedIn) runCatching { app.spotify.refresh(true) } }
    // The Hub is shown only while its switch in Connections is on.
    val hubShown = hub.enabled
    val visible = if (hubShown) state else state.copy(media = state.media.filter { hub.name.isEmpty() || it.name != hub.name })
    LaunchedEffect(visible) { LightSince.update(visible) }

    val all = visible.devices()
    val keys = settings.favorites
    val chosen = keys.mapNotNull { key -> all.firstOrNull { it.stable == key } }.distinctBy { it.key }
    // No stand-ins: the rooms have their own cards below, showing them here too would list every room twice.
    val shown = chosen
    val favoritesLine = "${keys.size} chosen, shown: ${shown.joinToString { it.name }}"
    LaunchedEffect(favoritesLine) { com.cehome.app.home.HouseLog.shared.note("Home", "favourites", favoritesLine) }

    val runnable = routines.filter { it.manual && it.steps.isNotEmpty() }.map { it.id to it.name }
    val model = StartModel(
        state = visible, hub = hub, hubShown = hubShown, music = music, favorites = shown, favoritesChosen = keys.isNotEmpty(),
        routines = runnable, ranId = ran?.first, ranOk = ran?.second,
        toggle = { key -> toggle(home, visible, key) },
        openDevice = { open.value = it },
        allOff = { visible.rooms.forEach { home.setRoom(it, false) } },
        runRoutine = { id ->
            if (ran == null) {
                ran = id to null
                // Fuera de la pantalla: una rutina con esperas sigue aunque se salga de Inicio.
                app.appScope.launch { ran = id to RoutineRunner.byHand(context, id); delay(3_000); ran = null }
            }
        },
        play = { on -> scope.launch { runCatching { if (on) app.spotify.play(music.now?.device?.id) else app.spotify.pause() } } },
        skip = { next -> scope.launch { runCatching { if (next) app.spotify.next() else app.spotify.previous() } } },
        transfer = { id -> scope.launch { runCatching { app.spotify.transfer(id) } } },
        playlist = { uri -> scope.launch { runCatching { app.spotify.playContext(uri, music.devices.firstOrNull { it.active }?.id) } } },
        recall = { home.recall(it) },
        setLevel = { l, v -> home.setLightLevel(l, v) },
        toggleLight = { l -> home.setLight(l, !l.on) },
        openHub = { open.value = HUB_KEY },
        openMusic = onMusic,
        roomOff = { r -> home.setRoom(r, false) },
    )
    return model
}

/** "Inicio" (see [Centralita] for the tablet). */
@Composable
fun StartTab(app: CehomeApp, state: HomeState, padding: PaddingValues, onDevices: () -> Unit, onMusic: () -> Unit, onSettings: () -> Unit) {
    val model = rememberStartModel(app, state, onMusic)
    val home = app.home
    val open = LocalDetail.current
    val settings by app.settings.state.collectAsState()
    val visible = model.state
    val shown = model.favorites
    val music = model.music
    val runnable = model.routines
    val wide = LocalConfiguration.current.screenWidthDp >= WindowTokens.expandedWidth.value
    // With the device window at the side the middle is already tight: the rooms column makes way for it.
    val grid = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    TellScrolled(grid.takeUnless { wide })
    if (wide) Centralita(model, padding, onSettings, home::refresh, hideNav = open.value != null && settings.detailLook == DetailLook.SIDE.ordinal)
    else LazyVerticalGrid(
        DeviceColumns,
        Modifier.fillMaxSize(),
        state = grid,
        contentPadding = padding,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "update", span = { GridItemSpan(maxLineSpan) }) { UpdateBanner() }
        visible.problem?.let { problem -> item(key = "problem", span = { GridItemSpan(maxLineSpan) }) { ProblemCard(problem, onSettings, home::refresh) } }
        if (visible.rooms.isNotEmpty()) item(key = "panel", span = { GridItemSpan(maxLineSpan) }) { LightsSummary(model, onDevices) }
        // Needs a look: lights, plugs and speakers the house lists but cannot reach.
        val lost = visible.lost()
        if (lost.isNotEmpty()) item(key = "attention", span = { GridItemSpan(maxLineSpan) }) {
            // It says which ones; a single one opens itself, several are together at the top of the devices.
            GoRow(
                AttentionIcon,
                stringResource(R.string.attention_title),
                pluralStringResource(R.plurals.attention_body, lost.size, lost.size, lost.joinToString { it.name }),
                false,
                { lost.singleOrNull()?.let { open.value = it.key } ?: onDevices() },
            )
        }
        // Chosen but none of them here (away from home): no title over nothing.
        if (shown.isNotEmpty() || (!model.favoritesChosen && visible.rooms.isNotEmpty())) item(key = "favTitle", span = { GridItemSpan(maxLineSpan) }) { CeItem { BackdropTitle(stringResource(R.string.favorites)) } }
        shown.forEach { d ->
            item(key = "f:" + d.key) { CeItem { FavoriteTile(d, model) } }
        }
        if (!model.favoritesChosen && visible.rooms.isNotEmpty()) item(key = "favHint", span = { GridItemSpan(maxLineSpan) }) {
            Text(stringResource(R.string.favorites_hint), Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.bodySmall, color = onBackdrop(MaterialTheme.colorScheme.onSurfaceVariant))
        }
        music.now?.takeIf { music.signedIn }?.let { now ->
            item(key = "nowTitle", span = { GridItemSpan(maxLineSpan) }) { CeItem { BackdropTitle(stringResource(R.string.start_now_playing)) } }
            item(key = "miniPlayer", span = { GridItemSpan(maxLineSpan) }) { CeItem { NowPlayingCard(now, model) } }
        }
        if (visible.rooms.isNotEmpty()) {
            item(key = "roomsTitle", span = { GridItemSpan(maxLineSpan) }) { CeItem { BackdropTitle(stringResource(R.string.start_rooms)) } }
            visible.rooms.forEach { room -> item(key = "room:" + room.id) { CeItem { RoomSwatchCard(room, model) } } }
        }
        if (runnable.isNotEmpty()) item(key = "routTitle", span = { GridItemSpan(maxLineSpan) }) { CeItem { BackdropTitle(stringResource(R.string.tab_routines)) } }
        if (runnable.isNotEmpty()) item(key = "routines", span = { GridItemSpan(maxLineSpan) }) { CeItem { RoutineChips(model) } }
    }
}

@Composable
internal fun ProblemCard(problem: Problem, onSettings: () -> Unit, onRetry: () -> Unit) {
    SettingsCard {
        Text(
            stringResource(if (problem == Problem.NOT_SET_UP) R.string.problem_not_set_up_title else R.string.problem_unreachable_title),
            style = MaterialTheme.typography.titleSmall,
        )
        Text(
            stringResource(if (problem == Problem.NOT_SET_UP) R.string.problem_not_set_up_body else R.string.problem_unreachable_body),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (problem == Problem.NOT_SET_UP) AccentButton(stringResource(R.string.connect), onSettings)
        else AccentButton(stringResource(R.string.retry), onRetry)
    }
}
