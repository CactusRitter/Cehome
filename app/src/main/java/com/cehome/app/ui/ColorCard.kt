package com.cehome.app.ui

import com.ce.kit.ui.CeRadius
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.lerp
import com.ce.kit.ui.GlassSheet
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import com.ce.kit.ui.SelectableChip
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ce.kit.ui.glass.GlassKind
import com.ce.kit.ui.glass.glass
import com.ce.kit.ui.springClickable
import com.ce.kit.ui.theme.LocalSkin
import com.cehome.app.R
import com.cehome.app.home.LightColor
import kotlin.math.abs
import kotlin.math.hypot

/** A ready-made colour: what the bulb gets and how its circle is painted (these are the light's colours, not the theme's). */
private class Preset(val color: LightColor, val swatch: Color)

/** Warm to cool. */
private val whites = listOf(
    Preset(LightColor.White(454), Color(0xFFFF9B3D)),
    Preset(LightColor.White(370), Color(0xFFFFBC70)),
    Preset(LightColor.White(250), Color(0xFFFFE4C4)),
    Preset(LightColor.White(166), Color(0xFFE3EEFF)),
)

private val colors = listOf(
    Preset(LightColor.Xy(0.675f, 0.322f), Color(0xFFFF3B30)),
    Preset(LightColor.Xy(0.600f, 0.380f), Color(0xFFFF8A1F)),
    Preset(LightColor.Xy(0.480f, 0.470f), Color(0xFFFFD60A)),
    Preset(LightColor.Xy(0.214f, 0.709f), Color(0xFF34C759)),
    Preset(LightColor.Xy(0.170f, 0.340f), Color(0xFF32D2E0)),
    Preset(LightColor.Xy(0.153f, 0.060f), Color(0xFF2F62FF)),
    Preset(LightColor.Xy(0.270f, 0.110f), Color(0xFF9B4DFF)),
    Preset(LightColor.Xy(0.420f, 0.190f), Color(0xFFFF4FA3)),
)

/** The preset the light is showing now, if it is close to one. */
private fun matches(current: LightColor?): Int = when (current) {
    is LightColor.White -> whites.indices.minBy { abs((whites[it].color as LightColor.White).mirek - current.mirek) }
        .takeIf { abs((whites[it].color as LightColor.White).mirek - current.mirek) <= 30 } ?: -1
    is LightColor.Xy -> {
        fun distance(i: Int) = (colors[i].color as LightColor.Xy).let { hypot(it.x - current.x, it.y - current.y) }
        colors.indices.minBy { distance(it) }.takeIf { distance(it) <= 0.07f }?.let { whites.size + it } ?: -1
    }
    null -> -1
}

/** Colour of a hue (degrees) and saturation (0..1) at full brightness, as the bulb's xy point (Philips wide gamut). */
internal fun hueToXy(hue: Float, saturation: Float): LightColor.Xy {
    val c = saturation
    val h = (hue % 360f) / 60f
    val x = c * (1f - abs(h % 2f - 1f))
    val m = 1f - c
    val (r0, g0, b0) = when (h.toInt()) { 0 -> Triple(c, x, 0f); 1 -> Triple(x, c, 0f); 2 -> Triple(0f, c, x); 3 -> Triple(0f, x, c); 4 -> Triple(x, 0f, c); else -> Triple(c, 0f, x) }
    fun lin(v: Float) = if (v > 0.04045f) Math.pow(((v + 0.055f) / 1.055f).toDouble(), 2.4).toFloat() else v / 12.92f
    val r = lin(r0 + m); val g = lin(g0 + m); val b = lin(b0 + m)
    val bx = r * 0.664511f + g * 0.154324f + b * 0.162028f
    val by = r * 0.283881f + g * 0.668433f + b * 0.047685f
    val bz = r * 0.000088f + g * 0.072310f + b * 0.986039f
    val sum = bx + by + bz
    return LightColor.Xy(bx / sum, by / sum)
}

