package com.cehome.app.ui

import androidx.compose.foundation.layout.width
import com.ce.kit.ui.springClickable
import com.cehome.app.home.Room
import com.cehome.app.home.Light
import com.ce.kit.ui.CeReveal
import kotlin.math.roundToInt
import com.ce.kit.ui.fadingSides
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ce.kit.ui.SelectableChip
import com.ce.kit.ui.glass.GlassBackground
import com.ce.kit.ui.glass.GlassIconButton
import com.ce.kit.ui.glass.glass
import com.ce.kit.ui.glass.glassSpring
import com.ce.kit.ui.settings.SettingsCard
import com.cehome.app.CehomeApp
import com.cehome.app.R
import com.cehome.app.home.HomeState
import com.cehome.app.home.Source

/** True in the tablet's fixed control panel (Devices): there is no screen to go back from. */
val LocalFixedPanel = androidx.compose.runtime.staticCompositionLocalOf { false }

/**
 * All the controls of one device or room on its own screen. A room lists its lights; one of them opens over it, and going
 * back returns to the room.
 */
@Composable
fun DetailScreen(app: CehomeApp, key: String, onBack: () -> Unit, house: HomeState? = null) {
    var light by androidx.compose.runtime.saveable.rememberSaveable(key) { mutableStateOf<String?>(null) }
    if (LocalInPanel.current) com.ce.kit.ui.CeSwap(light) { inner ->
        DevicePage(app, inner ?: key, if (inner == null) onBack else ({ light = null }), house) { light = it }
    } else Box(Modifier.fillMaxSize()) {
        DevicePage(app, key, onBack, house) { light = it }
        com.ce.kit.ui.CeOverlay(light, Modifier.fillMaxSize()) { inner -> DevicePage(app, inner, { light = null }, house) {} }
    }
}

/** One device or room: on/off, the room's scenes and lights, brightness (or volume), colour and the timer. */
@Composable
private fun DevicePage(app: CehomeApp, key: String, onBack: () -> Unit, house: HomeState?, onLight: (String) -> Unit) {
    val home = app.home
    val realState by home.state.collectAsState()
    val state = house ?: realState
    val settings by app.settings.state.collectAsState()
    val device = state.devices().firstOrNull { it.key == key }
    BackHandler(onBack = onBack)
    val sheet = LocalSheet.current
    val colors = MaterialTheme.colorScheme
    // The pointerInput swallows touches so nothing under this screen receives them.
    val inPanel = LocalInPanel.current
    Box((if (inPanel) Modifier else Modifier.fillMaxSize()).pointerInput(Unit) { detectTapGestures { } }) {
        if (!inPanel) GlassBackground {}
        DetailPage(header = {
            com.ce.kit.ui.CeBackHeader(
                onBack.takeUnless { LocalFixedPanel.current }, stringResource(R.string.back), device?.name.orEmpty(),
                subtitle = listOfNotNull(stringResource(R.string.home_title), device?.room).joinToString(" · "),
                end = {
                    val favorite = device != null && device.stable in settings.favorites
                    GlassIconButton(Icons.Filled.Star, stringResource(if (favorite) R.string.favorite_remove else R.string.favorite_add), { device?.let { app.settings.toggleFavorite(it.stable) } }, tint = if (favorite) colors.primary else colors.onSurfaceVariant)
                },
            )
        }) {
            if (device != null) {
                // On or off: one compact row with the family's switch (a plug asks before it changes).
                val switchIt = rememberPlugConfirm(device) { toggle(home, state, key) }
                SettingsCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(deviceStatus(device), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        if (device.canSwitch && device.enabled) com.ce.kit.ui.glass.GlassSwitch(device.on, { switchIt() })
                    }
                }

                val id = key.drop(2)
                val room = state.rooms.firstOrNull { r -> r.id == id || r.lights.any { it.id == id } }
                CeReveal(room?.scenes?.takeIf { it.isNotEmpty() }) { scenes -> Column {
                    BackdropTitle(stringResource(R.string.scenes))
                    val scenesState = androidx.compose.foundation.lazy.rememberLazyListState()
                    LazyRow(Modifier.fadingSides(scenesState).ownsHorizontalDrags(scenesState), state = scenesState, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(scenes, key = { it.id }) { scene -> SelectableChip(scene.name, scene.active, { home.recall(scene) }) }
                    }
                } }

                if (key.startsWith("r:") && room != null) RoomLights(room, { home.setLight(it, !it.on) }) { onLight("l:" + it.id) }

                val speaker = key.startsWith("m:")
                CeReveal(device.level.takeIf { device.enabled }) { level -> LevelCard(
                    stringResource(if (speaker) R.string.volume else R.string.brightness),
                    if (device.on || speaker) level else 0f,
                ) { value ->
                    when (key.first()) {
                        'l' -> state.rooms.flatMap { it.lights }.firstOrNull { it.id == id }?.let { home.setLightLevel(it, value) }
                        'r' -> state.rooms.firstOrNull { it.id == id }?.let { home.setRoomLevel(it, value) }
                        'm' -> state.media.firstOrNull { it.id == id }?.let { home.setVolume(it, value) }
                    }
                } }

                CeReveal(device.enabled && !speaker) {
                    val lights = if (key.startsWith("r:")) room?.lights.orEmpty() else listOfNotNull(room?.lights?.firstOrNull { it.id == id })
                    val whites = lights.any { it.whites }
                    val colors = lights.any { it.colors }
                    val current = lights.filter { it.on }.map { it.color }.distinct().singleOrNull()
                    if (whites || colors) ColorButton(current, whites, colors) { sheet.value = { DeviceColorSheet(app, key, house) { sheet.value = null } } }
                }
                // Only through the bridge; offered while something is on (a running timer keeps showing).
                val target = if (key.startsWith("r:")) room?.takeIf { !it.hasPlug }?.groupId else id
                CeReveal(target.takeIf { !speaker && device.enabled && state.lightsFrom == Source.HUE }) { TimerCard(app, it, device.on) }
            }
        }
    }
}

