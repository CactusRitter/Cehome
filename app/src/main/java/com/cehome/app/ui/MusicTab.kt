package com.cehome.app.ui

import com.ce.kit.ui.GridViewIcon
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.background
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ce.kit.log.AppLog
import com.ce.kit.ui.AccentButton
import com.ce.kit.ui.PlainIconButton
import com.ce.kit.ui.springClickable
import com.ce.kit.ui.glass.GlassIconButton
import com.ce.kit.ui.glass.GlassKind
import com.ce.kit.ui.glass.GlassSlider
import com.ce.kit.ui.glass.glass
import com.ce.kit.ui.glass.onBackdrop
import com.ce.kit.ui.theme.Edge
import com.ce.kit.ui.theme.LocalSkin
import com.ce.kit.ui.theme.Skin
import com.ce.kit.ui.settings.SettingsCard
import com.cehome.app.CehomeApp
import com.cehome.app.R
import com.cehome.app.spotify.MusicState
import com.cehome.app.spotify.Playlist
import com.cehome.app.spotify.SpotifyDevice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

private val images = OkHttpClient()

/** A picture from the internet (a cover), or null while it loads or if it cannot. */
@Composable
fun rememberWebImage(url: String?): ImageBitmap? = produceState<ImageBitmap?>(null, url) {
    value = if (url == null) null else withContext(Dispatchers.IO) {
        runCatching { images.newCall(Request.Builder().url(url).build()).execute().use { BitmapFactory.decodeStream(it.body.byteStream())?.asImageBitmap() } }.getOrNull()
    }
}.value

/** Spotify: what is playing and where, the speakers to send it to, and the playlists. */
@Composable
fun MusicTab(app: CehomeApp, padding: PaddingValues, onConnections: () -> Unit) {
    val spotify = app.spotify
    val state by spotify.state.collectAsState()
    val scope = rememberCoroutineScope()
    var failed by remember { mutableStateOf(false) }
    fun run(block: suspend () -> Unit) = scope.launch {
        runCatching { block() }.onFailure { AppLog.e("Music", "command failed", it); failed = true }
    }
    val settings by app.settings.state.collectAsState()
    val house by app.home.state.collectAsState()
    // While the tab is open, what plays is read again every few seconds (another phone may change it).
    LaunchedEffect(state.signedIn) {
        while (state.signedIn) { runCatching { spotify.refresh() }; delay(5_000) }
    }
    LaunchedEffect(failed) { if (failed) { delay(3_000); failed = false } }

    val full: androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
    LazyVerticalGrid(
        GridCells.Adaptive(156.dp),
        Modifier.fillMaxSize(),
        contentPadding = padding,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (!state.configured || !state.signedIn) {
            item(span = full) {
                SettingsCard {
                    Text(stringResource(R.string.spotify_connect_title), style = MaterialTheme.typography.titleSmall)
                    Text(
                        stringResource(if (state.configured) R.string.spotify_connect_body else R.string.spotify_not_configured),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    AccentButton(stringResource(R.string.spotify_go_settings), onConnections, icon = MusicIcon)
                }
            }
            return@LazyVerticalGrid
        }
        item(span = full) {
            NowPlayingCard(
                state, failed,
                PlayerActions(
                    previous = { run { spotify.previous() } },
                    togglePlay = { playing -> run { if (playing) spotify.pause() else spotify.play(state.now?.device?.id ?: state.devices.firstOrNull()?.id) } },
                    next = { run { spotify.next() } },
                    seek = { ms -> run { spotify.seek(ms) } },
                    volume = { percent -> run { spotify.volume(percent) } },
                ),
            )
        }
        // The speakers of the house (Google Home, listed even when Spotify does not know them) and the rest Spotify lists.
        val houseOnly = house.media.filter { m -> state.devices.none { it.name.equals(m.name, ignoreCase = true) } }
        if (state.devices.isNotEmpty() || houseOnly.isNotEmpty()) {
            item(span = full) { BackdropTitle(stringResource(R.string.music_speakers)) }
            items(state.devices, key = { "d:" + it.id }) { device -> SpeakerTile(device) { run { spotify.transfer(device.id) } } }
            items(houseOnly, key = { "h:" + it.id }) { media ->
                ControlTile(
                    icon = SpeakerIcon,
                    name = media.name,
                    status = stringResource(if (media.online) R.string.music_play_here else R.string.unreachable),
                    on = false,
                    enabled = media.online,
                    onToggle = { run { spotify.deviceNamed(media.name)?.let { spotify.transfer(it) } } },
                )
            }
        }
        playlists(state.playlists, settings.playlistsAsList, padding, app.settings::setPlaylistsAsList) { list ->
            run { spotify.playContext(list.uri, state.now?.device?.id ?: state.devices.firstOrNull()?.id) }
        }
    }
}

/** Your playlists: covers side by side or one row each, with the button that switches between the two. */
internal fun LazyGridScope.playlists(lists: List<Playlist>, asList: Boolean, padding: PaddingValues, onAsList: (Boolean) -> Unit, onPlay: (Playlist) -> Unit) {
    if (lists.isEmpty()) return
    val full: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
    item(key = "playlistsTitle", span = full) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackdropTitle(stringResource(R.string.music_playlists), Modifier.weight(1f))
            PlainIconButton(
                if (asList) GridViewIcon else ListViewIcon,
                stringResource(if (asList) R.string.view_as_covers else R.string.view_as_list),
                { onAsList(!asList) },
                tint = onBackdrop(MaterialTheme.colorScheme.onSurfaceVariant),
            )
        }
    }
    if (asList) {
        items(lists, key = { "p:" + it.uri }, span = { full() }) { list -> PlaylistRow(list) { onPlay(list) } }
    } else {
        item(key = "playlistsCovers", span = full) {
            // The row reaches the edges of the screen, so the shadow of the first card is not cut by the tab's margin.
            LazyRow(
                Modifier.ignoreSides(padding),
                contentPadding = PaddingValues(start = padding.calculateStartPadding(LocalLayoutDirection.current), end = padding.calculateEndPadding(LocalLayoutDirection.current)),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(lists, key = { it.uri }) { list -> PlaylistCard(list) { onPlay(list) } }
            }
        }
    }
}

