package com.cehome.app.ui

import androidx.compose.runtime.getValue
import com.ce.kit.ui.CeItem
import com.ce.kit.ui.CeReveal
import com.ce.kit.ui.animatedFill
import kotlin.math.roundToInt
import com.ce.kit.ui.CeRadius
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ce.kit.ui.SelectableChip
import com.ce.kit.ui.SoftButton
import com.ce.kit.ui.glass.GlassIconButton
import com.ce.kit.ui.glass.GlassKind
import com.ce.kit.ui.glass.GlassProgressBar
import com.ce.kit.ui.glass.GlassSwitch
import com.ce.kit.ui.glass.glass
import com.ce.kit.ui.glass.selectedOutline
import com.ce.kit.ui.springClickable
import com.ce.kit.ui.theme.LocalSkin
import com.cehome.app.R
import com.cehome.app.home.HomeState
import com.cehome.app.home.Light
import com.cehome.app.home.LightColor
import com.cehome.app.home.Room
import com.cehome.app.home.Scene
import com.cehome.app.hub.HubLink
import com.cehome.app.hub.HubState
import com.cehome.app.spotify.MusicState
import com.cehome.app.spotify.NowPlaying
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** Everything Home shows and does, gathered once by [StartTab]. */
class StartModel(
    val state: HomeState,
    val hub: HubState,
    val hubShown: Boolean,
    val music: MusicState,
    val favorites: List<Device>,
    val favoritesChosen: Boolean,
    /** Manual routines as (id, name). */
    val routines: List<Pair<String, String>>,
    val ranId: String?,
    val ranOk: Boolean?,
    val toggle: (String) -> Unit,
    val openDevice: (String) -> Unit,
    val allOff: () -> Unit,
    val runRoutine: (String) -> Unit,
    val play: (Boolean) -> Unit,
    val skip: (Boolean) -> Unit,
    val transfer: (String) -> Unit,
    val playlist: (String) -> Unit,
    val recall: (Scene) -> Unit,
    val setLevel: (Light, Float) -> Unit,
    val toggleLight: (Light) -> Unit,
    val openHub: () -> Unit,
    val openMusic: () -> Unit,
    val roomOff: (com.cehome.app.home.Room) -> Unit,
)

/** Since when each light has been on and since when it is off, as far as this run of the app has seen it switch. */
object LightSince {
    val since = mutableStateMapOf<String, String>()
    val off = mutableStateMapOf<String, Long>()
    private val known = HashMap<String, Boolean>()
    private val format = DateTimeFormatter.ofPattern("HH:mm")

    fun update(state: HomeState) {
        state.rooms.flatMap { it.lights }.forEach { l ->
            if (!l.on) {
                since.remove(l.id)
                if (known[l.id] == true) off[l.id] = System.currentTimeMillis()
            } else if (known[l.id] == false) { since[l.id] = LocalTime.now().format(format); off.remove(l.id) }
            known[l.id] = l.on
        }
    }
}

/** The colour a light really shows now, to tint its card with it. */
fun lightTint(light: Light): Color = when (val c = light.color) {
    is LightColor.Xy -> xyToHue(c).let { (hue, sat) -> Color.hsv(hue, sat.coerceIn(0.3f, 0.9f), 1f) }
    // Whites run from 153 (cool) to 500 (warm) mirek.
    is LightColor.White -> lerp(Color(0xFFBFD8FF), Color(0xFFFFB45A), ((c.mirek - 153) / 347f).coerceIn(0f, 1f))
    null -> Color(0xFFFFC66B)
}

private fun Room.tint(): Color? = lamps.firstOrNull { it.on && it.reachable }?.let(::lightTint)

private val TintAlpha = 0.34f

/** A tile of glass over which [tint] is painted (a light's own colour); a tap opens [onClick]. */
@Composable
fun TintTile(modifier: Modifier, tint: Color?, onClick: () -> Unit, padding: PaddingValues = PaddingValues(14.dp), selected: Boolean = false, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    val shape = tileShape()
    Column(
        modifier.anchorOnPress().fillMaxWidth().glass(shape, GlassKind.Card).clip(shape).let { if (selected) it.selectedOutline(shape) else it }
            .background(animatedFill(tint?.copy(alpha = TintAlpha)))
            .springClickable(onClick = onClick).padding(padding),
        content = content,
    )
}

