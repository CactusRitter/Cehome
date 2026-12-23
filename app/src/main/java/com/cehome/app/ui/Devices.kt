package com.cehome.app.ui

import kotlin.math.roundToInt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.ce.kit.ui.springClickable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ce.kit.ui.glass.GlassKind
import com.ce.kit.ui.glass.glass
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
    /** A plug (not chosen to act as a light): switching it asks first. */
    val plug: Boolean = false,
)

fun lightIcon(light: Light): ImageVector = when {
    light.plug -> PlugIcon
    listOf("ceiling", "pendant", "recessed", "spot").any { it in light.kind } -> CeilingIcon
    "floor" in light.kind -> FloorLampIcon
    "table" in light.kind -> TableLampIcon
    "strip" in light.kind -> StripIcon
    else -> LightIcon
}

fun device(light: Light, room: Room) = Device("l:" + light.id, light.name, room.name, lightIcon(light), light.on, light.reachable, light.level, true, stable = "l:" + room.name + "/" + light.name, plug = light.plug && !light.asLight)

fun device(room: Room) = Device("r:" + room.id, room.name, null, LightGroupIcon, room.anyOn, room.lights.any { it.reachable }, room.level, room.lamps.isNotEmpty(), stable = "r:" + room.name)

fun device(media: Media) = Device("m:" + media.id, media.name, media.room, SpeakerIcon, media.on == true, media.online, media.volume, media.on != null, screen = media.screen)

fun HomeState.devices(): List<Device> =
    rooms.flatMap { room -> listOf(device(room)) + room.lights.map { device(it, room) } } + media.map { device(it) }

/** Google Home always says the Hub is on and gives a volume of its own: at home the Hub itself knows. */
fun HomeState.withHub(hub: HubState): HomeState {
    if (hub.link != HubLink.CONNECTED || hub.on == null) return this
    // Cehome talks to the Hub by itself: it is there also when Google Home does not know it or does not answer.
    val all = if (hub.name.isEmpty() || media.any { it.name == hub.name }) media
    else media + Media(HUB_MEDIA, hub.name, room = null, online = true, on = hub.on, volume = null, playing = null)
    return copy(media = all.map { if (it.name == hub.name) it.copy(online = true, on = hub.on, volume = hub.volume?.let { v -> v.value / 100f }) else it })
}

/** The Hub among the speakers when Google Home does not give it. */
const val HUB_MEDIA = "hub"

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
    !device.canSwitch && device.level != null -> stringResource(R.string.volume_level, (device.level * 100).roundToInt())
    device.on -> stringResource(R.string.state_on)
    else -> stringResource(R.string.state_off)
}

/**
 * The card of a device, two to a row: its icon, name and state, and a round power button on the right. The button
 * switches it (a plug asks first); the rest of the card opens all its controls. Favourites are chosen with the star
 * on that screen, never with a long press.
 */
@Composable
fun DeviceCard(
    device: Device,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    showRoom: Boolean = false,
) {
    val status = deviceStatus(device)
    CardRow(
        device.icon,
        device.name,
        if (showRoom && device.room != null) device.room + " · " + status else status,
        lit = device.on && device.enabled,
        modifier = modifier,
        statusError = !device.enabled && !device.screen,
        onOpen = onOpen,
    ) { if (device.canSwitch && device.enabled) PowerButton(device, onToggle) }
}

/**
 * The card every list of Cehome uses (devices, routines): 60 dp of glass with icon, name and state; a tap opens it, and
 * [button], on the right, is its one quick action.
 */
@Composable
fun CardRow(
    icon: ImageVector,
    title: String,
    status: String,
    lit: Boolean,
    modifier: Modifier = Modifier,
    statusError: Boolean = false,
    onOpen: () -> Unit,
    button: @Composable () -> Unit = {},
) {
    val shape = tileShape()
    val colors = MaterialTheme.colorScheme
    Row(
        modifier.anchorOnPress()
            .fillMaxWidth()
            .height(60.dp)
            .glass(shape, GlassKind.Card)
            .clip(shape)
            .background(colors.surface.copy(alpha = if (lit) 0.45f else 0f))
            .springClickable(onClick = onOpen)
            .padding(start = 14.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = if (lit) colors.primary else colors.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                status,
                style = MaterialTheme.typography.bodySmall,
                color = if (statusError) colors.error else colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(6.dp))
        button()
    }
}

/** The round 40 dp button on the right of a card: filled in the accent while [lit]. */
@Composable
fun RoundButton(icon: ImageVector, lit: Boolean, description: String, onClick: () -> Unit, state: String? = null) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(com.ce.kit.ui.animatedFill(if (lit) colors.primary else colors.surfaceVariant.copy(alpha = 0.5f)))
            .springClickable(onClick = onClick)
            .semantics {
                role = if (state != null) Role.Switch else Role.Button
                contentDescription = description
                if (state != null) stateDescription = state
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = if (lit) colors.onPrimary else colors.onSurfaceVariant)
    }
}

/** The round power button of a card: filled in the accent while on. A plug is switched only after a confirmation. */
@Composable
fun PowerButton(device: Device, onToggle: () -> Unit) {
    RoundButton(PowerIcon, device.on && device.enabled, device.name, rememberPlugConfirm(device, onToggle), state = if (device.on) "on" else "off")
}

/**
 * What a tap on a power control does: a light switches at once; a plug (it may feed a computer) first asks, naming it,
 * in a dialog of the screen.
 */
@Composable
fun rememberPlugConfirm(device: Device, onToggle: () -> Unit): () -> Unit {
    if (!device.plug) return onToggle
    val sheet = LocalSheet.current
    val title = stringResource(if (device.on) R.string.plug_confirm_off else R.string.plug_confirm_on, device.name)
    val body = stringResource(R.string.plug_confirm_body)
    val action = stringResource(if (device.on) R.string.plug_turn_off else R.string.plug_turn_on)
    return {
        sheet.value = {
            var shown by remember { mutableStateOf(true) }
            com.ce.kit.ui.GlassDialog(shown, title, body, action, onConfirm = { shown = false; sheet.value = null; onToggle() }, onDismiss = { shown = false; sheet.value = null }, destructive = device.on)
        }
    }
}

/** A full-width row for Home (the lights, the Hub, what needs a look): icon, title and state; a tap goes there. */
@Composable
fun GoRow(icon: ImageVector, title: String, status: String, lit: Boolean, onClick: () -> Unit) {
    val shape = tileShape()
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.anchorOnPress().fillMaxWidth().height(60.dp).glass(shape, GlassKind.Card).clip(shape).springClickable(onClick = onClick).padding(start = 14.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = if (lit) colors.primary else colors.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(status, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = colors.onSurfaceVariant)
    }
}
