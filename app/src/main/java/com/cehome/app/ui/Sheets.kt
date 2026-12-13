package com.cehome.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ce.kit.ui.GlassSheet
import com.ce.kit.ui.glass.GlassSlider
import com.ce.kit.ui.glass.GlassSwitch
import com.cehome.app.R
import com.cehome.app.home.HomeRepository
import com.cehome.app.home.Light
import com.cehome.app.home.Media

/** All the controls of one light or plug (the long press on its tile). */
@Composable
fun LightSheet(light: Light, home: HomeRepository, onDismiss: () -> Unit) {
    GlassSheet(onDismissed = onDismiss, paneTitle = light.name) {
        SheetHeader(if (light.plug) PlugIcon else LightIcon, light.name, lightStatus(light), light.on, light.reachable) { home.setLight(light, it) }
        if (light.level != null) LevelRow(LightIcon, stringResource(R.string.brightness), if (light.on) light.level else 0f) { home.setLightLevel(light, it) }
    }
}

/** A whole room: on/off and its brightness. */
@Composable
fun RoomSheet(room: com.cehome.app.home.Room, home: HomeRepository, onDismiss: () -> Unit) {
    val anyOn = room.lights.any { it.on && it.reachable }
    GlassSheet(onDismissed = onDismiss, paneTitle = room.name) {
        SheetHeader(PowerIcon, room.name, roomStatus(room), anyOn, room.lights.any { it.reachable }) { home.setRoom(room, it) }
        LevelRow(LightIcon, stringResource(R.string.brightness), if (anyOn) room.level ?: 0f else 0f) { home.setRoomLevel(room, it) }
    }
}

/** A speaker or a screen: on/off and volume. */
@Composable
fun MediaSheet(media: Media, home: HomeRepository, onDismiss: () -> Unit) {
    GlassSheet(onDismissed = onDismiss, paneTitle = media.name) {
        SheetHeader(SpeakerIcon, media.name, media.room ?: "", media.on == true, media.online, if (media.on != null) { on -> home.setMediaOn(media, on) } else null)
        if (media.volume != null) LevelRow(VolumeIcon, stringResource(R.string.volume), media.volume) { home.setVolume(media, it) }
    }
}

@Composable
private fun SheetHeader(icon: androidx.compose.ui.graphics.vector.ImageVector, name: String, status: String, on: Boolean, enabled: Boolean, onChange: ((Boolean) -> Unit)?) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        com.ce.kit.ui.settings.IconBubble { Icon(icon, null, tint = MaterialTheme.colorScheme.onPrimaryContainer) }
        Spacer(Modifier.width(14.dp))
        androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleLarge)
            if (status.isNotEmpty()) Text(status, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (onChange != null) GlassSwitch(on, if (enabled) onChange else null)
    }
}

@Composable
private fun LevelRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: Float, onChange: (Float) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, label, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        GlassSlider(value, onChange, Modifier.weight(1f))
    }
}
