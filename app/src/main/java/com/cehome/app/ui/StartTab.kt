package com.cehome.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import com.cehome.app.hub.HubLink
import com.cehome.app.lab.Lab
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
    val sample = Lab.active
    val realMusic by app.spotify.state.collectAsState()
    val realHub by app.hub.state.collectAsState()
    val music = if (sample) Lab.music else realMusic
    val hub = if (sample) Lab.hub else realHub
    // While Home is open, what plays is read again now and then (the Music tab does the same on its own).
    LaunchedEffect(realMusic.signedIn, sample) {
        while (realMusic.signedIn && !sample) { runCatching { app.spotify.refresh(false) }; delay(10_000) }
    }
    val wide = LocalConfiguration.current.screenWidthDp >= WindowTokens.expandedWidth.value
    // The tablet shows the speakers and the playlists too: read them once.
    LaunchedEffect(realMusic.signedIn, wide, sample) { if (wide && realMusic.signedIn && !sample) runCatching { app.spotify.refresh(true) } }
    // The Hub is shown only while its switch in Connections is on.
    val hubShown = hub.enabled
    val visible = if (hubShown) state else state.copy(media = state.media.filter { hub.name.isEmpty() || it.name != hub.name })
    LaunchedEffect(visible) { LightSince.update(visible) }

    val all = visible.devices()
    val keys = if (sample) Lab.favorites else settings.favorites
    val chosen = keys.mapNotNull { key -> all.firstOrNull { it.stable == key } }.distinctBy { it.key }
    // Until a favourite is chosen, the rooms stand in for them; not because one chosen is missing for a moment.
    val shown = if (keys.isEmpty()) visible.rooms.map { device(it) } else chosen
    val favoritesLine = "${keys.size} chosen, shown: ${shown.joinToString { it.name }}"
    LaunchedEffect(favoritesLine) { com.cehome.app.home.HouseLog.shared.note("Home", "favourites", favoritesLine) }

    val runnable = if (sample) Lab.routines.map { it to it } else routines.filter { it.manual && it.steps.isNotEmpty() }.map { it.id to it.name }
    val model = StartModel(
        state = visible, hub = hub, hubShown = hubShown, music = music, favorites = shown, favoritesChosen = keys.isNotEmpty(),
        routines = runnable, ranId = ran?.first, ranOk = ran?.second,
        toggle = { key -> if (!sample) toggle(home, visible, key) },
        openDevice = { open.value = it },
        allOff = { if (!sample) visible.rooms.forEach { home.setRoom(it, false) } },
        runRoutine = { id ->
            if (ran == null && !sample) {
                ran = id to null
                scope.launch { ran = id to RoutineRunner.run(context, id); delay(3_000); ran = null }
            }
        },
        play = { on -> scope.launch { runCatching { if (on) app.spotify.play(music.now?.device?.id) else app.spotify.pause() } } },
        skip = { next -> scope.launch { runCatching { if (next) app.spotify.next() else app.spotify.previous() } } },
        transfer = { id -> scope.launch { runCatching { app.spotify.transfer(id) } } },
        playlist = { uri -> scope.launch { runCatching { app.spotify.playContext(uri, music.devices.firstOrNull { it.active }?.id) } } },
        recall = { if (!sample) home.recall(it) },
        setLevel = { l, v -> if (!sample) home.setLightLevel(l, v) },
        toggleLight = { l -> if (!sample) home.setLight(l, !l.on) },
        openHub = { open.value = HUB_KEY },
        openMusic = onMusic,
        roomOff = { r -> if (!sample) home.setRoom(r, false) },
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
    if (wide) Centralita(model, padding, onSettings, home::refresh, hideNav = open.value != null && settings.detailLook == DetailLook.SIDE.ordinal)
    else LazyVerticalGrid(
        DeviceColumns,
        Modifier.fillMaxSize(),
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
        item(key = "favTitle", span = { GridItemSpan(maxLineSpan) }) { BackdropTitle(stringResource(R.string.favorites)) }
        shown.forEach { d ->
            item(key = "f:" + d.key) { FavoriteTile(d, model) }
        }
        if (!model.favoritesChosen && visible.rooms.isNotEmpty()) item(key = "favHint", span = { GridItemSpan(maxLineSpan) }) {
            Text(stringResource(R.string.favorites_hint), Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.bodySmall, color = onBackdrop(MaterialTheme.colorScheme.onSurfaceVariant))
        }
        music.now?.takeIf { music.signedIn }?.let { now ->
            item(key = "nowTitle", span = { GridItemSpan(maxLineSpan) }) { BackdropTitle(stringResource(R.string.start_now_playing)) }
            item(key = "miniPlayer", span = { GridItemSpan(maxLineSpan) }) { NowPlayingCard(now, model) }
        }
        if (visible.rooms.isNotEmpty()) {
            item(key = "roomsTitle", span = { GridItemSpan(maxLineSpan) }) { BackdropTitle(stringResource(R.string.start_rooms)) }
            visible.rooms.forEach { room -> item(key = "room:" + room.id) { RoomSwatchCard(room, model) } }
        }
        if (runnable.isNotEmpty()) item(key = "routTitle", span = { GridItemSpan(maxLineSpan) }) { BackdropTitle(stringResource(R.string.tab_routines)) }
        if (runnable.isNotEmpty()) item(key = "routines", span = { GridItemSpan(maxLineSpan) }) { RoutineChips(model) }
    }
}

@Composable
private fun ProblemCard(problem: Problem, onSettings: () -> Unit, onRetry: () -> Unit) {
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
