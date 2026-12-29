package com.cehome.app.ui

import com.ce.kit.ui.fadingTop
import com.ce.kit.ui.animatedFill
import com.ce.kit.ui.CeSwap
import com.ce.kit.ui.CeItem
import kotlin.math.roundToInt
import com.ce.kit.ui.CeRadius
import android.graphics.BitmapFactory
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ce.kit.log.AppLog
import com.ce.kit.ui.AccentButton
import com.ce.kit.ui.GridViewIcon
import com.ce.kit.ui.PlainIconButton
import com.ce.kit.ui.SelectableChip
import com.ce.kit.ui.glass.GlassKind
import com.ce.kit.ui.glass.GlassSlider
import com.ce.kit.ui.glass.glass
import com.ce.kit.ui.glass.glassSpring
import com.ce.kit.ui.glass.onBackdrop
import com.ce.kit.ui.settings.SettingsCard
import com.ce.kit.ui.springClickable
import com.ce.kit.ui.theme.LocalSkin
import com.ce.kit.ui.theme.Skin
import com.cehome.app.CehomeApp
import com.ce.kit.ui.GlassDialog
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import android.content.Intent
import com.cehome.app.R
import com.cehome.app.spotify.MusicState
import com.cehome.app.spotify.Playlist
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

internal val images = OkHttpClient()

/** A picture from the internet (a cover), or null while it loads or if it cannot. */
@Composable
fun rememberWebImage(url: String?): ImageBitmap? = produceState<ImageBitmap?>(null, url) {
    value = if (url == null) null else withContext(Dispatchers.IO) {
        runCatching { images.newCall(Request.Builder().url(url).build()).execute().use { BitmapFactory.decodeStream(it.body.byteStream())?.asImageBitmap() } }.getOrNull()
    }
}.value


/** A speaker or screen the music can be sent to: one Spotify lists (has an [id]) or one of the house that Spotify does not know yet. */
internal class Target(val id: String?, val name: String, val volume: Int?, val active: Boolean, val online: Boolean = true, val phone: Boolean = false)

/** What the player's buttons do; the screen gives them, so the player itself only draws. */
internal class PlayerActions(val previous: () -> Unit, val togglePlay: (playing: Boolean) -> Unit, val next: () -> Unit, val seek: (Long) -> Unit, val volume: (Int) -> Unit)

