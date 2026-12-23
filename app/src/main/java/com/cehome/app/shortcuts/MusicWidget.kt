package com.cehome.app.shortcuts

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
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
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.ce.kit.widget.NARROW_WIDGET
import com.ce.kit.widget.WidgetCard
import com.ce.kit.widget.WidgetColors
import com.ce.kit.widget.WidgetTokens
import com.cehome.app.CehomeApp
import com.cehome.app.MainActivity
import com.cehome.app.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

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
    override val sizeMode = SizeMode.Exact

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

        val settings by (context.applicationContext as CehomeApp).settings.state.collectAsState()
        val colors = WidgetColors(settings)
        // A low widget gets a small cover, and a narrow one only the buttons that fit: the volume goes first.
        val size = LocalSize.current
        val low = size.height < LOW_WIDGET
        val narrow = size.width < NARROW_WIDGET
        val cover = if (low) 36.dp else 60.dp

        WidgetCard(colors) {
            Column(GlanceModifier.fillMaxSize().padding(horizontal = WidgetTokens.padding, vertical = if (low) 8.dp else 14.dp).clickable(actionStartActivity<MainActivity>())) {
                Row(GlanceModifier.fillMaxWidth().defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
                    Box(GlanceModifier.size(cover).background(colors.chip).cornerRadius(if (low) 10.dp else 14.dp)) {
                        if (art != null && now.title.isNotEmpty()) Image(ImageProvider(art), null, GlanceModifier.fillMaxSize().cornerRadius(if (low) 10.dp else 14.dp), contentScale = ContentScale.Crop)
                        else Image(ImageProvider(R.drawable.ic_tile_music), null, GlanceModifier.fillMaxSize().padding(cover / 4), colorFilter = ColorFilter.tint(colors.secondary))
                    }
                    Spacer(GlanceModifier.width(12.dp))
                    Column(GlanceModifier.defaultWeight()) {
                        Text(
                            now.title.ifEmpty { context.getString(if (now.signedIn) R.string.music_nothing else R.string.spotify_connect_title) },
                            style = TextStyle(color = colors.ink, fontSize = if (low) WidgetTokens.titleSizeNarrow else WidgetTokens.titleSize, fontWeight = FontWeight.Bold), maxLines = 1,
                        )
                        val line = when {
                            failed -> context.getString(R.string.shortcut_failed)
                            busy -> context.getString(R.string.shortcut_busy)
                            else -> listOf(now.artist, now.device.takeIf { it.isNotEmpty() }?.let { context.getString(R.string.music_on_device, it) }).filterNotNull().filter { it.isNotEmpty() }.joinToString(" · ")
                        }
                        if (line.isNotEmpty()) Text(line, style = TextStyle(color = colors.secondary, fontSize = if (low) WidgetTokens.smallSize else WidgetTokens.subtitleSize), maxLines = 1)
                    }
                }
                Row(GlanceModifier.fillMaxWidth().height(if (low) 44.dp else 52.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (!narrow) MusicButton(R.drawable.ic_music_volume_down, R.string.volume_down, act(MusicShortcuts.VOLUME_DOWN), colors)
                    MusicButton(R.drawable.ic_music_previous, R.string.music_previous, act(MusicShortcuts.PREVIOUS), colors)
                    MusicButton(if (now.playing) R.drawable.ic_music_pause else R.drawable.ic_music_play, if (now.playing) R.string.music_pause else R.string.music_play, act(MusicShortcuts.TOGGLE), colors, main = true)
                    MusicButton(R.drawable.ic_music_next, R.string.music_next, act(MusicShortcuts.NEXT), colors)
                    if (!narrow) MusicButton(R.drawable.ic_music_volume_up, R.string.volume_up, act(MusicShortcuts.VOLUME_UP), colors)
                }
            }
        }
    }

    /** A button across its share of the row; the main one on the accent disc of every widget. */
    @Composable
    private fun RowScope.MusicButton(icon: Int, label: Int, action: Action, colors: WidgetColors, main: Boolean = false) {
        val name = LocalContext.current.getString(label)
        Box(GlanceModifier.defaultWeight().fillMaxHeight().clickable(action).semantics { contentDescription = name }, contentAlignment = Alignment.Center) {
            Box(contentAlignment = Alignment.Center) {
                if (main) Image(ImageProvider(com.ce.kit.R.drawable.ce_widget_circle), null, GlanceModifier.size(42.dp), colorFilter = ColorFilter.tint(colors.accent))
                Image(ImageProvider(icon), null, GlanceModifier.size(if (main) 26.dp else 24.dp), colorFilter = ColorFilter.tint(if (main) colors.onAccent else colors.ink))
            }
        }
    }
}

private val LOW_WIDGET = 140.dp

class MusicAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        MusicShortcuts.act(context, parameters[ActionKey] ?: return)
    }
}

class MusicWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MusicWidget()
}