/** The lights of a room in one card, each with its switch; the name opens the light. */
@Composable
private fun RoomLights(room: Room, onToggle: (Light) -> Unit, onOpen: (Light) -> Unit) {
    val lamps = room.lamps
    if (lamps.isEmpty()) return
    SettingsCard {
        Text(stringResource(R.string.dev_lights_count, lamps.count { it.on && it.reachable }, lamps.size), style = MaterialTheme.typography.titleSmall)
        Column { lamps.forEach { l -> LightRow(l, { onToggle(l) }, Modifier.springClickable(onClick = { onOpen(l) })) } }
    }
}

/** A light as a line of a card: its name, how bright it is while on, and its switch. */
@Composable
fun LightRow(light: Light, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val motion = com.ce.kit.ui.LocalMotion.current
    val colors = MaterialTheme.colorScheme
    Row(modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(light.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        androidx.compose.animation.AnimatedVisibility(light.on && light.reachable && light.level != null, enter = androidx.compose.animation.fadeIn(motion.enter()), exit = androidx.compose.animation.fadeOut(motion.exit())) {
            com.ce.kit.ui.glass.GlassProgressBar(light.level ?: 0f, Modifier.width(82.dp).padding(end = 10.dp))
        }
        if (light.reachable) com.ce.kit.ui.glass.GlassSwitch(light.on, { onToggle() })
        else Text(stringResource(R.string.unreachable), style = MaterialTheme.typography.bodySmall, color = colors.error)
    }
}

/** The colour sheet of a light or a room; it reads the house itself, so it follows the light while open. */
@Composable
private fun DeviceColorSheet(app: CehomeApp, key: String, house: HomeState?, onDismiss: () -> Unit) {
    val home = app.home
    val realState by home.state.collectAsState()
    val state = house ?: realState
    val id = key.drop(2)
    val room = state.rooms.firstOrNull { r -> r.id == id || r.lights.any { it.id == id } }
    val lights = if (key.startsWith("r:")) room?.lights.orEmpty() else listOfNotNull(room?.lights?.firstOrNull { it.id == id })
    ColorSheet(lights.filter { it.on }.map { it.color }.distinct().singleOrNull(), lights.any { it.whites }, lights.any { it.colors }, onDismiss) { color ->
        if (key.startsWith("r:")) room?.let { home.setRoomColor(it, color) } else lights.firstOrNull()?.let { home.setLightColor(it, color) }
    }
}

/**
 * Brightness or volume: a card with its name and number on top and the family's thin slider under them (a tap on the
 * track also sets it). [trailing] sits beside the number (the Hub's mute).
 */
@Composable
fun LevelCard(
    label: String,
    value: Float,
    enabled: Boolean = true,
    /** Sends the value only when the finger lifts (the volume of the Hub), not while it slides. */
    onRelease: Boolean = false,
    number: (Float) -> String = { "${(it * 100).roundToInt()} %" },
    trailing: (@Composable () -> Unit)? = null,
    onChange: (Float) -> Unit,
) {
    var drag by remember { mutableStateOf<Float?>(null) }
    // A scene or another app moves the slider to its place; the finger leads while it drags.
    val resting by animateFloatAsState(value, glassSpring(), label = "level")
    val change by rememberUpdatedState(onChange)
    SettingsCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Text(number(drag ?: value), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            trailing?.invoke()
        }
        com.ce.kit.ui.glass.GlassSlider(
            drag ?: resting,
            { v -> if (enabled) { drag = v; if (!onRelease) change(v) } },
            Modifier.alpha(if (enabled) 1f else 0.5f),
            onValueChangeFinished = { drag?.let { if (onRelease) change(it) }; drag = null },
        )
    }
}
