package com.cehome.app.ui

import com.ce.kit.ui.fadingTop
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.layout.size
import com.ce.kit.ui.animatedFill
import com.ce.kit.ui.CeSwap
import com.ce.kit.ui.CeReveal
import com.ce.kit.ui.CeItem
import kotlin.math.roundToInt
import com.ce.kit.ui.CeRadius
import androidx.compose.foundation.horizontalScroll
import com.ce.kit.ui.fadingSides
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ce.kit.ui.GlassTextField
import com.ce.kit.ui.SelectableChip
import com.ce.kit.ui.SoftButton
import com.ce.kit.ui.WindowTokens
import com.ce.kit.ui.glass.GlassKind
import com.ce.kit.ui.glass.GlassProgressBar
import com.ce.kit.ui.glass.GlassSwitch
import com.ce.kit.ui.glass.glass
import com.ce.kit.ui.glass.onBackdrop
import com.ce.kit.ui.springClickable
import com.cehome.app.CehomeApp
import com.cehome.app.R
import com.cehome.app.home.HomeState
import com.cehome.app.home.Light
import com.cehome.app.home.LightColor
import com.cehome.app.home.Media
import com.cehome.app.home.Room
import kotlinx.coroutines.launch

/** Cards in two columns (more on a tablet). */
val DeviceColumns = GridCells.Adaptive(164.dp)

/** What the type filter shows. */
enum class Kind { ALL, LIGHTS, SPEAKERS, SCREENS, PLUGS }

@Composable
private fun kindLabel(kind: Kind) = stringResource(
    when (kind) {
        Kind.ALL -> R.string.dev_filter_all
        Kind.LIGHTS -> R.string.dev_filter_lights
        Kind.SPEAKERS -> R.string.dev_filter_speakers
        Kind.SCREENS -> R.string.dev_filter_screens
        Kind.PLUGS -> R.string.dev_filter_plugs
    },
)

/** A room of the Devices tab: a real room or the devices that belong to none. [room] is null for the latter. */
private class Place(val room: Room?, val name: String, val media: List<Media>)

private class Content(val lights: List<Light>, val plugs: List<Light>, val media: List<Media>)

private fun Place.content(kind: Kind, query: String): Content {
    val q = query.trim()
    fun Light.ok() = q.isEmpty() || name.contains(q, ignoreCase = true)
    val all = room?.lights.orEmpty()
    val lights = if (kind == Kind.ALL || kind == Kind.LIGHTS) all.filter { (!it.plug || it.asLight) && it.ok() } else emptyList()
    val plugs = if (kind == Kind.ALL || kind == Kind.PLUGS) all.filter { it.plug && !it.asLight && it.ok() } else emptyList()
    val media = media.filter {
        (q.isEmpty() || it.name.contains(q, ignoreCase = true)) &&
            when (kind) { Kind.ALL -> true; Kind.SPEAKERS -> !it.screen; Kind.SCREENS -> it.screen; else -> false }
    }
    return Content(lights, plugs, media)
}

private fun HomeState.places(noRoom: String): List<Place> {
    val named = rooms.map { r -> Place(r, r.name, media.filter { it.room == r.name }) }
    val loose = media.filter { m -> rooms.none { it.name == m.room } }
    return if (loose.isEmpty()) named else named + Place(null, noRoom, loose)
}

/** "yesterday 23:10" / "today 08:00" / a date, from the moment a light was last seen on. */
@Composable
private fun lastTime(millis: Long): String {
    val zone = java.time.ZoneId.systemDefault()
    val at = java.time.Instant.ofEpochMilli(millis).atZone(zone)
    val hour = at.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))
    val days = java.time.temporal.ChronoUnit.DAYS.between(at.toLocalDate(), java.time.LocalDate.now())
    return when (days) {
        0L -> stringResource(R.string.dev_today, hour)
        1L -> stringResource(R.string.dev_yesterday, hour)
        else -> at.format(java.time.format.DateTimeFormatter.ofPattern("d/M")) + " " + hour
    }
}

