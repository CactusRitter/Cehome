package com.cehome.app.shortcuts

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.RowScope
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.cehome.app.CehomeApp
import com.cehome.app.MainActivity
import com.cehome.app.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

private val Panel = ColorProvider(day = Color(0xEBF3EEF8), night = Color(0xEB1F2133))
private val Chip = ColorProvider(day = Color(0xCCFFFFFF), night = Color(0x33FFFFFF))
private val ChipOn = ColorProvider(day = Color(0xFFDFE0FF), night = Color(0xFF3B3F8F))
private val Ink = ColorProvider(day = Color(0xFF1B1B1F), night = Color(0xFFE6E1E5))
private val InkSoft = ColorProvider(day = Color(0xFF5B5B66), night = Color(0xFFB4B0BA))
private val Accent = ColorProvider(day = Color(0xFF4A4FD8), night = Color(0xFFA9ADFF))

private val ActionKey = ActionParameters.Key<String>("music_action")

suspend fun updateMusicWidgets(context: Context) {
    if (GlanceAppWidgetManager(context).getGlanceIds(MusicWidget::class.java).isNotEmpty()) MusicWidget().updateAll(context)
}

private val http = OkHttpClient()
private var cachedArt: Pair<String, Bitmap>? = null

/** The cover, small (a widget has a limited memory): the last one is kept while the song does not change. */
private suspend fun cover(url: String?): Bitmap? {
    if (url == null) return null
    cachedArt?.takeIf { it.first == url }?.let { return it.second }
    return withContext(Dispatchers.IO) {
        runCatching {
            http.newCall(Request.Builder().url(url).build()).execute().use { r ->
                BitmapFactory.decodeStream(r.body.byteStream())?.let { Bitmap.createScaledBitmap(it, 200, 200, true) }
            }
        }.getOrNull()
    }?.also { cachedArt = url to it }
}

/** What plays, with its cover and the buttons: previous, play or pause, next and the volume. */
class MusicWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        // Reads what plays now (if Spotify answers quickly) so the widget does not show an old song.
        val app = context.applicationContext as CehomeApp
        if (app.spotify.auth.signedIn) withTimeoutOrNull(4_000) { runCatching { app.spotify.refresh(false); MusicShortcuts.publish(context, app.spotify.state.value) } }
        val art = cover(MusicShortcuts.snapshot(context).artUrl)
        provideContent { Content(context, art) }
    }

    @Composable
    private fun Content(context: Context, art: Bitmap?) {
        val version by MusicShortcuts.changes.collectAsState()
        val busy by MusicShortcuts.busy.collectAsState()
        val failed by MusicShortcuts.failed.collectAsState()
        val now = remember(version) { MusicShortcuts.snapshot(context) }
        fun act(a: String) = actionRunCallback<MusicAction>(actionParametersOf(ActionKey to a))

        Column(GlanceModifier.fillMaxSize().background(Panel).cornerRadius(28.dp).padding(12.dp).clickable(actionStartActivity<MainActivity>())) {
            Row(GlanceModifier.fillMaxWidth().defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
                Box(GlanceModifier.size(64.dp).background(Chip).cornerRadius(16.dp)) {
                    if (art != null && now.title.isNotEmpty()) Image(ImageProvider(art), null, GlanceModifier.fillMaxSize().cornerRadius(16.dp), contentScale = ContentScale.Crop)
                    else Image(ImageProvider(R.drawable.ic_tile_music), null, GlanceModifier.fillMaxSize().padding(16.dp), colorFilter = ColorFilter.tint(InkSoft))
                }
                Spacer(GlanceModifier.width(12.dp))
                Column(GlanceModifier.defaultWeight()) {
                    Text(
                        now.title.ifEmpty { context.getString(if (now.signedIn) R.string.music_nothing else R.string.spotify_connect_title) },
                        style = TextStyle(color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold), maxLines = 1,
                    )
                    val line = when {
                        failed -> context.getString(R.string.shortcut_failed)
                        busy -> context.getString(R.string.shortcut_busy)
                        else -> listOf(now.artist, now.device.takeIf { it.isNotEmpty() }?.let { context.getString(R.string.music_on_device, it) }).filterNotNull().filter { it.isNotEmpty() }.joinToString(" · ")
                    }
                    if (line.isNotEmpty()) Text(line, style = TextStyle(color = InkSoft, fontSize = 12.sp), maxLines = 1)
                }
            }
            Spacer(GlanceModifier.height(8.dp))
            Row(GlanceModifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(R.drawable.ic_music_volume_down, R.string.volume, act(MusicShortcuts.VOLUME_DOWN), false)
                Spacer(GlanceModifier.width(6.dp))
                Button(R.drawable.ic_music_previous, R.string.music_previous, act(MusicShortcuts.PREVIOUS), false)
                Spacer(GlanceModifier.width(6.dp))
                Button(if (now.playing) R.drawable.ic_music_pause else R.drawable.ic_music_play, if (now.playing) R.string.music_pause else R.string.music_play, act(MusicShortcuts.TOGGLE), true)
                Spacer(GlanceModifier.width(6.dp))
                Button(R.drawable.ic_music_next, R.string.music_next, act(MusicShortcuts.NEXT), false)
                Spacer(GlanceModifier.width(6.dp))
                Button(R.drawable.ic_music_volume_up, R.string.volume, act(MusicShortcuts.VOLUME_UP), false)
            }
        }
    }

    @Composable
    private fun RowScope.Button(icon: Int, label: Int, action: androidx.glance.action.Action, main: Boolean) {
        Box(
            GlanceModifier.defaultWeight().fillMaxHeight().background(if (main) ChipOn else Chip).cornerRadius(16.dp).clickable(action),
            contentAlignment = Alignment.Center,
        ) {
            Image(ImageProvider(icon), androidx.glance.LocalContext.current.getString(label), GlanceModifier.size(22.dp), colorFilter = ColorFilter.tint(if (main) Accent else Ink))
        }
    }
}

class MusicAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        MusicShortcuts.act(context, parameters[ActionKey] ?: return)
    }
}

class MusicWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MusicWidget()
}
