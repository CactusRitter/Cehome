package com.cehome.app.ui

import com.ce.kit.ui.CeRadius
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ce.kit.ui.glass.glassTile
import com.ce.kit.ui.theme.LocalSkin
import com.cehome.app.R
import com.cehome.app.hub.HubSpeaker
import kotlin.math.abs

/** Where each speaker goes in the drawing, seen from above with the screen at the top (-1 to 1 each way). */
private fun place(speaker: HubSpeaker): Pair<Float, Float> = when (speaker) {
    HubSpeaker.FRONT_LEFT -> -1f to -0.86f
    HubSpeaker.CENTER -> 0f to -0.86f
    HubSpeaker.FRONT_RIGHT -> 1f to -0.86f
    HubSpeaker.SUBWOOFER -> -1f to 0.07f
    HubSpeaker.SURROUND_LEFT -> -1f to 1f
    HubSpeaker.SURROUND_RIGHT -> 1f to 1f
}

private val SeatPlace = 0f to 0.72f
private val SeatSize = 60.dp
private val SpeakerWidth = 88.dp
private val SpeakerHeight = 72.dp

/**
 * The room from above, as in Platin's app: the screen, the sofa and every speaker, to touch one. [label] is what each
 * speaker says under its icon and [detail] a second, smaller line.
 */
@Composable
internal fun HubRoom(
    selected: HubSpeaker,
    onSelect: (HubSpeaker) -> Unit,
    sounding: HubSpeaker?,
    label: @Composable (HubSpeaker) -> String,
    detail: @Composable (HubSpeaker) -> String?,
) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.fillMaxWidth().padding(vertical = 8.dp).height(300.dp).drawBehind {
            val w = SpeakerWidth.toPx()
            val h = SpeakerHeight.toPx()
            fun center(at: Pair<Float, Float>) = Offset(size.width / 2 + at.first * (size.width - w) / 2, size.height / 2 + at.second * (size.height - h) / 2)
            val seat = center(SeatPlace)
            HubSpeaker.entries.forEach { speaker ->
                val on = speaker == selected
                val from = center(place(speaker))
                val way = seat - from
                // From the edge of the speaker's tile to the edge of the seat: never over the numbers.
                val out = minOf(if (way.x == 0f) 1f else w / 2 / abs(way.x), if (way.y == 0f) 1f else h / 2 / abs(way.y))
                drawLine(if (on) colors.primary else colors.outline, from + way * out, seat - way * (SeatSize.toPx() / 2 / way.getDistance()), (if (on) 2.dp else 1.dp).toPx(), StrokeCap.Round)
            }
            drawLine(colors.onSurfaceVariant, Offset(size.width * 0.2f, 0f), Offset(size.width * 0.8f, 0f), 4.dp.toPx(), StrokeCap.Round)
        },
    ) {
        Box(Modifier.align(BiasAlignment(SeatPlace.first, SeatPlace.second)).size(SpeakerWidth, SpeakerHeight), contentAlignment = Alignment.Center) {
            Box(Modifier.size(SeatSize).glassTile(CircleShape), contentAlignment = Alignment.Center) {
                Icon(SofaIcon, stringResource(R.string.hub_seat), Modifier.size(32.dp), tint = colors.onSurfaceVariant)
            }
        }
        HubSpeaker.entries.forEach { speaker ->
            val (x, y) = place(speaker)
            val on = speaker == selected
            val shape = LocalSkin.current.shape(RoundedCornerShape(CeRadius.panel))
            val name = speakerName(speaker)
            Column(
                Modifier.align(BiasAlignment(x, y)).size(SpeakerWidth, SpeakerHeight)
                    .glassTile(shape, if (on) colors.primaryContainer else colors.surface.copy(alpha = 0.5f))
                    .border(if (on) 2.dp else 1.dp, if (on) colors.primary else colors.outline, shape)
                    .selectable(selected = on, role = Role.RadioButton) { onSelect(speaker) }
                    .semantics { contentDescription = name },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    if (sounding == speaker) SoundIcon else if (speaker == HubSpeaker.SUBWOOFER) SubwooferIcon else SpeakerIcon,
                    null,
                    Modifier.size(28.dp),
                    tint = if (on) colors.primary else colors.onSurfaceVariant,
                )
                Text(label(speaker), style = MaterialTheme.typography.labelLarge, maxLines = 1)
                detail(speaker)?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, maxLines = 1) }
            }
        }
    }
}

@Composable
internal fun speakerName(speaker: HubSpeaker): String = stringResource(
    when (speaker) {
        HubSpeaker.FRONT_LEFT -> R.string.hub_front_left
        HubSpeaker.CENTER -> R.string.hub_center
        HubSpeaker.FRONT_RIGHT -> R.string.hub_front_right
        HubSpeaker.SURROUND_LEFT -> R.string.hub_surround_left
        HubSpeaker.SURROUND_RIGHT -> R.string.hub_surround_right
        HubSpeaker.SUBWOOFER -> R.string.hub_subwoofer
    },
)