/** Spotify: what is playing and where, the speakers to send it to, the queue and the playlists. */
@Composable
fun MusicTab(app: CehomeApp, padding: PaddingValues, onConnections: () -> Unit) {
    val spotify = app.spotify
    val real by spotify.state.collectAsState()
    val state = real
    val scope = rememberCoroutineScope()
    var failed by remember { mutableStateOf(false) }
    fun run(block: suspend () -> Unit) { scope.launch { runCatching { block() }.onFailure { AppLog.e("Music", "command failed", it); failed = true } } }
    val settings by app.settings.state.collectAsState()
    val house by app.home.state.collectAsState()
    // While the tab is open, what plays is read again every few seconds (another phone may change it).
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(real.signedIn, owner) {
        if (real.signedIn) owner.everyOnScreen(5_000) { runCatching { spotify.refresh() } }
    }
    LaunchedEffect(failed) { if (failed) { delay(3_000); failed = false } }

    TellScrolled(null)
    if (!state.configured || !state.signedIn) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
            item {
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
        }
        return
    }
    val actions = PlayerActions(
        previous = { run { spotify.previous() } },
        togglePlay = { playing -> run { if (playing) spotify.pause() else spotify.play(state.now?.device?.id ?: state.devices.firstOrNull()?.id) } },
        next = { run { spotify.next() } },
        seek = { ms -> run { spotify.seek(ms) } },
        volume = { percent -> run { spotify.volume(percent) } },
    )
    // The speakers of the house (Google Home, listed even when Spotify does not know them) and the rest Spotify lists.
    val houseOnly = house.media.filter { m -> !m.screen && state.devices.none { it.name.equals(m.name, ignoreCase = true) } }
    val targets = state.devices.map { Target(it.id, it.name, it.volume, it.active, phone = it.type.equals("Smartphone", true)) } +
        houseOnly.map { Target(null, it.name, null, false, it.online) }
    // A Google speaker that has been quiet for a while is not on Spotify's list, and Spotify refuses to start on it from another
    // app (404): only Spotify's own app can wake it. Say so instead of doing nothing.
    val sheet = LocalSheet.current
    val send: (Target) -> Unit = { t ->
        run {
            val id = t.id ?: spotify.deviceNamed(t.name)
            if (id != null) spotify.transfer(id)
            else {
                AppLog.i("Music", "Spotify does not list ${t.name}")
                sheet.value = { AsleepDialog(t.name, onFailed = { failed = true }) { sheet.value = null } }
            }
        }
    }
    val play: (Playlist) -> Unit = { list -> run { spotify.playContext(list.uri, state.now?.device?.id ?: state.devices.firstOrNull()?.id) } }
    val cover = rememberCover(state.now?.artUrl)
    val tint by animateColorAsState(cover?.color ?: Color.Transparent, glassSpring(), label = "tabTint")
    val tint2 by animateColorAsState(cover?.second ?: cover?.color ?: Color.Transparent, glassSpring(), label = "tabTint2")
    val wide = LocalConfiguration.current.screenWidthDp >= 840
    Box(Modifier.fillMaxSize()) {
        // The whole tab takes the colour of the cover, strongest at the top and fading out down the screen.
        Box(
            Modifier.matchParentSize().graphicsLayer(compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen).drawBehind {
                // Soft spots of the cover's colours, as in the mock-up but faint: one at the top left, one lower right, one in the middle.
                fun spot(c: Color, a: Float, x: Float, y: Float, r: Float) = drawRect(Brush.radialGradient(listOf(c.copy(alpha = c.alpha * a), Color.Transparent), Offset(size.width * x, size.height * y), size.maxDimension * r))
                spot(tint, 0.30f, 0.15f, 0.10f, 0.60f)
                spot(tint2, 0.24f, 0.90f, 0.42f, 0.55f)
                spot(tint, 0.14f, 0.30f, 0.85f, 0.50f)
                // Fades in from the top edge of the tab, so there is no visible line where it starts.
                drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.10f to Color.Black), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
            },
        )
        if (wide) MusicWide(state, cover, failed, actions, targets, send, play, padding)
        else MusicPhone(state, cover, failed, actions, targets, send, play, padding, settings.playlistsAsList, app.settings::setPlaylistsAsList)
    }
}

/** A speaker only Spotify's own app can wake: says it and opens Spotify. */
@Composable
private fun AsleepDialog(speaker: String, onFailed: () -> Unit, onClose: () -> Unit) {
    var shown by remember { mutableStateOf(true) }
    val context = LocalContext.current
    GlassDialog(
        visible = shown,
        title = stringResource(R.string.music_asleep_title, speaker),
        message = stringResource(R.string.music_asleep_body, speaker),
        confirmLabel = stringResource(R.string.music_open_spotify),
        onConfirm = {
            shown = false
            onClose()
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, "spotify:".toUri()).setPackage("com.spotify.music")) }
                .onFailure { AppLog.e("Music", "Spotify could not be opened", it); onFailed() }
        },
        onDismiss = { shown = false; onClose() },
    )
}

/** The playlist or album the music comes from, by name (null when Spotify does not say or it is not one of the user's). */
private fun MusicState.contextName(): String? = now?.contextUri?.let { uri -> (playlists + albums + recent).firstOrNull { it.uri == uri }?.name }