/** Hue (degrees) and saturation (0..1) of an xy point, to place the thumb where the light is now. */
internal fun xyToHue(color: LightColor.Xy): Pair<Float, Float> {
    val y = max(color.y, 0.0001f)
    val bx = color.x / y
    val bz = (1f - color.x - color.y) / y
    var r = bx * 1.656492f - 0.354851f - bz * 0.255038f
    var g = -bx * 0.707196f + 1.655397f + bz * 0.036152f
    var b = bx * 0.051713f - 0.121364f + bz * 1.011530f
    r = max(r, 0f); g = max(g, 0f); b = max(b, 0f)
    val top = max(r, max(g, b)).takeIf { it > 0f } ?: 1f
    fun gamma(v: Float) = (v / top).let { if (it <= 0.0031308f) 12.92f * it else (1.055f * Math.pow(it.toDouble(), 1 / 2.4).toFloat() - 0.055f) }
    r = gamma(r); g = gamma(g); b = gamma(b)
    val hi = max(r, max(g, b)); val lo = min(r, min(g, b)); val d = hi - lo
    if (d < 0.001f) return 0f to 0f
    val hue = when (hi) { r -> ((g - b) / d) % 6f; g -> (b - r) / d + 2f; else -> (r - g) / d + 4f } * 60f
    return ((hue + 360f) % 360f) to (d / hi).coerceIn(0f, 1f)
}

private const val WARM = 454
private const val COOL = 153
private val rainbow = (0..6).map { Color.hsv(it * 60f, 1f, 1f) }
private val temperatureColors = listOf(Color(0xFFFF9B3D), Color(0xFFFFE4C4), Color(0xFFE3EEFF))

/** Colour and temperature as in SmartThings: two tabs, Colour first and open by default (César, 2026-12-18), a colour plane (hue across, saturation down) and a warm-to-cool bar. */
@Composable
fun ColorCard(current: LightColor?, hasWhites: Boolean, hasColors: Boolean, onPick: (LightColor) -> Unit) {
    val shape = LocalSkin.current.shape(RoundedCornerShape(CeRadius.sheet))
    var tab by remember(hasWhites, hasColors) { mutableStateOf(if (hasColors) 1 else 0) }
    Column(
        Modifier.fillMaxWidth().glass(shape, GlassKind.Card).clip(shape).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (!(hasWhites && hasColors)) Text(colorTitle(hasWhites, hasColors), style = MaterialTheme.typography.titleMedium)
        ColorPicker(tab, { tab = it }, current, hasWhites, hasColors, onPick)
    }
}

/** The tabs (when the light has both), the plane or the warm-to-cool bar and the ready-made circles. */
@Composable
private fun ColorPicker(tab: Int, onTab: (Int) -> Unit, current: LightColor?, hasWhites: Boolean, hasColors: Boolean, onPick: (LightColor) -> Unit) {
    if (hasWhites && hasColors) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SelectableChip(stringResource(R.string.color), tab == 1, { onTab(1) })
            SelectableChip(stringResource(R.string.temperature), tab == 0, { onTab(0) })
        }
    }
    com.ce.kit.ui.CeSwap(tab == 1 && hasColors) { inColor ->
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (inColor) {
                ColorPlane(current as? LightColor.Xy, onPick)
                Swatches(colors, current, onPick)
            } else {
                TemperatureBar((current as? LightColor.White)?.mirek, onPick)
                Swatches(whites, current, onPick)
            }
        }
    }
}

@Composable
private fun colorTitle(hasWhites: Boolean, hasColors: Boolean): String = stringResource(
    if (hasWhites && hasColors) R.string.color_and_temperature else if (hasColors) R.string.color else R.string.temperature,
)

/** The colour the light has now, as a circle paints it; null when unknown (off, or the room's lights differ). */
private fun paint(current: LightColor?): Color? = when (current) {
    is LightColor.White -> {
        val v = ((WARM - current.mirek).toFloat() / (WARM - COOL)).coerceIn(0f, 1f) * 2f
        if (v <= 1f) lerp(temperatureColors[0], temperatureColors[1], v) else lerp(temperatureColors[1], temperatureColors[2], v - 1f)
    }
    is LightColor.Xy -> xyToHue(current).let { Color.hsv(it.first % 360f, it.second, 1f) }
    null -> null
}

/**
 * On a device's screen the picker stays out of the way (a finger scrolling over the plane changed the colour): one row
 * with the current colour, which opens the picker in a sheet.
 */
