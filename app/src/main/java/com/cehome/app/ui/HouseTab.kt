package com.cehome.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.ce.kit.ui.glass.GlassIconButton
import com.ce.kit.ui.glass.onBackdrop
import com.ce.kit.ui.springClickable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ce.kit.ui.AccentButton
import com.ce.kit.ui.SectionTitle
import com.ce.kit.ui.SelectableChip
import com.ce.kit.ui.settings.SettingsCard
import com.ce.kit.ui.update.UpdateBanner
import com.cehome.app.R
import com.cehome.app.home.HomeRepository
import com.cehome.app.home.HomeState
import com.cehome.app.home.Light
import com.cehome.app.home.Media
import com.cehome.app.home.Problem
import com.cehome.app.home.Room

/**
 * The house as tiles: a strip of rooms on top (all of them, or just one), then for each room a wide tile that switches
 * the whole room, its Hue scenes, and a tile per light and plug; the speakers and screens last.
 */
@Composable
fun HouseTab(home: HomeRepository, state: HomeState, padding: PaddingValues, onSettings: () -> Unit) {
    var roomFilter by rememberSaveable { mutableStateOf<String?>(null) }
    val sheet = LocalSheet.current
    fun open(key: String) { sheet.value = { HouseSheet(home, key) { sheet.value = null } } }
    val rooms = state.rooms.filter { roomFilter == null || it.name == roomFilter }
    val full: androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }

    LazyVerticalGrid(
        GridCells.Adaptive(156.dp),
        Modifier.fillMaxSize(),
        contentPadding = padding,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "update", span = full) { UpdateBanner() }
        state.problem?.let { problem -> item(key = "problem", span = full) { ProblemCard(problem, onSettings, home::refresh) } }
        if (state.rooms.size > 1) item(key = "rooms", span = full) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { SelectableChip(stringResource(R.string.all_rooms), roomFilter == null, { roomFilter = null }) }
                items(state.rooms, key = { it.id }) { room -> SelectableChip(room.name, roomFilter == room.name, { roomFilter = room.name }) }
            }
        }
        for (room in rooms) {
            item(key = "room:" + room.id, span = full) { RoomHeader(room, home) { open("r:" + room.id) } }
            // Scenes only inside one room: with every room shown the screen would be mostly scene names.
            if (roomFilter != null && room.scenes.isNotEmpty()) item(key = "scenes:" + room.id, span = full) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(room.scenes, key = { it.id }) { scene -> SelectableChip(scene.name, scene.active, { home.recall(scene) }) }
                }
            }
            items(room.lights, key = { "light:" + it.id }) { light -> LightTile(light, home) { open("l:" + light.id) } }
        }
        val media = state.media.filter { roomFilter == null || it.room == roomFilter }
        if (media.isNotEmpty()) {
            item(key = "mediaTitle", span = full) { SectionTitle(stringResource(R.string.media_title)) }
            items(media, key = { "media:" + it.id }) { m -> MediaTile(m, home) { open("m:" + m.id) } }
        }
    }

}

/** The sheet of a light ("l:id"), a room ("r:id") or a speaker ("m:id"), always with the latest state. */
@Composable
private fun HouseSheet(home: HomeRepository, key: String, onDismiss: () -> Unit) {
    val state by home.state.collectAsState()
    val id = key.drop(2)
    when (key.first()) {
        'l' -> state.rooms.flatMap { it.lights }.firstOrNull { it.id == id }?.let { LightSheet(it, home, onDismiss) }
        'r' -> state.rooms.firstOrNull { it.id == id }?.let { RoomSheet(it, home, onDismiss) }
        'm' -> state.media.firstOrNull { it.id == id }?.let { MediaSheet(it, home, onDismiss) }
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

@Composable
fun roomStatus(room: Room): String {
    val on = room.lights.count { it.on && it.reachable }
    return if (on == 0) stringResource(R.string.room_all_off) else pluralStringResource(R.plurals.room_lights_on, on, on)
}

/** The name of a room over its tiles, with a power button for the whole room; tapping the name opens its brightness. */
@Composable
private fun RoomHeader(room: Room, home: HomeRepository, onDetails: () -> Unit) {
    val anyOn = room.lights.any { it.on && it.reachable }
    Row(Modifier.fillMaxWidth().padding(start = 8.dp, top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).springClickable(onClick = onDetails)) {
            Text(room.name, style = MaterialTheme.typography.titleLarge, color = onBackdrop(MaterialTheme.colorScheme.onSurface))
            Text(roomStatus(room), style = MaterialTheme.typography.bodySmall, color = onBackdrop(MaterialTheme.colorScheme.onSurfaceVariant))
        }
        GlassIconButton(
            PowerIcon,
            stringResource(if (anyOn) R.string.room_turn_off else R.string.room_turn_on, room.name),
            { home.setRoom(room, !anyOn) },
            tint = if (anyOn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun lightStatus(light: Light): String = when {
    !light.reachable -> stringResource(R.string.unreachable)
    !light.on -> stringResource(if (light.plug) R.string.device_off else R.string.light_off)
    light.level != null -> stringResource(R.string.light_on_level, (light.level * 100).toInt().coerceAtLeast(1))
    else -> stringResource(if (light.plug) R.string.device_on else R.string.light_on)
}

@Composable
private fun LightTile(light: Light, home: HomeRepository, onDetails: () -> Unit) {
    ControlTile(
        icon = if (light.plug) PlugIcon else LightIcon,
        name = light.name,
        status = lightStatus(light),
        on = light.on,
        enabled = light.reachable,
        level = light.level,
        onToggle = { home.setLight(light, !light.on) },
        onLevel = { home.setLightLevel(light, it) },
        onDetails = onDetails,
    )
}

@Composable
private fun MediaTile(media: Media, home: HomeRepository, onDetails: () -> Unit) {
    ControlTile(
        icon = SpeakerIcon,
        name = media.name,
        status = when {
            !media.online -> stringResource(R.string.unreachable)
            media.volume != null -> stringResource(R.string.volume_level, (media.volume * 100).toInt())
            media.on == true -> stringResource(R.string.device_on)
            else -> stringResource(R.string.device_off)
        },
        on = media.on == true,
        enabled = media.online,
        level = media.volume,
        onToggle = { if (media.on != null) home.setMediaOn(media, media.on != true) else onDetails() },
        onLevel = { home.setVolume(media, it) },
        onDetails = onDetails,
    )
}