/** The big count of lights on: a ring that fills as more are on. */
@Composable
private fun Ring(on: Int, total: Int, size: Dp = 54.dp) {
    val colors = MaterialTheme.colorScheme
    val part by androidx.compose.animation.core.animateFloatAsState(if (total > 0) on.toFloat() / total else 0f, com.ce.kit.ui.LocalMotion.current.standard(), label = "ring")
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = 6.dp.toPx()
            val box = Size(this.size.width - w, this.size.height - w)
            drawArc(colors.onSurface.copy(alpha = 0.12f), 0f, 360f, false, Offset(w / 2, w / 2), box, style = Stroke(w))
            if (part > 0.001f) drawArc(colors.primary, -90f, 360f * part, false, Offset(w / 2, w / 2), box, style = Stroke(w, cap = StrokeCap.Round))
        }
        com.ce.kit.ui.CeSwap(on, contentAlignment = Alignment.Center) { Text(it.toString(), style = MaterialTheme.typography.titleMedium) }
    }
}

/** "3 lights on · of 13 · Hub off" with the ring and the "turn everything off" button. */
@Composable
fun LightsSummary(model: StartModel, onClick: (() -> Unit)?, extra: @Composable RowScope.() -> Unit = {}) {
    val shape = tileShape()
    val colors = MaterialTheme.colorScheme
    val lamps = model.state.rooms.flatMap { it.lights }.filter { !it.plug }
    val on = lamps.count { it.on && it.reachable }
    val hubLine = if (model.hubShown && model.hub.link == HubLink.CONNECTED) "Hub " + stringResource(if (model.hub.on == false) R.string.state_off else R.string.state_on).lowercase() else null
    Row(
        Modifier.fillMaxWidth().glass(shape, GlassKind.Card).clip(shape).let { if (onClick != null) it.springClickable(onClick = onClick) else it }.padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Ring(on, lamps.size)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                if (on == 0) stringResource(R.string.room_all_off) else pluralStringResource(R.plurals.room_lights_on, on, on),
                style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOfNotNull(stringResource(R.string.start_lights_total, lamps.size), hubLine).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        extra()
        if (on > 0) SoftButton(stringResource(R.string.start_all_off), model.allOff)
    }
}

/**
 * A favourite: tinted with its light's colour, with its room (and since when it is on), a bar with its brightness or volume
 * and, below, the figure. The round dot switches it; the rest opens it.
 */
@Composable
fun FavoriteTile(d: Device, model: StartModel, selected: Boolean = false, onClick: (() -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    val state = model.state
    val light = if (d.key.startsWith("l:")) state.rooms.flatMap { it.lights }.firstOrNull { "l:" + it.id == d.key } else null
    val room = if (d.key.startsWith("r:")) state.rooms.firstOrNull { "r:" + it.id == d.key } else null
    val media = if (d.key.startsWith("m:")) state.media.firstOrNull { "m:" + it.id == d.key } else null
    val isHub = media != null && model.hubShown && media.name == model.hub.name && model.hub.link == HubLink.CONNECTED
    val lit = d.on && d.enabled
    val tint = when {
        !lit -> null
        light != null -> lightTint(light)
        room != null -> room.tint()
        isHub -> colors.primary
        else -> colors.primary
    }
    val level = if (isHub) model.hub.volume?.let { it.value / 100f } else d.level
    val since = light?.let { LightSince.since[it.id] }
    val second = when {
        isHub -> hubStatus(model.hub)
        media != null && model.music.now?.let { it.playing && it.device?.name == media.name } == true -> "♪ " + model.music.now!!.title
        room != null -> stringResource(R.string.start_room_count, room.lamps.count { it.on && it.reachable }, room.lamps.size)
        light != null && lit -> listOfNotNull(d.room, since?.let { stringResource(R.string.start_since, it) }).joinToString(" · ")
        else -> listOfNotNull(d.room, deviceStatus(d)).joinToString(" · ")
    }
    val footer = when {
        isHub -> level?.let { stringResource(R.string.start_volume, (it * 100).roundToInt()) }
        media != null -> level?.let { stringResource(R.string.start_volume, (it * 100).roundToInt()) }
        level != null && lit -> "${(level * 100).roundToInt()} %"
        else -> null
    }
    TintTile(Modifier.height(104.dp), tint, onClick ?: { if (isHub) model.openHub() else model.openDevice(d.key) }, PaddingValues(start = 14.dp, end = 10.dp, top = 12.dp, bottom = 12.dp), selected) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(d.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (d.canSwitch && d.enabled) {
                val onToggle = rememberPlugConfirm(d) { model.toggle(d.key) }
                Box(
                    Modifier.size(26.dp).clip(CircleShape).background(animatedFill(if (lit) colors.primary else colors.onSurface.copy(alpha = 0.14f))).springClickable(onClick = onToggle),
                    contentAlignment = Alignment.Center,
                ) { Icon(PowerIcon, d.name, Modifier.size(15.dp), tint = if (lit) colors.onPrimary else colors.onSurfaceVariant) }
            }
        }
        Text(second, style = MaterialTheme.typography.bodySmall, color = if (!d.enabled && !d.screen) colors.error else colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.weight(1f))
        CeReveal(level.takeIf { lit || media != null }) { GlassProgressBar(it) }
        CeReveal(footer) { Text(it, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelMedium, maxLines = 1) }
    }
}

