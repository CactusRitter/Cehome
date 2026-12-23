package com.cehome.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ce.kit.ui.CeRadius
import com.ce.kit.ui.theme.LocalSkin
import com.cehome.app.R
import com.cehome.app.films.Tmdb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cache
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import kotlin.math.ceil
import kotlin.math.roundToInt

// The covers of the films: kept on the phone once seen (the shelf also works without a connection), and in memory while it scrolls.
private object Posters {
    val memory = object : LruCache<String, ImageBitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 2
    }
    private var client: OkHttpClient? = null

    @Synchronized
    private fun client(context: Context): OkHttpClient =
        client ?: OkHttpClient.Builder().cache(Cache(File(context.cacheDir, "posters"), 40L * 1024 * 1024)).build().also { client = it }

    fun load(context: Context, path: String): ImageBitmap? = runCatching {
        client(context).newCall(Request.Builder().url(Tmdb.posterUrl(path)).build()).execute().use { answer ->
            if (!answer.isSuccessful) return null
            BitmapFactory.decodeStream(answer.body.byteStream(), null, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 })?.asImageBitmap()
        }
    }.getOrNull()
}

@Composable
private fun rememberPoster(path: String?): ImageBitmap? {
    val context = LocalContext.current.applicationContext
    return produceState(path?.let { Posters.memory.get(it) }, path) {
        value = if (path == null) null else Posters.memory.get(path) ?: withContext(Dispatchers.IO) { Posters.load(context, path) }?.also { Posters.memory.put(path, it) }
    }.value
}

/**
 * The cover of a film, or its title on a plain card while there is none (a film strip when it is [small], beside its
 * title). [over] goes on top (its labels).
 */
@Composable
fun Poster(title: String, path: String?, modifier: Modifier = Modifier, small: Boolean = false, over: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit = {}) {
    val image = rememberPoster(path)
    val shape = LocalSkin.current.shape(RoundedCornerShape(CeRadius.tile))
    val colors = MaterialTheme.colorScheme
    Box(modifier.aspectRatio(2f / 3f).shadow(4.dp, shape).clip(shape).background(colors.primaryContainer)) {
        if (image != null) Image(image, title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else if (small) Icon(FilmIcon, null, Modifier.align(Alignment.Center).size(20.dp), tint = colors.onPrimaryContainer)
        else Text(
            title, Modifier.align(Alignment.Center).padding(8.dp), color = colors.onPrimaryContainer, style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 5, overflow = TextOverflow.Ellipsis,
        )
        over()
    }
}

/** Five stars for [value] (1–10, so halves too). With [onChange], a tap or a finger along them gives the rating. */
@Composable
fun Stars(value: Int?, modifier: Modifier = Modifier, size: Dp = 18.dp, onChange: ((Int) -> Unit)? = null) {
    var dragged by remember { mutableStateOf<Int?>(null) }
    val change by rememberUpdatedState(onChange)
    val shown = dragged ?: value ?: 0
    val colors = MaterialTheme.colorScheme
    val label = if (value == null) stringResource(R.string.film_not_rated) else stringResource(R.string.film_rating_of, value)
    val touch = if (onChange == null) Modifier else Modifier
        .pointerInput(Unit) { detectTapGestures { change?.invoke(starsAt(it.x, this.size.width)) } }
        .pointerInput(Unit) {
            detectHorizontalDragGestures(
                onDragStart = { dragged = starsAt(it.x, this.size.width) },
                onDragEnd = { dragged?.let { change?.invoke(it) }; dragged = null },
                onDragCancel = { dragged = null },
            ) { point, _ -> dragged = starsAt(point.position.x, this.size.width) }
        }
    Row(
        modifier.then(touch).clearAndSetSemantics {
            contentDescription = label
            if (onChange != null) {
                progressBarRangeInfo = ProgressBarRangeInfo((value ?: 0).toFloat(), 0f..10f, 9)
                setProgress { change?.invoke(it.roundToInt().coerceIn(1, 10)); true }
            }
        },
    ) {
        repeat(5) { i ->
            val full = ((shown - i * 2) / 2f).coerceIn(0f, 1f)
            Box(Modifier.size(size)) {
                Icon(Icons.Filled.Star, null, Modifier.fillMaxSize(), tint = colors.onSurface.copy(alpha = 0.18f))
                if (full > 0f) Icon(Icons.Filled.Star, null, Modifier.fillMaxSize().drawWithContent { clipRect(right = this.size.width * full) { this@drawWithContent.drawContent() } }, tint = colors.primary)
            }
        }
    }
}

/** The rating under a finger at [x] of a row of stars [width] wide: half a star at least. */
internal fun starsAt(x: Float, width: Int): Int = ceil(x / width * 10).toInt().coerceIn(1, 10)
