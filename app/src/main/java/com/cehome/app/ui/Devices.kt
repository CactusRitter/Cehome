package com.cehome.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ce.kit.ui.glass.GlassKind
import com.ce.kit.ui.glass.glass
import com.ce.kit.ui.theme.LocalSkin
import com.cehome.app.R
import com.cehome.app.home.HomeRepository
import com.cehome.app.home.HomeState
import com.cehome.app.home.Light
import com.cehome.app.home.Media
import com.cehome.app.home.Room
import com.cehome.app.hub.HubLink
import com.cehome.app.hub.HubState

/** Anything that gets a card: a light or plug, a whole room, a speaker or screen. Its [key] is "l:", "r:" or "m:" + id. */
data class Device(
    val key: String,
    val name: String,
    val room: String?,
    val icon: ImageVector,
    val on: Boolean,
    val enabled: Boolean,
    val level: Float?,
    val canSwitch: Boolean,
    /**
     * The same at home and away (the bridge and Google Home give different ids but the same names): what favourites,
     * the widget and the Quick Settings tiles remember.
     */
    val stable: String = key,
    /** A TV or a projector: out of reach is how it looks when it is switched off. */
    val screen: Boolean = false,
)

fun lightIcon(light: Light): ImageVector = when {
    light.plug -> PlugIcon
    listOf("ceiling", "pendant", "recessed", "spot").any { it in light.kind } -> CeilingIcon
    "floor" in light.kind -> FloorLampIcon
    "table" in light.kind -> TableLampIcon
    "strip" in light.kind -> StripIcon
    else -> LightIcon
}

fun device(light: Light, room: Room) = Device("l:" + light.id, light.name, room.name, lightIcon(light), light.on, light.reachable, light.level, true, stable = "l:" + room.name + "/" + light.name)

fun device(room: Room) = Device("r:" + room.id, room.name, null, LightGroupIcon, room.anyOn, room.lights.any { it.reachable }, room.level, true, stable = "r:" + room.name)

fun device(media: Media) = Device("m:" + media.id, media.name, media.room, SpeakerIcon, media.on == true, media.online, media.volume, media.on != null, screen = media.screen)

fun HomeState.devices(): List<Device> =
    rooms.flatMap { room -> listOf(device(room)) + room.lights.map { device(it, room) } } + media.map { device(it) }

/** Google Home always says the Hub is on and gives a volume of its own: at home the Hub itself knows. */
fun HomeState.withHub(hub: HubState): HomeState =
    if (hub.link != HubLink.CONNECTED || hub.on == null) this
    else copy(media = media.map { if (it.name == hub.name) it.copy(online = true, on = hub.on, volume = hub.volume?.let { v -> v.value / 100f }) else it })

/** What needs a look: the lights, plugs, speakers and screens the house lists but cannot reach. A screen does not count: it is so whenever it is off. */
fun HomeState.lost(): List<Device> =
    rooms.flatMap { room -> room.lights.filter { !it.reachable }.map { device(it, room) } } + media.filter { !it.online && !it.screen }.map { device(it) }

fun toggle(home: HomeRepository, state: HomeState, key: String) {
    val id = key.drop(2)
    when (key.first()) {
        'l' -> state.rooms.flatMap { it.lights }.firstOrNull { it.id == id }?.let { home.setLight(it, !it.on) }
        'r' -> state.rooms.firstOrNull { it.id == id }?.let { home.setRoom(it, !it.anyOn) }
        'm' -> state.media.firstOrNull { it.id == id }?.let { m -> m.on?.let { home.setMediaOn(m, !it) } }
    }
}

@Composable
fun deviceStatus(device: Device): String = when {
    !device.enabled -> stringResource(if (device.screen) R.string.screen_off else R.string.unreachable)
    !device.canSwitch && device.level != null -> stringResource(R.string.volume_level, (device.level * 100).toInt())
    device.on -> stringResource(R.string.state_on)
    else -> stringResource(R.string.state_off)
}

/**
 * The card of a device, two to a row as in SmartThings: name and state on the left, a big icon square on the right.
 * The square switches it; the rest opens all its controls; a long press adds it to (or takes it from) the favourites.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DeviceCard(
    device: Device,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    showRoom: Boolean = false,
    onFavorite: (() -> Unit)? = null,
) {
    val shape = LocalSkin.current.shape(RoundedCornerShape(32.dp))
    val colors = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    val lit = device.on && device.enabled
    val withRoom = showRoom && device.room != null
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 96.dp)
            .glass(shape, GlassKind.Card)
            .clip(shape)
            .background(colors.surface.copy(alpha = if (lit) 0.45f else 0f))
            .combinedClickable(
                onClick = onOpen,
                onLongClick = onFavorite?.let { { haptics.performHapticFeedback(HapticFeedbackType.LongPress); it() } },
            )
            .padding(start = 16.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).alpha(if (lit) 1f else 0.65f)) {
            if (withRoom) Text(device.room.orEmpty(), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(device.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(deviceStatus(device), style = MaterialTheme.typography.bodySmall, color = if (device.enabled || device.screen) colors.onSurfaceVariant else colors.error, maxLines = 1)
        }
        Spacer(Modifier.width(6.dp))
        val square = LocalSkin.current.shape(RoundedCornerShape(20.dp))
        Box(
            Modifier
                .size(48.dp)
                .clip(square)
                .background(if (lit) colors.primaryContainer else colors.surfaceVariant.copy(alpha = 0.6f))
                .combinedClickable(enabled = device.enabled, role = Role.Switch, onClick = if (device.canSwitch) onToggle else onOpen),
            contentAlignment = Alignment.Center,
        ) {
            Icon(device.icon, device.name, Modifier.size(26.dp), tint = if (lit) colors.primary else colors.onSurfaceVariant)
        }
    }
}
