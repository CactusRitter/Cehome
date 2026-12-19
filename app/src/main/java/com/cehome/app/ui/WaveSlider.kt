package com.cehome.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

/*
 * Reusable (no Cehome code in it): a progress line as on Pixel and Samsung players. What is played is a wave that
 * moves while [playing] and flattens when it stops, the rest is a thin straight line, and the handle is a vertical
 * bar. Dragging or tapping moves it. Candidate for CeKit (com.ce.kit.ui.glass).
 */
@Composable
fun WaveSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    playing: Boolean,
    color: Color,
    trackColor: Color,
    modifier: Modifier = Modifier,
) {
    // Flat when paused, with the same spring the rest of the kit uses for things that settle.
    val amplitude by animateFloatAsState(if (playing) 1f else 0f, com.ce.kit.ui.glass.glassSpring(), label = "wave")
    var phase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(playing) {
        if (!playing) return@LaunchedEffect
        var last = withFrameNanosNow()
        while (true) {
            val now = withFrameNanosNow()
            phase = (phase + (now - last) / 1_000_000_000f * 2.4f) % (2f * PI.toFloat())
            last = now
        }
    }
    val change by rememberUpdatedState(onValueChange)
    val finish by rememberUpdatedState(onValueChangeFinished)
    Canvas(
        modifier.fillMaxWidth().height(32.dp)
            .pointerInput(Unit) { detectTapGestures { change((it.x / size.width).coerceIn(0f, 1f)); finish() } }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { change((it.x / size.width).coerceIn(0f, 1f)) },
                    onDragEnd = { finish() },
                    onDragCancel = { finish() },
                ) { change, _ -> change.consume(); change((change.position.x / size.width).coerceIn(0f, 1f)) }
            },
    ) {
        val w = size.width
        val cy = size.height / 2
        val thumbX = (value.coerceIn(0f, 1f) * w).coerceIn(2.dp.toPx(), w - 2.dp.toPx())
        val lineRest = 2.dp.toPx()
        val lineWave = 4.dp.toPx()
        val wavelength = 24.dp.toPx()
        val amp = 3.5.dp.toPx() * amplitude
        drawLine(trackColor, Offset(thumbX, cy), Offset(w, cy), lineRest, StrokeCap.Round)
        val path = Path()
        var x = 0f
        val step = 2.dp.toPx()
        while (x <= thumbX) {
            // The wave dies down in the last stretch before the handle, so that it joins it without a jump.
            val fade = ((thumbX - x) / wavelength).coerceIn(0f, 1f)
            val y = cy + amp * fade * sin(2f * PI.toFloat() * x / wavelength - phase)
            if (x == 0f) path.moveTo(x, y) else path.lineTo(x, y)
            x += step
        }
        path.lineTo(thumbX, cy)
        drawPath(path, color, style = Stroke(lineWave, cap = StrokeCap.Round))
        val barW = 4.dp.toPx()
        val barH = 24.dp.toPx()
        drawRoundRect(color, Offset(thumbX - barW / 2, cy - barH / 2), Size(barW, barH), CornerRadius(barW / 2))
    }
}

private suspend fun withFrameNanosNow(): Long = androidx.compose.runtime.withFrameNanos { it }