@Composable
private fun MusicPhone(
    state: MusicState, cover: CoverArt?, failed: Boolean, actions: PlayerActions, targets: List<Target>,
    onTarget: (Target) -> Unit, onPlay: (Playlist) -> Unit, padding: PaddingValues, asList: Boolean, onAsList: (Boolean) -> Unit,
) {
    val dir = LocalLayoutDirection.current
    val side = PaddingValues(start = padding.calculateStartPadding(dir), end = padding.calculateEndPadding(dir))
    Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
        // The row that tells where it plays stays in place while the rest scrolls.
        if (targets.isNotEmpty()) {
            BackdropTitle(stringResource(R.string.mus_play_on), Modifier.padding(side))
            LazyRow(contentPadding = side, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(targets, key = { it.id ?: it.name }) { t ->
                    SelectableChip(
                        if (t.active && t.volume != null) "${t.name} · ${t.volume}" else t.name, t.active, { onTarget(t) },
                        leading = if (t.active) ({ Icon(SpeakerIcon, null, Modifier.size(16.dp)) }) else null,
                    )
                }
            }
        }
        val list = androidx.compose.foundation.lazy.rememberLazyListState()
        LazyColumn(Modifier.weight(1f).fadingTop(list), list, contentPadding = PaddingValues(start = side.calculateStartPadding(dir), end = side.calculateEndPadding(dir), top = 10.dp, bottom = padding.calculateBottomPadding()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item(key = "player") { PlayerCard(state, cover, failed, actions, coverSize = 104.dp, wide = false, withVolume = true) }
            if (state.playlists.isNotEmpty()) {
                item(key = "playlistsTitle") {
                    CeItem { Row(verticalAlignment = Alignment.CenterVertically) {
                        BackdropTitle(stringResource(R.string.music_playlists), Modifier.weight(1f))
                        PlainIconButton(
                            if (asList) GridViewIcon else ListViewIcon,
                            stringResource(if (asList) R.string.view_as_covers else R.string.view_as_list),
                            { onAsList(!asList) },
                            tint = onBackdrop(MaterialTheme.colorScheme.onSurfaceVariant),
                        )
                    } }
                }
                if (asList) items(state.playlists, key = { "p:" + it.uri }) { list -> CeItem { PlaylistRow(list) { onPlay(list) } } }
                else item(key = "playlists") { CeItem { CoverRow(state.playlists, 132.dp, side, onPlay) } }
            }
            if (state.recent.isNotEmpty()) {
                item(key = "recentTitle") { CeItem { BackdropTitle(stringResource(R.string.mus_recent)) } }
                item(key = "recent") { CeItem { CoverRow(state.recent, 132.dp, side, onPlay) } }
            }
        }
    }
}

