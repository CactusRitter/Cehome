package com.cehome.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import com.ce.kit.ui.WindowTokens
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
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ce.kit.ui.SelectableChip
import com.ce.kit.ui.glass.glassSpring
import com.ce.kit.ui.glass.onBackdrop
import com.ce.kit.ui.AccentButton
import com.ce.kit.ui.SoftButton
import com.ce.kit.ui.springClickable
import com.cehome.app.R
import com.cehome.app.home.HomeRepository
import com.cehome.app.home.HomeState
import com.cehome.app.home.Room
import kotlinx.coroutines.launch

/** Cards in two columns (more on a tablet). */
val DeviceColumns = GridCells.Adaptive(164.dp)

/** Every device, with a text tab per room on top (swipe between them); in "All", rooms fold and unfold. */
@Composable
fun DevicesTab(home: HomeRepository, state: HomeState, padding: PaddingValues) {
    val open = LocalDetail.current
    val pager = rememberPagerState { state.rooms.size + 1 }
    val tabs = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var folded by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(pager.currentPage) { tabs.animateScrollToItem((pager.currentPage - 1).coerceAtLeast(0)) }

    fun LazyGridScope.cards(list: List<Device>) = items(list, key = { it.key }) { d ->
        DeviceCard(d, { toggle(home, state, d.key) }, { open.value = d.key })
    }

    Column(Modifier.fillMaxSize()) {
        LazyRow(state = tabs, contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
            items((0..state.rooms.size).toList()) { page ->
                val selected = pager.currentPage == page
                Text(
                    if (page == 0) stringResource(R.string.all_devices) else state.rooms.getOrNull(page - 1)?.name.orEmpty(),
                    Modifier.springClickable(onClick = { scope.launch { pager.animateScrollToPage(page) } }).padding(vertical = 10.dp),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    color = onBackdrop(if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant),
                )
            }
        }
        HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
            BoxWithConstraints(Modifier.fillMaxSize()) {
            // A wide window (tablet, open foldable): "All" puts the rooms side by side, each a block with its own devices.
            if (page == 0 && maxWidth >= WindowTokens.expandedWidth) {
                RoomBlocks(home, state, padding, folded) { folded = it }
                return@BoxWithConstraints
            }
            LazyVerticalGrid(
                DeviceColumns,
                Modifier.fillMaxSize(),
                contentPadding = padding,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (page == 0) {
                    val lost = state.lost()
                    if (lost.isNotEmpty()) {
                        item(key = "h:lost", span = { GridItemSpan(maxLineSpan) }) { SectionHeader(stringResource(R.string.lost_title), true, null) }
                        items(lost, key = { "lost:" + it.key }) { d ->
                            DeviceCard(d, { toggle(home, state, d.key) }, { open.value = d.key }, showRoom = true)
                        }
                    }
                    for (room in state.rooms) {
                        val closed = room.id in folded.split(',')
                        item(key = "h:" + room.id, span = { GridItemSpan(maxLineSpan) }) {
                            SectionHeader(room.name, !closed) {
                                val now = folded.split(',').filter { it.isNotEmpty() }
                                folded = (if (closed) now - room.id else now + room.id).joinToString(",")
                            }
                        }
                        if (!closed) cards(room.lights.map { device(it, room) } + state.media.filter { it.room == room.name }.map { device(it) })
                    }
                    val loose = state.media.filter { m -> state.rooms.none { it.name == m.room } }
                    if (loose.isNotEmpty()) {
                        item(key = "h:media", span = { GridItemSpan(maxLineSpan) }) { SectionHeader(stringResource(R.string.media_title), true, null) }
                        cards(loose.map { device(it) })
                    }
                } else state.rooms.getOrNull(page - 1)?.let { room ->
                    item(key = "sum:" + room.id, span = { GridItemSpan(maxLineSpan) }) { RoomSummary(room, home) { open.value = "r:" + room.id } }
                    cards(room.lights.map { device(it, room) } + state.media.filter { it.room == room.name }.map { device(it) })
                }
            }
            }
        }
    }
}