@Composable
fun ColorButton(current: LightColor?, hasWhites: Boolean, hasColors: Boolean, onClick: () -> Unit) {
    val title = colorTitle(hasWhites, hasColors)
    val shape = LocalSkin.current.shape(RoundedCornerShape(CeRadius.sheet))
    val color = paint(current)
    val shown = com.ce.kit.ui.animatedFill(color)
    Row(
        Modifier.fillMaxWidth().glass(shape, GlassKind.Card).clip(shape).springClickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Box(
            Modifier.size(40.dp).border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape).padding(5.dp).clip(CircleShape)
                .background(Brush.sweepGradient(rainbow)).background(shown),
        )
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The picker in its own sheet; it stays open while you try colours and closes by dragging it down, tapping outside or going back. */
@Composable
fun ColorSheet(current: LightColor?, hasWhites: Boolean, hasColors: Boolean, onDismiss: () -> Unit, onPick: (LightColor) -> Unit) {
    val title = colorTitle(hasWhites, hasColors)
    var tab by remember(hasWhites, hasColors) { mutableStateOf(if (hasColors) 1 else 0) }
    GlassSheet(onDismissed = onDismiss, paneTitle = title) {
        Column(
            Modifier.padding(start = 20.dp, end = 20.dp, bottom = 16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            ColorPicker(tab, { tab = it }, current, hasWhites, hasColors, onPick)
        }
    }
}

@Composable
private fun ColorPlane(current: LightColor.Xy?, onPick: (LightColor) -> Unit) {
    val start = remember(current) { current?.let { xyToHue(it) } }
    var point by remember(start) { mutableStateOf(start?.let { it.first / 360f to 1f - it.second }) }
    val pick by rememberUpdatedState(onPick)
    val ring = MaterialTheme.colorScheme.onSurface
    fun send(p: Pair<Float, Float>) = pick(hueToXy(p.first * 360f, 1f - p.second))
    BoxWithConstraints(Modifier.fillMaxWidth().height(200.dp).clip(RoundedCornerShape(CeRadius.panel))) {
        val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat()
        fun at(o: Offset) = (o.x / w).coerceIn(0f, 1f) to (o.y / h).coerceIn(0f, 1f)
        Canvas(
            Modifier.fillMaxSize()
                .pointerInput(Unit) { detectTapGestures { point = at(it); send(point!!) } }
                .pointerInput(Unit) {
                    detectDragGestures(onDragEnd = { point?.let(::send) }) { change, _ -> change.consume(); point = at(change.position) }
                },
        ) {
            drawRect(Brush.horizontalGradient(rainbow))
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.White)), size = Size(size.width, size.height))
            point?.let { (px, py) ->
                val c = Offset(px * size.width, py * size.height)
                drawCircle(Color.White, 14.dp.toPx(), c)
                drawCircle(Color.Black.copy(alpha = 0.35f), 14.dp.toPx(), c, style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
            }
        }
    }
}

@Composable
private fun TemperatureBar(mirek: Int?, onPick: (LightColor) -> Unit) {
    var value by remember(mirek) { mutableStateOf(mirek?.let { ((WARM - it).toFloat() / (WARM - COOL)).coerceIn(0f, 1f) }) }
    val pick by rememberUpdatedState(onPick)
    fun send(v: Float) = pick(LightColor.White((WARM - v * (WARM - COOL)).roundToInt()))
    BoxWithConstraints(Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(CeRadius.card))) {
        val w = constraints.maxWidth.toFloat()
        Canvas(
            Modifier.fillMaxSize()
                .pointerInput(Unit) { detectTapGestures { value = (it.x / w).coerceIn(0f, 1f); send(value!!) } }
                .pointerInput(Unit) {
                    detectDragGestures(onDragEnd = { value?.let(::send) }) { change, _ -> change.consume(); value = (change.position.x / w).coerceIn(0f, 1f) }
                },
        ) {
            drawRect(Brush.horizontalGradient(temperatureColors))
            value?.let {
                val c = Offset((it * size.width).coerceIn(28.dp.toPx(), size.width - 28.dp.toPx()), size.height / 2)
                drawCircle(Color.White, 20.dp.toPx(), c)
                drawCircle(Color.Black.copy(alpha = 0.35f), 20.dp.toPx(), c, style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
            }
        }
    }
}

@Composable
private fun Swatches(presets: List<Preset>, current: LightColor?, onPick: (LightColor) -> Unit) {
    val names = stringArrayResource(R.array.light_colors)
    val offset = if (presets === whites) 0 else whites.size
    val selected = matches(current) - offset
    presets.chunked(4).forEachIndexed { rowIndex, row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            row.forEachIndexed { column, preset ->
                val i = rowIndex * 4 + column
                val ring = if (i == selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant
                Box(
                    Modifier
                        .semantics { contentDescription = names[i + offset]; this.selected = i == selected }
                        .springClickable(onClick = { onPick(preset.color) })
                        .size(52.dp)
                        .border(if (i == selected) 3.dp else 1.dp, ring, CircleShape)
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(preset.swatch),
                )
            }
        }
    }
}