/** Covers side by side, each with a shadow of its own colour; the row reaches the edges so the shadows are not cut. */
@Composable
private fun CoverRow(items: List<Playlist>, size: Dp, side: PaddingValues, onPlay: (Playlist) -> Unit) {
    val dir = LocalLayoutDirection.current
    LazyRow(
        Modifier.ignoreSides(side),
        contentPadding = PaddingValues(start = side.calculateStartPadding(dir), end = side.calculateEndPadding(dir), top = 4.dp, bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) { items(items, key = { it.uri }) { CoverTile(it, size) { onPlay(it) } } }
}

@Composable
private fun MusicWide(
    state: MusicState, cover: CoverArt?, failed: Boolean, actions: PlayerActions, targets: List<Target>,
    onTarget: (Target) -> Unit, onPlay: (Playlist) -> Unit, padding: PaddingValues,
) {
    val shape = tileShape()
    val colors = MaterialTheme.colorScheme
    var library by rememberSaveable { mutableIntStateOf(0) }
    val active = targets.firstOrNull { it.active }
    Row(Modifier.fillMaxSize().padding(padding), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        // Left: where it plays, its volume and what to browse.
        Column(Modifier.width(232.dp).fillMaxHeight().glass(shape, GlassKind.Card).clip(shape).verticalScroll(rememberScrollState()).padding(14.dp)) {
            Text(stringResource(R.string.tab_music), style = MaterialTheme.typography.titleLarge)
            PanelTitle(stringResource(R.string.mus_play_on))
            targets.forEach { t ->
                val sel = t.active
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(CeRadius.tile)).background(animatedFill(if (sel) colors.primaryContainer.copy(alpha = 0.9f) else null))
                        .springClickable(onClick = { onTarget(t) }).padding(horizontal = 12.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(t.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        when { sel && t.volume != null -> "♪ ${t.volume}"; t.online -> stringResource(R.string.mus_free); else -> stringResource(R.string.unreachable) },
                        style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant, maxLines = 1,
                    )
                }
            }
            if (active?.volume != null) {
                PanelTitle(stringResource(R.string.mus_volume_of, active.name))
                var shown by remember(active.name, active.volume) { mutableStateOf(active.volume / 100f) }
                GlassSlider(shown, { shown = it }, Modifier.fillMaxWidth(), onValueChangeFinished = { actions.volume((shown * 100).roundToInt()) })
            }
            PanelTitle(stringResource(R.string.mus_library))
            listOf(R.string.mus_playlists to state.playlists, R.string.mus_albums to state.albums).forEachIndexed { i, (label, items) ->
                if (i == 0 || items.isNotEmpty()) Text(
                    stringResource(label),
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(CeRadius.tile)).background(animatedFill(if (library == i) colors.primaryContainer.copy(alpha = 0.9f) else null))
                        .springClickable(onClick = { library = i }).padding(horizontal = 12.dp, vertical = 11.dp),
                    style = MaterialTheme.typography.bodyMedium, fontWeight = if (library == i) FontWeight.Bold else FontWeight.Normal,
                )
            }
        }
        // Middle: the player, the library and what was played last.
        val middle = rememberScrollState()
        Column(Modifier.weight(1f).fillMaxHeight().fadingTop(middle).verticalScroll(middle), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PlayerCard(state, cover, failed, actions, coverSize = 168.dp, wide = true, withVolume = false)
            val shown = if (library == 1 && state.albums.isNotEmpty()) state.albums else state.playlists
            val none = PaddingValues()
            if (shown.isNotEmpty()) CeSwap(shown, Modifier.fillMaxWidth(), contentKey = { it === state.albums }) { list ->
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    BackdropTitle(stringResource(if (list === state.albums) R.string.mus_albums else R.string.music_playlists))
                    CoverRow(list, 118.dp, none, onPlay)
                }
            }
            if (state.recent.isNotEmpty()) {
                BackdropTitle(stringResource(R.string.mus_recent))
                CoverRow(state.recent, 118.dp, none, onPlay)
            }
        }
        // Right: what comes next.
        if (state.queue.isNotEmpty()) Column(Modifier.width(280.dp).fillMaxHeight().glass(shape, GlassKind.Card).clip(shape).padding(14.dp)) {
            Text(stringResource(R.string.mus_up_next), style = MaterialTheme.typography.titleMedium)
            state.contextName()?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            Spacer(Modifier.height(8.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(state.queue) { _, track ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Cover(track.artUrl, 40.dp, LocalSkin.current.shape(RoundedCornerShape(CeRadius.field)))
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(track.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(track.artist, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PanelTitle(text: String) {
    Text(text.uppercase(), Modifier.padding(start = 8.dp, top = 14.dp, bottom = 4.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** As wide as the parent plus its side [padding]. */
private fun Modifier.ignoreSides(padding: PaddingValues) = layout { measurable, constraints ->
    val start = padding.calculateStartPadding(layoutDirection).roundToPx()
    val sides = start + padding.calculateEndPadding(layoutDirection).roundToPx()
    val placeable = measurable.measure(constraints.copy(minWidth = constraints.maxWidth + sides, maxWidth = constraints.maxWidth + sides))
    layout(constraints.maxWidth, placeable.height) { placeable.placeRelative(-start, 0) }
}

/** Colours of the player, chosen from what is really behind them. */
private class PlayerLook(val ink: Color, val soft: Color, val accent: Color, val onAccent: Color, val volume: Color)

private const val SURFACE_VEIL = 0.40f
private const val TINT_VEIL = 0.32f

/**
 * The player: frosted glass with the cover, blurred, behind it and the cover's dominant colour as a translucent tint.
 * The ink is light or dark by the contrast it really has on that ground, and the controls take the dominant colour
 * (moved until they read well). Without a cover it is the plain glass card of the look.
 */
@Composable
internal fun PlayerCard(state: MusicState, cover: CoverArt?, failed: Boolean, actions: PlayerActions, coverSize: Dp, wide: Boolean, withVolume: Boolean) {
    val now = state.now
    val shape = tileShape()
    val colors = MaterialTheme.colorScheme
    val tint = cover?.color
    // What the card looks like behind the text: the cover's average, a veil of the surface and the tint over it.
    val tint2 = cover?.second ?: tint
    val ground = if (cover == null) colors.surface else cover.average.under(colors.surface, SURFACE_VEIL).let { g -> if (tint != null) g.under(tint.under(tint2 ?: tint, 0.5f), TINT_VEIL) else g }
    val inkTarget = if (cover == null) colors.onSurface else inkOn(ground)
    val accentTarget = if (cover == null) colors.primary else (tint ?: colors.primary).legibleOn(ground)
    val volumeTarget = if (cover == null) colors.primary else (tint2 ?: colors.primary).legibleOn(ground)
    val ink by animateColorAsState(inkTarget, glassSpring(), label = "ink")
    val accent by animateColorAsState(accentTarget, glassSpring(), label = "accent")
    val volumeColor by animateColorAsState(volumeTarget, glassSpring(), label = "volume")
    val look = PlayerLook(ink, ink.copy(alpha = 0.72f), accent, inkOn(accentTarget, Color.Black).let { if (it == Color.White) Color.White else Color(0xFF16161C) }, volumeColor)
    // The bar moves by itself between readings (every few seconds); a drag shows where it will jump to.
    var tick by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(now?.playing, now?.readAt, owner) { if (now?.playing == true) owner.everyOnScreen(1_000) { tick = System.currentTimeMillis() } }
    var drag by remember { mutableStateOf<Float?>(null) }
    val length = now?.durationMs ?: 0L
    val position = when {
        now == null -> 0L
        now.playing -> (now.progressMs + (tick - now.readAt)).coerceIn(0L, maxOf(length, 0L))
        else -> now.progressMs
    }
    val fraction = drag ?: if (length > 0) (position.toFloat() / length).coerceIn(0f, 1f) else 0f
    val playing = now?.playing == true
    Box(Modifier.fillMaxWidth().glass(shape, GlassKind.Card).clip(shape)) {
        if (cover != null) {
            Image(cover.image, null, Modifier.matchParentSize().blur(48.dp, BlurredEdgeTreatment.Unbounded), contentScale = ContentScale.Crop)
            Box(Modifier.matchParentSize().background(colors.surface.copy(alpha = SURFACE_VEIL)))
            if (tint != null) Box(Modifier.matchParentSize().background(Brush.linearGradient(listOf(tint.copy(alpha = 0.40f), (tint2 ?: tint).copy(alpha = 0.30f)))))
        }
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = if (wide) Alignment.Top else Alignment.CenterVertically) {
                Cover(now?.artUrl, coverSize, LocalSkin.current.shape(RoundedCornerShape(if (wide) 24.dp else 20.dp)))
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        now?.title?.takeIf { it.isNotEmpty() } ?: stringResource(R.string.music_nothing),
                        style = if (wide) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                        color = look.ink, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                    if (!now?.artist.isNullOrEmpty()) Text(now!!.artist, style = MaterialTheme.typography.bodyMedium, color = look.soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val meta = if (failed) stringResource(R.string.command_failed) else listOfNotNull(
                        state.contextName(), "Spotify".takeIf { now != null }, now?.device?.takeIf { wide }?.let { stringResource(R.string.mus_in_device, it.name) },
                    ).joinToString(" · ").takeIf { it.isNotEmpty() }
                    if (meta != null) Text(meta, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodySmall, color = if (failed) colors.error else look.soft, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (wide) PlayerControls(playing, look, actions, Modifier.padding(top = 10.dp), progress = if (length > 0) ({
                        Progress(fraction, length, playing, look, { drag = it }) { drag?.let { f -> actions.seek((f * length).toLong()) }; drag = null }
                    }) else null)
                }
            }
            if (!wide) {
                if (length > 0) Progress(fraction, length, playing, look, { drag = it }) { drag?.let { f -> actions.seek((f * length).toLong()) }; drag = null }
                PlayerControls(playing, look, actions, Modifier.fillMaxWidth(), progress = null)
            }
            now?.device?.volume?.takeIf { withVolume }?.let { volume ->
                var shown by remember(now.device.id, volume) { mutableStateOf(volume / 100f) }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(VolumeIcon, stringResource(R.string.volume), Modifier.size(20.dp), tint = look.soft)
                    GlassSlider(
                        shown, { shown = it }, Modifier.weight(1f), knobColor = look.volume,
                        track = if (cover != null) Brush.horizontalGradient(0f to look.volume, shown.coerceIn(0.01f, 0.99f) to look.volume, shown.coerceIn(0.01f, 0.99f) to look.volume.copy(alpha = 0.25f), 1f to look.volume.copy(alpha = 0.25f)) else null,
                        onValueChangeFinished = { actions.volume((shown * 100).roundToInt()) },
                    )
                    Text("${(shown * 100).roundToInt()}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = look.ink)
                }
            }
        }
    }
}

@Composable
private fun Progress(fraction: Float, length: Long, playing: Boolean, look: PlayerLook, onChange: (Float) -> Unit, onFinished: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        WaveSlider(fraction, onChange, onFinished, playing, look.accent, look.ink.copy(alpha = 0.28f))
        Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(clock((fraction * length).toLong()), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = look.soft)
            Text(clock(length), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = look.soft)
        }
    }
}

/** Previous, play / pause (a circle filled with the accent) and next. On the wide player the bar goes above them, in the same column. */
@Composable
private fun PlayerControls(playing: Boolean, look: PlayerLook, actions: PlayerActions, modifier: Modifier, progress: (@Composable () -> Unit)?) {
    Column(modifier) {
        progress?.invoke()
        Row(
            Modifier.fillMaxWidth().padding(top = if (progress != null) 4.dp else 0.dp),
            horizontalArrangement = if (progress != null) Arrangement.spacedBy(18.dp) else Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PlainIconButton(PreviousIcon, stringResource(R.string.music_previous), { actions.previous() }, tint = look.ink)
            val label = stringResource(if (playing) R.string.music_pause else R.string.music_play)
            Box(
                Modifier.size(60.dp).clip(CircleShape).background(look.accent).springClickable(onClick = { actions.togglePlay(playing) }),
                contentAlignment = Alignment.Center,
            ) { Icon(if (playing) PauseIcon else PlayIcon, label, Modifier.size(28.dp), tint = look.onAccent) }
            PlainIconButton(NextIcon, stringResource(R.string.music_next), { actions.next() }, tint = look.ink)
        }
    }
}

/** 3:07 from milliseconds. */
private fun clock(ms: Long): String = (ms / 1000).let { "%d:%02d".format(it / 60, it % 60) }

/** A cover with the name below and a shadow of the cover's own colour. */
@Composable
private fun CoverTile(list: Playlist, size: Dp, onClick: () -> Unit) {
    val art = rememberCover(list.imageUrl)
    val colors = MaterialTheme.colorScheme
    val skin = LocalSkin.current
    val shape = skin.shape(RoundedCornerShape(22.dp))
    val glow = art?.color
    Column(Modifier.width(size)) {
        Box(
            Modifier.size(size)
                .then(if (skin.skin == Skin.GLASS && glow != null) Modifier.shadow(14.dp, shape, ambientColor = glow, spotColor = glow) else Modifier)
                .clip(shape).background(colors.primary.copy(alpha = 0.35f)).springClickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            if (art != null) Image(art.image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Icon(MusicIcon, null, Modifier.size(size * 0.3f), tint = colors.onPrimary)
        }
        Text(list.name, Modifier.padding(top = 8.dp, start = 2.dp), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = onBackdrop(colors.onSurface), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun PlaylistRow(list: Playlist, onClick: () -> Unit) {
    val shape = tileShape()
    val art = rememberCover(list.imageUrl)
    Row(
        Modifier.fillMaxWidth().glass(shape, GlassKind.Card).clip(shape).springClickable(onClick = onClick).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(list.imageUrl, 52.dp)
        Spacer(Modifier.width(14.dp))
        Text(list.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
