package com.cehome.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ce.kit.ui.SelectableChip
import com.ce.kit.ui.glass.GlassBackground
import com.ce.kit.ui.glass.GlassIconButton
import com.ce.kit.ui.glass.GlassKind
import com.ce.kit.ui.glass.glass
import com.ce.kit.ui.glass.glassSpring
import com.ce.kit.ui.glass.onBackdrop
import com.ce.kit.ui.theme.LocalSkin
import com.cehome.app.CehomeApp
import com.cehome.app.R
import com.cehome.app.home.Source

/** All the controls of one device on its own screen: on/off, a big brightness (or volume) card and the room's scenes. */
@Composable
fun DetailScreen(app: CehomeApp, key: String, onBack: () -> Unit) {
    val home = app.home
    val state by home.state.collectAsState()
    val settings by app.settings.state.collectAsState()
    val device = state.devices().firstOrNull { it.key == key }
    BackHandler(onBack = onBack)
    val colors = MaterialTheme.colorScheme
    // The pointerInput swallows touches so nothing under this screen receives them.
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } }) {
        GlassBackground {}
        Column(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), onBack)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(device?.name.orEmpty(), style = MaterialTheme.typography.titleLarge, color = onBackdrop(colors.onSurface), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOfNotNull(stringResource(R.string.home_title), device?.room).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = onBackdrop(colors.onSurfaceVariant),
                    )
                }
                val favorite = device != null && device.stable in settings.favorites
                GlassIconButton(
                    Icons.Filled.Star,
                    stringResource(if (favorite) R.string.favorite_remove else R.string.favorite_add),
                    { device?.let { app.settings.toggleFavorite(it.stable) } },
                    tint = if (favorite) colors.primary else colors.onSurfaceVariant,
                )
            }
            if (device != null) {
                val shape = LocalSkin.current.shape(RoundedCornerShape(32.dp))
                val lit = device.on && device.enabled
                Row(
                    Modifier.fillMaxWidth().glass(shape, GlassKind.Card).clip(shape)
                        .background(colors.primaryContainer.copy(alpha = if (lit) 0.7f else 0f))
                        .padding(horizontal = 24.dp, vertical = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(deviceStatus(device), Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium)
                    if (device.canSwitch && device.enabled) GlassIconButton(
                        PowerIcon,
                        stringResource(if (device.on) R.string.room_turn_off else R.string.room_turn_on, device.name),
                        { toggle(home, state, key) },
                        tint = if (lit) colors.primary else colors.onSurfaceVariant,
                    )
                }

                val id = key.drop(2)
                val level = device.level
                val speaker = key.startsWith("m:")
                if (level != null && device.enabled) LevelCard(
                    stringResource(if (speaker) R.string.volume else R.string.brightness),
                    if (device.on || speaker) level else 0f,
                ) { value ->
                    when (key.first()) {
                        'l' -> state.rooms.flatMap { it.lights }.firstOrNull { it.id == id }?.let { home.setLightLevel(it, value) }
                        'r' -> state.rooms.firstOrNull { it.id == id }?.let { home.setRoomLevel(it, value) }
                        'm' -> state.media.firstOrNull { it.id == id }?.let { home.setVolume(it, value) }
                    }
                }

                val room = state.rooms.firstOrNull { r -> r.id == id || r.lights.any { it.id == id } }
                if (device.enabled && !speaker) {
                    val lights = if (key.startsWith("r:")) room?.lights.orEmpty() else listOfNotNull(room?.lights?.firstOrNull { it.id == id })
                    val whites = lights.any { it.whites }
                    val colors = lights.any { it.colors }
                    if (whites || colors) ColorCard(lights.filter { it.on }.map { it.color }.distinct().singleOrNull(), whites, colors) { color ->
                        if (key.startsWith("r:")) room?.let { home.setRoomColor(it, color) } else lights.firstOrNull()?.let { home.setLightColor(it, color) }
                    }
                }
                // Only through the bridge; offered while something is on (a running timer keeps showing).
                val target = if (key.startsWith("r:")) room?.takeIf { !it.hasPlug }?.groupId else id
                if (!speaker && device.enabled && state.lightsFrom == Source.HUE && target != null) TimerCard(app, target, device.on)

                if (room != null && room.scenes.isNotEmpty()) {
                    Text(stringResource(R.string.scenes), Modifier.padding(start = 12.dp), style = MaterialTheme.typography.titleSmall, color = onBackdrop(colors.onSurface))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(room.scenes, key = { it.id }) { scene -> SelectableChip(scene.name, scene.active, { home.recall(scene) }) }
                    }
                }
            }
        }
    }
}

/** The whole card is the slider: tap or slide sideways; the filled part is the level. */
@Composable
fun LevelCard(
    label: String,
    value: Float,
    enabled: Boolean = true,
    /** Sends the value only when the finger lifts (the volume of the Hub), not while it slides. */
    onRelease: Boolean = false,
    number: (Float) -> String = { "${(it * 100).toInt()} %" },
    onChange: (Float) -> Unit,
) {
    val shape = LocalSkin.current.shape(RoundedCornerShape(32.dp))
    var drag by remember { mutableStateOf<Float?>(null) }
    val change by rememberUpdatedState(onChange)
    val shown by animateFloatAsState(drag ?: value, glassSpring(), label = "level")
    Box(
        Modifier.fillMaxWidth().height(150.dp).glass(shape, GlassKind.Card).clip(shape)
            .pointerInput(enabled) { if (enabled) detectTapGestures { change((it.x / size.width).coerceIn(0f, 1f)) } }
            .pointerInput(enabled, onRelease) {
                if (enabled) detectHorizontalDragGestures(
                    onDragEnd = { drag?.let { change(it) }; drag = null },
                    onDragCancel = { drag = null },
                ) { pointer, _ ->
                    val l = (pointer.position.x / size.width).coerceIn(0f, 1f)
                    drag = l
                    if (!onRelease) change(l)
                }
            },
    ) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(shown.coerceIn(0f, 1f)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)))
        Column(Modifier.padding(24.dp)) {
            Text(label, style = MaterialTheme.typography.titleMedium)
            Text(number(drag ?: value), style = MaterialTheme.typography.headlineLarge)
        }
    }
}