/** As wide as the parent plus its side [padding]. */
private fun Modifier.ignoreSides(padding: PaddingValues) = layout { measurable, constraints ->
    val start = padding.calculateStartPadding(layoutDirection).roundToPx()
    val sides = start + padding.calculateEndPadding(layoutDirection).roundToPx()
    val placeable = measurable.measure(constraints.copy(minWidth = constraints.maxWidth + sides, maxWidth = constraints.maxWidth + sides))
    layout(constraints.maxWidth, placeable.height) { placeable.placeRelative(-start, 0) }
}

/** What the player's buttons do; the screen gives them, so the player itself only draws. */
internal class PlayerActions(val previous: () -> Unit, val togglePlay: (playing: Boolean) -> Unit, val next: () -> Unit, val seek: (Long) -> Unit, val volume: (Int) -> Unit)

@Composable
internal fun NowPlayingCard(state: MusicState, failed: Boolean, actions: PlayerActions) {
    val now = state.now
    val shape = tileShape()
    val skin = LocalSkin.current
    val coverShape = RoundedCornerShape(28.dp)
    val colors = MaterialTheme.colorScheme
    val art = rememberWebImage(now?.artUrl)
    // The bar moves by itself between readings (every few seconds); a drag shows where it will jump to.
    var tick by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(now?.playing, now?.readAt) { while (now?.playing == true) { tick = System.currentTimeMillis(); delay(1_000) } }
    var drag by remember { mutableStateOf<Float?>(null) }
    val length = now?.durationMs ?: 0L
    val position = when {
        now == null -> 0L
        now.playing -> (now.progressMs + (tick - now.readAt)).coerceIn(0L, maxOf(length, 0L))
        else -> now.progressMs
    }
    val fraction = drag ?: if (length > 0) (position.toFloat() / length).coerceIn(0f, 1f) else 0f
    Box(Modifier.fillMaxWidth().glass(shape, GlassKind.Card).clip(shape)) {
        // The cover, blurred, is the background of the whole player.
        if (art != null) Image(art, null, Modifier.matchParentSize().blur(56.dp, BlurredEdgeTreatment.Unbounded), contentScale = ContentScale.Crop)
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(colors.surface.copy(alpha = if (art != null) 0.30f else 0f), colors.surface.copy(alpha = if (art != null) 0.78f else 0f)))))
        Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(
                Modifier.fillMaxWidth(0.7f).aspectRatio(1f)
                    // Only glass has a soft shadow; the other looks draw their own edge and shadow in glass().
                    .then(if (skin.skin == Skin.GLASS) Modifier.shadow(24.dp, coverShape) else Modifier)
                    .glass(coverShape, GlassKind.Card)
                    // The bevel of Retro 98 is drawn under the content: the cover leaves it in sight.
                    .padding(if (skin.edge == Edge.BEVEL) 2.dp else 0.dp)
                    .clip(skin.shape(coverShape)),
                contentAlignment = Alignment.Center,
            ) {
                if (art != null) Image(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else Icon(MusicIcon, null, Modifier.size(56.dp), tint = colors.onSurfaceVariant)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    now?.title?.takeIf { it.isNotEmpty() } ?: stringResource(R.string.music_nothing),
                    style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                )
                if (!now?.artist.isNullOrEmpty()) Text(now!!.artist, style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val where = when {
                    failed -> stringResource(R.string.command_failed)
                    now?.device != null -> stringResource(R.string.music_on_device, now.device.name)
                    else -> null
                }
                if (where != null) Text(where, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = if (failed) colors.error else colors.primary, maxLines = 1)
            }
            if (length > 0) Column(Modifier.fillMaxWidth()) {
                GlassSlider(fraction, { drag = it }, Modifier.fillMaxWidth(), onValueChangeFinished = { drag?.let { f -> actions.seek((f * length).toLong()) }; drag = null })
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(clock((fraction * length).toLong()), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    Text(clock(length), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(PreviousIcon, stringResource(R.string.music_previous), { actions.previous() })
                val playing = now?.playing == true
                GlassIconButton(if (playing) PauseIcon else PlayIcon, stringResource(if (playing) R.string.music_pause else R.string.music_play), {
                    actions.togglePlay(playing)
                }, Modifier.size(72.dp))
                GlassIconButton(NextIcon, stringResource(R.string.music_next), { actions.next() })
            }
            now?.device?.volume?.let { volume ->
                var shown by remember(now.device.id) { mutableStateOf(volume / 100f) }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(VolumeIcon, stringResource(R.string.volume), Modifier.size(22.dp), tint = colors.onSurfaceVariant)
                    GlassSlider(shown, { shown = it }, Modifier.weight(1f), onValueChangeFinished = { actions.volume((shown * 100).toInt()) })
                }
            }
        }
    }
}

