package com.cehome.app.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.luminance
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request

/*
 * Reusable (no Cehome code in it): a picture from the internet together with its dominant colour, and the maths to
 * use that colour as a background with text that can always be read. Candidate for CeKit (com.ce.kit.ui).
 */

/** A cover and the colour that dominates it (null when it is grey or empty, so the screen keeps its own colours). */
class CoverArt(val image: ImageBitmap, val color: Color?, val average: Color = Color.Gray, val second: Color? = null)

// Decoded covers are kept (by weight in bytes) so that a playlist that scrolls back is not downloaded again.
private val covers = object : LruCache<String, CoverArt>(24 * 1024 * 1024) {
    override fun sizeOf(key: String, value: CoverArt) = value.image.width * value.image.height * 4
}

/** The cover at [url] with its dominant colour, or null while it loads or if it cannot. */
@Composable
fun rememberCover(url: String?): CoverArt? = produceState(url?.let { covers.get(it) }, url) {
    value = if (url == null) null else covers.get(url) ?: withContext(Dispatchers.IO) {
        runCatching {
            images.newCall(Request.Builder().url(url).build()).execute().use { BitmapFactory.decodeStream(it.body.byteStream()) }
        }.getOrNull()?.let { b -> coverColors(b).let { (main, second) -> CoverArt(b.asImageBitmap(), main, averageColor(b), second) } }
    }?.also { covers.put(url, it) }
}.value

/**
 * The two colours that stand out in [bitmap]: the picture is reduced to 32 x 32, its pixels are grouped by hue and the
 * groups with the most vivid and bright pixels win. The second one must be a clearly different hue (at least 45 degrees
 * away) with a fair share of the first one's weight, else it is null. Both are softened (limited saturation and
 * brightness) so they never shout. Grey pictures give nothing.
 */
fun coverColors(bitmap: Bitmap): Pair<Color?, Color?> {
    val small = Bitmap.createScaledBitmap(bitmap, 32, 32, true)
    val pixels = IntArray(32 * 32).also { small.getPixels(it, 0, 32, 0, 0, 32, 32) }
    if (small !== bitmap) small.recycle()
    val bins = 24
    val weight = FloatArray(bins); val red = FloatArray(bins); val green = FloatArray(bins); val blue = FloatArray(bins)
    val hsv = FloatArray(3)
    var vivid = 0f
    for (p in pixels) {
        android.graphics.Color.colorToHSV(p, hsv)
        if (hsv[2] < 0.12f) continue
        val w = hsv[1] * hsv[2]
        val bin = (hsv[0] / 15f).toInt().coerceIn(0, bins - 1)
        weight[bin] += w; red[bin] += w * android.graphics.Color.red(p); green[bin] += w * android.graphics.Color.green(p); blue[bin] += w * android.graphics.Color.blue(p)
        vivid += w
    }
    if (vivid < 32 * 32 * 0.04f) return null to null
    fun colour(bin: Int) = softened(Color(red[bin] / weight[bin] / 255f, green[bin] / weight[bin] / 255f, blue[bin] / weight[bin] / 255f))
    val first = weight.indices.maxBy { weight[it] }
    if (weight[first] <= 0f) return null to null
    fun apart(a: Int, b: Int) = (kotlin.math.abs(a - b)).let { minOf(it, bins - it) } * 15f >= 45f
    val second = weight.indices.filter { apart(it, first) && weight[it] >= weight[first] * 0.2f }.maxByOrNull { weight[it] }
    return colour(first) to second?.let(::colour)
}

/** [color] with its saturation and brightness kept in a calm range. */
fun softened(color: Color): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(android.graphics.Color.argb(255, (color.red * 255).toInt(), (color.green * 255).toInt(), (color.blue * 255).toInt()), hsv)
    hsv[1] = hsv[1].coerceAtMost(0.75f); hsv[2] = hsv[2].coerceIn(0.35f, 0.95f)
    return Color(android.graphics.Color.HSVToColor(hsv))
}

/** WCAG contrast between two colours (1 to 21). */
fun contrast(a: Color, b: Color): Float {
    val l1 = a.luminance(); val l2 = b.luminance()
    return (maxOf(l1, l2) + 0.05f) / (minOf(l1, l2) + 0.05f)
}

/** [color] darkened (keeping its hue) until white text on it has at least [ratio] of contrast. */
fun Color.readableUnderWhite(ratio: Float = 6f): Color {
    var c = this
    var i = 0
    while (contrast(Color.White, c) < ratio && i++ < 40) c = Color(c.red * 0.94f, c.green * 0.94f, c.blue * 0.94f)
    return c
}

/** [color] with its hue turned [degrees] (the second colour of a soft gradient). */
fun Color.hueShifted(degrees: Float): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(android.graphics.Color.argb(255, (red * 255).toInt(), (green * 255).toInt(), (blue * 255).toInt()), hsv)
    hsv[0] = (hsv[0] + degrees + 360f) % 360f
    return Color(android.graphics.Color.HSVToColor(hsv))
}

/** The average colour of [bitmap] (what its blurred copy looks like). */
fun averageColor(bitmap: Bitmap): Color {
    val small = Bitmap.createScaledBitmap(bitmap, 8, 8, true)
    val pixels = IntArray(64).also { small.getPixels(it, 0, 8, 0, 0, 8, 8) }
    if (small !== bitmap) small.recycle()
    return Color(pixels.sumOf { android.graphics.Color.red(it) } / 64f / 255f, pixels.sumOf { android.graphics.Color.green(it) } / 64f / 255f, pixels.sumOf { android.graphics.Color.blue(it) } / 64f / 255f)
}

/** [top] painted over this colour with [alpha]. */
fun Color.under(top: Color, alpha: Float): Color = androidx.compose.ui.graphics.lerp(this, top, alpha)

/** The ink that reads best on [background]: near-black or white, by real contrast. */
fun inkOn(background: Color, dark: Color = Color(0xFF16161C)): Color = if (contrast(dark, background) >= contrast(Color.White, background)) dark else Color.White

/** [color] moved towards the ink (darker on light grounds, lighter on dark ones) until it has [ratio] of contrast on [background]. */
fun Color.legibleOn(background: Color, ratio: Float = 4.5f): Color {
    val towards = if (inkOn(background) == Color.White) Color.White else Color.Black
    var c = this
    var i = 0
    while (contrast(c, background) < ratio && i++ < 40) c = c.under(towards, 0.08f)
    return c
}

/** Puts a picture made in the app (the sample covers) in the cache under [url], so [rememberCover] finds it. */
fun registerCover(url: String, bitmap: Bitmap) { coverColors(bitmap).let { (main, second) -> covers.put(url, CoverArt(bitmap.asImageBitmap(), main, averageColor(bitmap), second)) } }
