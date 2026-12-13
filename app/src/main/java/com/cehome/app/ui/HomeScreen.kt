package com.cehome.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ce.kit.ui.AccentButton
import com.ce.kit.ui.SectionTitle
import com.ce.kit.ui.glass.GlassBackground
import com.ce.kit.ui.glass.GlassPill
import com.ce.kit.ui.glass.GlassSlider
import com.ce.kit.ui.glass.GlassSwitch
import com.ce.kit.ui.glass.PillIcon
import com.ce.kit.ui.glass.onBackdrop
import com.ce.kit.ui.springClickable
import com.ce.kit.ui.settings.ChoiceChip
import com.ce.kit.ui.settings.SettingsCard
import com.ce.kit.ui.update.UpdateBanner
import com.cehome.app.R
import com.cehome.app.home.HomeRepository
import com.cehome.app.home.Light
import com.cehome.app.home.Media
import com.cehome.app.home.Problem
import com.cehome.app.home.Room
import com.cehome.app.home.Source
import kotlinx.coroutines.delay

/** The house: one card per room (all its lights at once, then each light and its scenes) and the speakers and screens. */
@Composable
fun HomeScreen(home: HomeRepository, onSettings: () -> Unit) {
    val state by home.state.collectAsState()
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(home) { home.failures.collect { failed = true } }
    LaunchedEffect(failed) { if (failed) { delay(3_000); failed = false } }

    GlassBackground {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(top = 8.dp)) {
            GlassPill(Modifier.padding(horizontal = 12.dp).fillMaxWidth()) {
                Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleMedium, color = onBackdrop(MaterialTheme.colorScheme.onSurface))
                    val where = when {
                        failed -> stringResource(R.string.command_failed)
                        state.loading -> stringResource(R.string.loading)
                        state.lightsFrom == Source.HUE -> stringResource(R.string.source_hue)
                        state.lightsFrom == Source.GOOGLE -> stringResource(R.string.source_google)
                        else -> null
                    }
                    if (where != null) Text(
                        where,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (failed) MaterialTheme.colorScheme.error else onBackdrop(MaterialTheme.colorScheme.onSurfaceVariant),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                PillIcon(Icons.Filled.Refresh, stringResource(R.string.refresh), home::refresh)
                PillIcon(Icons.Filled.Settings, stringResource(R.string.settings), onSettings)
            }
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "update") { UpdateBanner() }
                state.problem?.let { problem ->
                    item(key = "problem") { ProblemCard(problem, onSettings, home::refresh) }
                }
                items(state.rooms, key = { "room:" + it.id }) { room -> RoomCard(room, home) }
                if (state.media.isNotEmpty()) {
                    item(key = "mediaTitle") { SectionTitle(stringResource(R.string.media_title)) }
                    items(state.media, key = { "media:" + it.id }) { media -> MediaCard(media, home) }
                }
            }
        }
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RoomCard(room: Room, home: HomeRepository) {
    var open by rememberSaveable(room.id) { mutableStateOf(false) }
    SettingsCard {
        Row(Modifier.fillMaxWidth().springClickable { open = !open }, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(room.name, style = MaterialTheme.typography.titleMedium)
                val on = room.lights.count { it.on && it.reachable }
                Text(
                    if (on == 0) stringResource(R.string.room_all_off) else pluralStringResource(R.plurals.room_lights_on, on, on),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            GlassSwitch(room.anyOn, { home.setRoom(room, it) }, Modifier.semantics { contentDescription = room.name })
        }
        room.level?.let { level -> GlassSlider(level, { home.setRoomLevel(room, it) }, Modifier.fillMaxWidth()) }
        AnimatedVisibility(open, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                room.lights.forEach { light -> LightRow(light, home) }
                if (room.scenes.isNotEmpty()) {
                    Text(stringResource(R.string.scenes), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        room.scenes.forEach { scene -> ChoiceChip(scene.name, scene.active) { home.recall(scene) } }
                    }
                }
            }
        }
    }
}

@Composable
private fun DeviceRow(icon: ImageVector, name: String, detail: String?, checked: Boolean?, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(22.dp), tint = if (checked == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (checked != null) GlassSwitch(checked, if (enabled) onChange else null, Modifier.semantics { contentDescription = name })
    }
}

@Composable
private fun LightRow(light: Light, home: HomeRepository) {
    DeviceRow(
        icon = if (light.plug) PlugIcon else LightIcon,
        name = light.name,
        detail = if (!light.reachable) stringResource(R.string.unreachable) else null,
        checked = light.on,
        enabled = light.reachable,
    ) { home.setLight(light, it) }
    if (light.level != null && light.on && light.reachable) {
        GlassSlider(light.level, { home.setLightLevel(light, it) }, Modifier.fillMaxWidth().padding(start = 34.dp))
    }
}

@Composable
private fun MediaCard(media: Media, home: HomeRepository) {
    SettingsCard {
        DeviceRow(
            icon = SpeakerIcon,
            name = media.name,
            // The Nest Audio are named after their room: the room is said only when it adds something.
            detail = if (!media.online) stringResource(R.string.unreachable) else media.room?.takeIf { !it.equals(media.name, ignoreCase = true) },
            checked = media.on,
            enabled = media.online,
        ) { home.setMediaOn(media, it) }
        if (media.volume != null && media.online) Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(VolumeIcon, stringResource(R.string.volume), Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(12.dp))
            GlassSlider(media.volume, { home.setVolume(media, it) }, Modifier.weight(1f))
        }
    }
}