/** 3:07 from milliseconds. */
private fun clock(ms: Long): String = (ms / 1000).let { "%d:%02d".format(it / 60, it % 60) }

@Composable
private fun SpeakerTile(device: SpotifyDevice, onClick: () -> Unit) {
    ControlTile(
        icon = if (device.type.equals("Smartphone", true)) PhoneIcon else SpeakerIcon,
        name = device.name,
        status = stringResource(if (device.active) R.string.music_playing_here else R.string.music_play_here),
        on = device.active,
        enabled = true,
        onToggle = onClick,
    )
}

@Composable
private fun PlaylistCard(list: Playlist, onClick: () -> Unit) {
    val shape = tileShape()
    Column(Modifier.width(132.dp).glass(shape, GlassKind.Card).springClickable(onClick = onClick).padding(10.dp)) {
        PlaylistCover(list, 112.dp)
        Spacer(Modifier.height(8.dp))
        // Always two lines, so every card has the same height.
        Text(list.name, style = MaterialTheme.typography.bodyMedium, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun PlaylistRow(list: Playlist, onClick: () -> Unit) {
    val shape = tileShape()
    Row(
        Modifier.fillMaxWidth().glass(shape, GlassKind.Card).clip(shape).springClickable(onClick = onClick).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlaylistCover(list, 52.dp)
        Spacer(Modifier.width(14.dp))
        Text(list.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun PlaylistCover(list: Playlist, size: Dp) {
    val art = rememberWebImage(list.imageUrl)
    Box(Modifier.size(size).clip(LocalSkin.current.shape(RoundedCornerShape(16.dp))), contentAlignment = Alignment.Center) {
        if (art != null) Image(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Icon(MusicIcon, null, Modifier.size(size * 0.3f + 8.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
