package com.cehome.app.ui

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ce.kit.log.AppLog
import com.ce.kit.ui.AccentButton
import com.ce.kit.ui.SectionTitle
import com.ce.kit.ui.springClickable
import com.ce.kit.ui.glass.GlassIconButton
import com.ce.kit.ui.glass.GlassKind
import com.ce.kit.ui.glass.GlassSlider
import com.ce.kit.ui.glass.glass
import com.ce.kit.ui.settings.SettingsCard
import com.cehome.app.CehomeApp
import com.cehome.app.R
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
fun MusicTab(app: CehomeApp, padding: PaddingValues) {
    val spotify = app.spotify
    val state by spotify.state.collectAsState()
    val scope = rememberCoroutineScope()
    var failed by remember { mutableStateOf(false) }
    fun run(block: suspend () -> Unit) = scope.launch {
        runCatching { block() }.onFailure { AppLog.e("Music", "command failed", it); failed = true }
    }
    val signIn = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        scope.launch { if (spotify.auth.handleResult(result.data)) { spotify.signedIn(); run { spotify.refresh(true) } } }
    }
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
                    if (state.configured) AccentButton(stringResource(R.string.spotify_connect), { spotify.auth.signInIntent()?.let(signIn::launch) }, icon = MusicIcon)
                }
            }
            return@LazyVerticalGrid
        }
        item(span = full) { NowPlayingCard(app, failed, ::run) }
        if (state.devices.isNotEmpty()) {
            item(span = full) { SectionTitle(stringResource(R.string.music_speakers)) }
            items(state.devices, key = { "d:" + it.id }) { device -> SpeakerTile(device) { run { spotify.transfer(device.id) } } }
        }
        if (state.playlists.isNotEmpty()) {
            item(span = full) { SectionTitle(stringResource(R.string.music_playlists)) }
            item(span = full) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(state.playlists, key = { it.uri }) { list ->
                        PlaylistCard(list) { run { spotify.playContext(list.uri, state.now?.device?.id ?: state.devices.firstOrNull()?.id) } }
                    }
                }
            }
        }
    }
}

@Composable
private fun NowPlayingCard(app: CehomeApp, failed: Boolean, run: (suspend () -> Unit) -> Any) {
    val spotify = app.spotify
    val state by spotify.state.collectAsState()
    val now = state.now
    val shape = tileShape()
    Column(Modifier.fillMaxWidth().glass(shape, GlassKind.Card).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val art = rememberWebImage(now?.artUrl)
            Box(Modifier.size(84.dp).clip(RoundedCornerShape(16.dp)).glass(RoundedCornerShape(16.dp), GlassKind.Card), contentAlignment = Alignment.Center) {
                if (art != null) Image(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else Icon(MusicIcon, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    now?.title?.takeIf { it.isNotEmpty() } ?: stringResource(R.string.music_nothing),
                    style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                if (!now?.artist.isNullOrEmpty()) Text(now!!.artist, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val where = when {
                    failed -> stringResource(R.string.command_failed)
                    now?.device != null -> stringResource(R.string.music_on_device, now.device.name)
                    else -> null
                }
                if (where != null) Text(where, style = MaterialTheme.typography.bodySmall, color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary, maxLines = 1)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            GlassIconButton(PreviousIcon, stringResource(R.string.music_previous), { run { spotify.previous() } })
            val playing = now?.playing == true
            GlassIconButton(if (playing) PauseIcon else PlayIcon, stringResource(if (playing) R.string.music_pause else R.string.music_play), {
                run { if (playing) spotify.pause() else spotify.play(now?.device?.id ?: state.devices.firstOrNull()?.id) }
            }, Modifier.size(64.dp))
            GlassIconButton(NextIcon, stringResource(R.string.music_next), { run { spotify.next() } })
        }
        now?.device?.volume?.let { volume ->
            var shown by remember(now.device.id) { mutableStateOf(volume / 100f) }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(VolumeIcon, stringResource(R.string.volume), Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                GlassSlider(shown, { shown = it }, Modifier.weight(1f), onValueChangeFinished = { run { spotify.volume((shown * 100).toInt()) } })
            }
        }
    }
}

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
        val art = rememberWebImage(list.imageUrl)
        Box(Modifier.size(112.dp).clip(RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
            if (art != null) Image(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Icon(MusicIcon, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(8.dp))
        Text(list.name, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