/** "All" on a wide window: every room a block of two-column cards, the blocks laid out in columns like a masonry wall. */
@Composable
private fun RoomBlocks(home: HomeRepository, state: HomeState, padding: PaddingValues, folded: String, onFold: (String) -> Unit) {
    val open = LocalDetail.current
    val lost = state.lost()
    val loose = state.media.filter { m -> state.rooms.none { it.name == m.room } }
    LazyVerticalStaggeredGrid(
        StaggeredGridCells.Adaptive(340.dp),
        Modifier.fillMaxSize(),
        contentPadding = padding,
        horizontalArrangement = Arrangement.spacedBy(24.dp),
        verticalItemSpacing = 8.dp,
    ) {
        if (lost.isNotEmpty()) item(key = "lost", span = StaggeredGridItemSpan.FullLine) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionHeader(stringResource(R.string.lost_title), true, null)
                CardPairs(lost) { d -> DeviceCard(d, { toggle(home, state, d.key) }, { open.value = d.key }, showRoom = true) }
            }
        }
        state.rooms.forEach { room ->
            item(key = "r:" + room.id) {
                val closed = room.id in folded.split(',')
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(room.name, !closed) {
                        val now = folded.split(',').filter { it.isNotEmpty() }
                        onFold((if (closed) now - room.id else now + room.id).joinToString(","))
                    }
                    if (!closed) CardPairs(room.lights.map { device(it, room) } + state.media.filter { it.room == room.name }.map { device(it) }) { d ->
                        DeviceCard(d, { toggle(home, state, d.key) }, { open.value = d.key })
                    }
                }
            }
        }
        if (loose.isNotEmpty()) item(key = "media") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionHeader(stringResource(R.string.media_title), true, null)
                CardPairs(loose.map { device(it) }) { d -> DeviceCard(d, { toggle(home, state, d.key) }, { open.value = d.key }) }
            }
        }
    }
}

/** Cards two by two, as the phone's grid shows them. */
@Composable
private fun CardPairs(list: List<Device>, card: @Composable (Device) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        list.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { androidx.compose.foundation.layout.Box(Modifier.weight(1f)) { card(it) } }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String, expanded: Boolean, onClick: (() -> Unit)?) {
    val turn by animateFloatAsState(if (expanded) 180f else 0f, glassSpring(), label = "chevron")
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.springClickable(onClick = onClick) else Modifier).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = onBackdrop(MaterialTheme.colorScheme.onSurface))
        if (onClick != null) Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.rotate(turn), tint = onBackdrop(MaterialTheme.colorScheme.onSurfaceVariant))
    }
}

/**
 * On top of a room: one button to turn its lights on and one to turn them off (never its plugs), then "Brightness"
 * (the room's own screen) and its Hue scenes.
 */
@Composable
private fun RoomSummary(room: Room, home: HomeRepository, onOpen: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (room.lamps.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val allOn = room.lamps.filter { it.reachable }.all { it.on }
            if (allOn) SoftButton(stringResource(R.string.room_turn_lights_on), { home.setRoom(room, true) }, Modifier.weight(1f), icon = LightIcon)
            else AccentButton(stringResource(R.string.room_turn_lights_on), { home.setRoom(room, true) }, Modifier.weight(1f), icon = LightIcon)
            SoftButton(stringResource(R.string.room_turn_lights_off), { home.setRoom(room, false) }, Modifier.weight(1f), icon = PowerIcon)
        }
        val scenesState = androidx.compose.foundation.lazy.rememberLazyListState()
        LazyRow(Modifier.ownsHorizontalDrags(scenesState), state = scenesState, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item { SelectableChip(stringResource(R.string.brightness), false, onOpen) }
            items(room.scenes, key = { it.id }) { scene -> SelectableChip(scene.name, scene.active, { home.recall(scene) }) }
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