/** What plays: the cover, the song, where and how loud, the bar and a play/pause button; a tap opens the Music tab. */
@Composable
fun NowPlayingCard(now: NowPlaying, model: StartModel) {
    val shape = tileShape()
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().glass(shape, GlassKind.Card).clip(shape).springClickable(onClick = model.openMusic).padding(start = 12.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(now.artUrl, 56.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(now.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val device = now.device
            Text(
                if (device != null) stringResource(R.string.start_on_device, device.name, device.volume ?: 0) else now.artist,
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (now.durationMs > 0) GlassProgressBar(now.progressMs.toFloat() / now.durationMs, Modifier.padding(top = 8.dp))
        }
        GlassIconButton(if (now.playing) PauseIcon else PlayIcon, stringResource(if (now.playing) R.string.music_pause else R.string.music_play), { model.play(!now.playing) })
    }
}

@Composable
fun Cover(url: String?, size: Dp, shape: androidx.compose.ui.graphics.Shape = LocalSkin.current.shape(RoundedCornerShape(CeRadius.tile))) {
    val art = rememberCover(url)?.image
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(size).clip(shape).background(colors.primary.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
        if (art != null) Image(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Icon(MusicIcon, null, Modifier.size(size / 2), tint = colors.onPrimary)
    }
}

/** A room: its name, one coloured square per light (the light's own colour while on) and "2 of 4 · 5 scenes". */
@Composable
fun RoomSwatchCard(room: Room, model: StartModel) {
    val colors = MaterialTheme.colorScheme
    val lamps = room.lights.filter { !it.plug || it.asLight }
    val on = lamps.count { it.on && it.reachable }
    TintTile(Modifier.height(104.dp), null, { model.openDevice("r:" + room.id) }) {
        Text(room.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            lamps.take(8).forEach { l ->
                Box(Modifier.size(22.dp).clip(RoundedCornerShape(7.dp)).background(animatedFill(if (l.on && l.reachable) lightTint(l) else colors.onSurface.copy(alpha = 0.14f))))
            }
        }
        Spacer(Modifier.weight(1f))
        Text(
            if (on == 0) stringResource(R.string.start_room_off)
            else listOfNotNull(stringResource(R.string.start_room_count, on, lamps.size), room.scenes.size.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.start_scenes, it, it) }).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The routines as small buttons in a row that wraps: a tap runs one, its label says how it went. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RoutineChips(model: StartModel) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        model.routines.forEach { (id, name) ->
            val mine = model.ranId == id
            val label = when {
                !mine -> name
                model.ranOk == null -> stringResource(R.string.routines_running)
                model.ranOk -> stringResource(R.string.routine_done)
                else -> stringResource(R.string.routine_incomplete)
            }
            SelectableChip(label, mine, { model.runRoutine(id) })
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------------
// Tablet: the "centralita"

private val LeftWidth = 208.dp
private val RightWidth = 352.dp

/** Three columns: rooms and devices on the left; summary, favourites and rooms with their switches in the middle; the music on the right. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Centralita(model: StartModel, padding: PaddingValues, onSettings: () -> Unit, onRetry: () -> Unit, hideNav: Boolean = false) {
    Row(Modifier.fillMaxSize().padding(padding), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (!hideNav) NavPanel(model, Modifier.width(LeftWidth).fillMaxHeight())
        val rooms = model.state.rooms
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
        // In a narrow middle (a tablet upright, or with the device window open) the favourites go two to a row.
        val perRow = if (maxWidth < 700.dp) 2 else 4
        val roomy = maxWidth >= 600.dp
        // Above the grid, not in it: with no new version, an empty row would push the cards below the panels beside them.
        Column {
        com.ce.kit.ui.update.UpdateBanner(Modifier.padding(bottom = 10.dp))
        // Staggered: room cards differ a lot in height, a plain grid would leave holes under the short ones.
        LazyVerticalStaggeredGrid(
            StaggeredGridCells.Adaptive(290.dp), Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalItemSpacing = 10.dp,
        ) {
            model.state.problem?.let { p ->
                item(key = "problem", span = StaggeredGridItemSpan.FullLine) {
                    com.ce.kit.ui.settings.SettingsCard {
                        Text(stringResource(if (p == com.cehome.app.home.Problem.NOT_SET_UP) R.string.problem_not_set_up_title else R.string.problem_unreachable_title), style = MaterialTheme.typography.titleSmall)
                        if (p == com.cehome.app.home.Problem.NOT_SET_UP) com.ce.kit.ui.AccentButton(stringResource(R.string.connect), onSettings)
                        else com.ce.kit.ui.AccentButton(stringResource(R.string.retry), onRetry)
                    }
                }
            }
            if (rooms.isNotEmpty()) item(key = "summary", span = StaggeredGridItemSpan.FullLine) {
                LightsSummary(model, null) {
                    if (roomy) model.routines.take(2).forEach { (id, name) ->
                        SoftButton(if (model.ranId == id) stringResource(R.string.routines_running) else name, { model.runRoutine(id) }, icon = PlayIcon)
                        Spacer(Modifier.width(8.dp))
                    }
                }
            }
            model.favorites.chunked(perRow).forEachIndexed { i, row ->
                item(key = "favs$i", span = StaggeredGridItemSpan.FullLine) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { Box(Modifier.weight(1f)) { FavoriteTile(it, model) } }
                        repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
            // A room with nothing to switch (no lights, no scenes) gets no card; it stays in the list on the left.
            rooms.filter { r -> r.lights.any { !it.plug || it.asLight } || r.scenes.isNotEmpty() }.forEach { room -> item(key = "room:" + room.id) { CeItem { RoomBlock(room, model) } } }
        }
        }
        }
        MusicPanel(model, Modifier.width(RightWidth).fillMaxHeight())
    }
}

@Composable
private fun NavRow(text: String, selected: Boolean, onClick: () -> Unit, trailing: @Composable RowScope.() -> Unit = {}) {
    val colors = MaterialTheme.colorScheme
    val shape = LocalSkin.current.shape(RoundedCornerShape(CeRadius.tile))
    Row(
        Modifier.fillMaxWidth().clip(shape).background(animatedFill(if (selected) colors.primaryContainer.copy(alpha = 0.9f) else null)).springClickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        trailing()
    }
}

@Composable
private fun PanelLabel(text: String) {
    Text(text.uppercase(), Modifier.padding(start = 12.dp, top = 14.dp, bottom = 4.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Left column: Home itself, the rooms (with a dot per lit light) and the devices; each opens its own screen. */
@Composable
private fun NavPanel(model: StartModel, modifier: Modifier) {
    val shape = tileShape()
    val colors = MaterialTheme.colorScheme
    Column(modifier.glass(shape, GlassKind.Card).clip(shape).verticalScroll(rememberScrollState()).padding(10.dp)) {
        NavRow(stringResource(R.string.tab_home), true, {})
        PanelLabel(stringResource(R.string.start_rooms))
        model.state.rooms.forEach { room ->
            NavRow(room.name, false, { model.openDevice("r:" + room.id) }) {
                room.lamps.filter { it.on && it.reachable }.take(3).forEach { l ->
                    Box(Modifier.padding(start = 4.dp).size(10.dp).clip(CircleShape).background(lightTint(l)))
                }
                if (!room.anyOn) Box(Modifier.size(10.dp).clip(CircleShape).background(colors.onSurface.copy(alpha = 0.2f)))
            }
        }
        if (model.state.media.isNotEmpty()) {
            PanelLabel(stringResource(R.string.start_devices))
            model.state.media.forEach { m ->
                val isHub = model.hubShown && m.name == model.hub.name && model.hub.link == HubLink.CONNECTED
                NavRow(m.name, false, { if (isHub) model.openHub() else model.openDevice("m:" + m.id) })
            }
        }
    }
}

/** A room as a block: its lights with a switch (and a bar while they are on) and a few of its scenes. */
@Composable
private fun RoomBlock(room: Room, model: StartModel) {
    val colors = MaterialTheme.colorScheme
    val lamps = room.lights.filter { !it.plug || it.asLight }
    val on = lamps.count { it.on && it.reachable }
    TintTile(Modifier, if (on > 0) room.tint() else null, { model.openDevice("r:" + room.id) }) {
        Text(room.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            if (on == 0) stringResource(R.string.start_room_off) else stringResource(R.string.start_room_count, on, lamps.size),
            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        lamps.take(6).forEach { l ->
            Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(l.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                androidx.compose.animation.AnimatedVisibility(l.on && l.level != null, enter = androidx.compose.animation.fadeIn(com.ce.kit.ui.LocalMotion.current.enter()), exit = androidx.compose.animation.fadeOut(com.ce.kit.ui.LocalMotion.current.exit())) {
                    GlassProgressBar(l.level ?: 0f, Modifier.width(72.dp).padding(end = 10.dp))
                }
                GlassSwitch(l.on, { model.toggleLight(l) })
            }
        }
        if (room.scenes.isNotEmpty()) FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            room.scenes.take(3).forEach { s -> SelectableChip(s.name, s.active, { model.recall(s) }) }
        }
    }
}

/** Right column: the music takes the stage: the player, where to play it with each volume, and the playlists. */
@Composable
private fun MusicPanel(model: StartModel, modifier: Modifier) {
    val shape = tileShape()
    val colors = MaterialTheme.colorScheme
    val music = model.music
    Column(modifier.glass(shape, GlassKind.Card).clip(shape).verticalScroll(rememberScrollState()).padding(18.dp)) {
        Text(stringResource(R.string.tab_music), style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(12.dp))
        val now = music.now
        if (!music.signedIn || now == null) {
            Text(stringResource(R.string.music_nothing), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Cover(now.artUrl, 96.dp, LocalSkin.current.shape(RoundedCornerShape(CeRadius.panel)))
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(now.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(now.artist, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (now.durationMs > 0) GlassProgressBar(now.progressMs.toFloat() / now.durationMs, Modifier.padding(top = 12.dp))
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(PreviousIcon, stringResource(R.string.music_previous), { model.skip(false) })
                Spacer(Modifier.width(14.dp))
                GlassIconButton(if (now.playing) PauseIcon else PlayIcon, stringResource(if (now.playing) R.string.music_pause else R.string.music_play), { model.play(!now.playing) })
                Spacer(Modifier.width(14.dp))
                GlassIconButton(NextIcon, stringResource(R.string.music_next), { model.skip(true) })
            }
        }
        if (music.devices.isNotEmpty()) {
            PanelLabel(stringResource(R.string.start_play_on))
            music.devices.forEach { dev ->
                NavRow(dev.name, dev.active, { model.transfer(dev.id) }) {
                    Text(
                        (if (dev.active) "✓ · " else "") + (dev.volume?.toString() ?: ""),
                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                    )
                }
            }
        }
        if (music.playlists.isNotEmpty()) {
            PanelLabel(stringResource(R.string.music_playlists))
            music.playlists.take(8).forEach { p ->
                Row(Modifier.fillMaxWidth().clip(LocalSkin.current.shape(RoundedCornerShape(CeRadius.tile))).springClickable(onClick = { model.playlist(p.uri) }).padding(vertical = 6.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Cover(p.imageUrl, 44.dp, LocalSkin.current.shape(RoundedCornerShape(CeRadius.field)))
                    Spacer(Modifier.width(12.dp))
                    Text(p.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Icon(PlayIcon, null, tint = colors.onSurfaceVariant)
                }
            }
        }
    }
}
