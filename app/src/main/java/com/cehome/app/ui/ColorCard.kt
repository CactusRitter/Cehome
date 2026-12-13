package com.cehome.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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

/** Colour and temperature in one card of circles, four to a row: whites first, then colours if the light has them. */
@Composable
fun ColorCard(current: LightColor?, hasWhites: Boolean, hasColors: Boolean, onPick: (LightColor) -> Unit) {
    val shape = LocalSkin.current.shape(RoundedCornerShape(32.dp))
    val names = stringArrayResource(R.array.light_colors)
    val selected = matches(current)
    val all = whites + colors
    val shown = all.indices.filter { if (it < whites.size) hasWhites else hasColors }
    Column(
        Modifier.fillMaxWidth().glass(shape, GlassKind.Card).clip(shape).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            stringResource(if (hasColors) R.string.color_and_temperature else R.string.temperature),
            style = MaterialTheme.typography.titleMedium,
        )
        shown.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                row.forEach { i ->
                    val ring = if (i == selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant
                    Box(
                        Modifier
                            .semantics { contentDescription = names[i]; this.selected = i == selected }
                            .springClickable(onClick = { onPick(all[i].color) })
                            .size(56.dp)
                            .border(if (i == selected) 3.dp else 1.dp, ring, CircleShape)
                            .padding(6.dp)
                            .clip(CircleShape)
                            .background(all[i].swatch),
                    )
                }
            }
        }
    }
}