@Composable
private fun colorName(light: Light): String? = when (val c = light.color) {
    is LightColor.Xy -> stringResource(R.string.dev_color)
    is LightColor.White -> stringResource(if (c.mirek <= 250) R.string.dev_white_cool else if (c.mirek <= 370) R.string.dev_white_neutral else R.string.dev_white_warm)
    null -> null
}

/** A light (or plug) as a tile: tinted with its colour while on, with its switch, brightness bar and "since" or "last time". */
@Composable
private fun LightTile(light: Light, room: Room, model: StartModel, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val lit = light.on && light.reachable
    val d = device(light, room)
    val toggle = rememberPlugConfirm(d) { model.toggleLight(light) }
    val since = LightSince.since[light.id]
    val off = LightSince.off[light.id]
    val second = when {
        !light.reachable -> stringResource(R.string.unreachable)
        lit -> listOfNotNull(colorName(light), since?.let { stringResource(R.string.start_since, it) }).joinToString(" · ")
            .ifEmpty { stringResource(R.string.state_on) }
        else -> stringResource(R.string.state_off)
    }
    TintTile(Modifier.height(112.dp), if (lit && !light.plug) lightTint(light) else null, onClick, PaddingValues(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 12.dp), selected) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(light.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (light.reachable) {
                Spacer(Modifier.width(8.dp))
                GlassSwitch(light.on, { toggle() })
            }
        }
        Text(second, style = MaterialTheme.typography.bodySmall, color = if (!light.reachable) colors.error else colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.weight(1f))
        val level = light.level
        CeReveal(level.takeIf { lit }) {
            Column {
                GlassProgressBar(it)
                Text("${(it * 100).roundToInt()} %", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelMedium)
            }
        }
        CeReveal(off.takeIf { !lit }) {
            Text(stringResource(R.string.dev_last_time, lastTime(it)), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** The filtered content of one place as cards: the sections of lights, speakers and screens, plugs. */
private fun LazyGridScope.sections(place: Place, c: Content, model: StartModel, selected: String?, onPick: (String) -> Unit) {
    val room = place.room
    if (room != null && c.lights.isNotEmpty()) {
        item(key = "t:l", span = { GridItemSpan(maxLineSpan) }) {
            val on = room.lamps.count { it.on && it.reachable }
            CeItem { SectionTitle(stringResource(R.string.dev_lights_count, on, room.lamps.size)) }
        }
        items(c.lights, key = { "l:" + it.id }) { l -> CeItem { LightTile(l, room, model, selected == "l:" + l.id) { onPick("l:" + l.id) } } }
    }
    if (c.media.isNotEmpty()) {
        item(key = "t:m", span = { GridItemSpan(maxLineSpan) }) { CeItem { SectionTitle(stringResource(R.string.dev_media_count, c.media.size)) } }
        items(c.media, key = { "m:" + it.id }) { m ->
            val d = device(m)
            val isHub = model.hubShown && m.name == model.hub.name
            CeItem { FavoriteTile(d, model, selected == d.key || (isHub && selected == HUB_KEY), showRoom = false) { onPick(if (isHub) HUB_KEY else d.key) } }
        }
    }
    if (room != null && c.plugs.isNotEmpty()) {
        item(key = "t:p", span = { GridItemSpan(maxLineSpan) }) { CeItem { SectionTitle(stringResource(R.string.dev_plugs_title, c.plugs.size)) } }
        items(c.plugs, key = { "p:" + it.id }) { l -> CeItem { LightTile(l, room, model, selected == "l:" + l.id) { onPick("l:" + l.id) } } }
    }
    if (c.lights.isEmpty() && c.media.isEmpty() && c.plugs.isEmpty()) {
        item(key = "t:none", span = { GridItemSpan(maxLineSpan) }) {
            CeItem { Text(stringResource(R.string.dev_nothing), Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium, color = onBackdrop(MaterialTheme.colorScheme.onSurfaceVariant)) }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text.uppercase(), Modifier.padding(start = 8.dp, top = 8.dp, bottom = 2.dp), style = MaterialTheme.typography.labelMedium, color = onBackdrop(MaterialTheme.colorScheme.onSurfaceVariant))
}

/**
 * "Aparatos": a search and a type filter on top, the rooms as text tabs (swipe between them) and, in each, its lights as tinted
 * tiles and its speakers and screens. On a tablet the rooms sit on the left, the chosen one in the middle and the control panel
 * of the chosen device always on the right.
 */
@Composable
fun DevicesTab(app: CehomeApp, state: HomeState, padding: PaddingValues, onMusic: () -> Unit, onSettings: () -> Unit) {
    val model = rememberStartModel(app, state, onMusic)
    val wide = LocalConfiguration.current.screenWidthDp >= WindowTokens.expandedWidth.value
    var kind by rememberSaveable { mutableStateOf(Kind.ALL) }
    var query by rememberSaveable { mutableStateOf("") }
    val places = model.state.places(stringResource(R.string.dev_no_room))
    if (places.isEmpty()) {
        // Nothing connected yet (or nothing answers): the same card as in Home says so, and what to do.
        state.problem?.let { Box(Modifier.fillMaxSize().padding(padding)) { ProblemCard(it, onSettings, app.home::refresh) } }
        return
    }
    if (wide) DevicesWide(app, model, places, padding, kind, { kind = it })
    else DevicesPhone(model, places, padding, kind, { kind = it }, query) { query = it }
}

@Composable
private fun DevicesPhone(model: StartModel, places: List<Place>, padding: PaddingValues, kind: Kind, onKind: (Kind) -> Unit, query: String, onQuery: (String) -> Unit) {
    val pager = rememberPagerState { places.size }
    val tabs = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var searching by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(pager.currentPage) { tabs.animateScrollToItem((pager.currentPage - 1).coerceAtLeast(0)) }
    TellScrolled(null)
    Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding() - 8.dp)) {
        val chips = rememberScrollState()
        Row(Modifier.fillMaxWidth().fadingSides(chips).horizontalScroll(chips).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
 SelectableChip(stringResource(R.string.dev_search), searching || query.isNotEmpty(), { searching = !searching; if (!searching) onQuery("") }, leading = { androidx.compose.material3.Icon(Icons.Filled.Search, null) })
            Kind.entries.forEach { k -> SelectableChip(kindLabel(k), kind == k, { onKind(k) }) }
        }
        CeReveal(searching) { GlassTextField(query, onQuery, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), placeholder = stringResource(R.string.dev_search), singleLine = true) }
        LazyRow(Modifier.fadingSides(tabs), state = tabs, contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
            itemsIndexed(places) { page, place ->
                val selected = pager.currentPage == page
                Text(
                    place.name,
                    Modifier.springClickable(onClick = { scope.launch { pager.animateScrollToPage(page) } }).padding(vertical = 10.dp),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    color = onBackdrop(if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant),
                )
            }
        }
        HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
            val place = places[page]
            val grid = rememberLazyGridState()
            LazyVerticalGrid(
                DeviceColumns, Modifier.fillMaxSize().fadingTop(grid), grid,
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = padding.calculateBottomPadding()),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
            ) { sections(place, place.content(kind, query), model, null) { key -> if (key == HUB_KEY) model.openHub() else model.openDevice(key) } }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DevicesWide(app: CehomeApp, model: StartModel, places: List<Place>, padding: PaddingValues, kind: Kind, onKind: (Kind) -> Unit) {
    val shape = tileShape()
    val colors = MaterialTheme.colorScheme
    var chosen by rememberSaveable { mutableStateOf(0) }
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    val place = places[chosen.coerceIn(0, places.size - 1)]
    val content = place.content(kind, query)
    // The panel shows the picked device if it is still here, else the first one of the room.
    val firstKey = content.lights.firstOrNull()?.let { "l:" + it.id } ?: content.media.firstOrNull()?.let { if (model.hubShown && it.name == model.hub.name) HUB_KEY else "m:" + it.id }
        ?: content.plugs.firstOrNull()?.let { "l:" + it.id }
    val here = (place.room?.lights.orEmpty().map { "l:" + it.id } + place.media.map { "m:" + it.id } + HUB_KEY)
    val shown = picked?.takeIf { it in here } ?: firstKey
    TellScrolled(null)
    Row(Modifier.fillMaxSize().padding(padding), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        // Left: the filter and the rooms with how many lights are on.
        Column(Modifier.width(232.dp).fillMaxHeight().glass(shape, GlassKind.Card).clip(shape).verticalScroll(rememberScrollState()).padding(14.dp)) {
            Text(stringResource(R.string.tab_devices), style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Kind.entries.forEach { k -> SelectableChip(kindLabel(k), kind == k, { onKind(k) }) } }
            GlassTextField(query, { query = it }, Modifier.fillMaxWidth().padding(top = 8.dp), placeholder = stringResource(R.string.dev_search), singleLine = true)
            Spacer(Modifier.height(10.dp))
            Text(stringResource(R.string.start_rooms).uppercase(), Modifier.padding(start = 8.dp, top = 6.dp, bottom = 4.dp), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            places.forEachIndexed { i, p ->
                val on = p.room?.lamps?.count { it.on && it.reachable }
                val sel = p === place
                Row(
                    Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(CeRadius.tile)).background(animatedFill(if (sel) colors.primaryContainer.copy(alpha = 0.9f) else null))
                        .springClickable(onClick = { chosen = i; picked = null }).padding(horizontal = 12.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(p.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (p.room != null && p.room.lamps.isNotEmpty()) Text("$on/${p.room.lamps.size}", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                    // The speakers and screens with their icon: a bare number beside the lights said nothing.
                    if (p.media.isNotEmpty()) {
                        androidx.compose.material3.Icon(SpeakerIcon, null, Modifier.padding(start = 8.dp, end = 3.dp).size(14.dp), tint = colors.onSurfaceVariant)
                        Text(p.media.size.toString(), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                    }
                }
            }
        }
        // Middle: the chosen room with all its devices.
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(place.name, style = MaterialTheme.typography.headlineSmall, color = onBackdrop(colors.onSurface))
                    place.room?.let { r ->
                        Text(
                            stringResource(R.string.dev_room_summary, r.lamps.count { it.on && it.reachable }, r.lamps.size, place.media.size),
                            style = MaterialTheme.typography.bodySmall, color = onBackdrop(colors.onSurfaceVariant),
                        )
                    }
                }
                place.room?.let { r ->
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (r.lamps.isNotEmpty()) SoftButton(stringResource(R.string.room_turn_lights_off), { model.roomOff(r) })
                        r.scenes.take(3).forEach { s -> SelectableChip(s.name, s.active, { model.recall(s) }) }
                    }
                }
            }
            val grid = rememberLazyGridState()
            LazyVerticalGrid(
                GridCells.Adaptive(190.dp), Modifier.weight(1f).fillMaxWidth().fadingTop(grid), grid,
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
            ) { sections(place, content, model, shown) { picked = it } }
        }
        // Right: the control panel of the chosen device, always there.
        Box(Modifier.width(352.dp).fillMaxHeight().glass(shape, GlassKind.Card).clip(shape)) {
            CeSwap(shown, Modifier.fillMaxSize()) { key ->
                if (key == null) Text(stringResource(R.string.dev_pick), Modifier.padding(18.dp), color = colors.onSurfaceVariant)
                else CompositionLocalProvider(LocalInPanel provides true, LocalFixedPanel provides true) {
                    if (key == HUB_KEY) HubScreen(app) { picked = null }
                    else DetailScreen(app, key, { picked = null }, null)
                }
            }
        }
    }
}

@Composable
fun roomStatus(room: Room): String {
    val on = room.lamps.count { it.on && it.reachable }
    val lights = if (on == 0) stringResource(R.string.room_all_off) else pluralStringResource(R.plurals.room_lights_on, on, on)
    // Only rooms with a Hue temperature sensor show it.
    return room.temperature?.let { stringResource(R.string.room_with_temperature, lights, String.format(java.util.Locale.getDefault(), "%.1f", it)) } ?: lights
}
