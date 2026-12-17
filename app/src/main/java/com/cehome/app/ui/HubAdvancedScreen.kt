package com.cehome.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ce.kit.ui.SelectableChip
import com.ce.kit.ui.SoftButton
import com.ce.kit.ui.Stepper
import com.ce.kit.ui.glass.GlassBackground
import com.ce.kit.ui.glass.GlassIconButton
import com.ce.kit.ui.glass.glassTile
import com.ce.kit.ui.glass.onBackdrop
import com.ce.kit.ui.theme.LocalSkin
import com.cehome.app.CehomeApp
import com.cehome.app.R
import com.cehome.app.hub.HubBar
import com.cehome.app.hub.HubSetting
import com.cehome.app.hub.HubSpeaker
import com.cehome.app.hub.HubState
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private fun decibels(value: Float) = if (value == value.toInt().toFloat()) "%+d dB".format(value.toInt()).replace("+0", "0") else "%+.1f dB".format(value)

private fun meters(distance: Int) = "%.1f m".format(distance / 10f)

/** What is set once and left alone: delay and level of the input, the speakers, the Hub's own limit and its bar. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HubAdvancedScreen(app: CehomeApp, onBack: () -> Unit) {
    val hub = app.hub
    val state by hub.state.collectAsState()
    val colors = MaterialTheme.colorScheme
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(failed) { if (failed) { delay(3_000); failed = false } }
    var speaker by remember { mutableStateOf(HubSpeaker.CENTER) }
    DisposableEffect(Unit) { onDispose { hub.stopTone() } }
    val source = state.source
    LaunchedEffect(state.ready, source?.index) { if (state.ready) runCatching { hub.readSettings() } }
    LaunchedEffect(state.ready) { if (!state.ready) onBack() }
    // The order outlives the screen, as every order in Cehome.
    fun order(block: suspend () -> Boolean) { app.appScope.launch { if (!block()) failed = true } }

    BackHandler(onBack = onBack)
    // The pointerInput swallows touches so nothing under this screen receives them.
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } }) {
        GlassBackground {}
        Column(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), onBack)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(stringResource(R.string.hub_advanced), style = MaterialTheme.typography.titleLarge, color = onBackdrop(colors.onSurface), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        if (failed) stringResource(R.string.command_failed) else state.name,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (failed) colors.error else onBackdrop(colors.onSurfaceVariant),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Text(stringResource(R.string.hub_advanced_body), Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.bodySmall, color = onBackdrop(colors.onSurfaceVariant))

            if (source != null) {
                val delayed = state.setting(HubSetting.DELAY, source.index)
                val gain = state.setting(HubSetting.GAIN, source.index)
                if (delayed != null || gain != null) HubSection {
                    Text(stringResource(R.string.hub_advanced_for, state.nameOf(source)), style = MaterialTheme.typography.titleMedium)
                    if (delayed != null) SettingRow(stringResource(R.string.hub_delay), stringResource(R.string.hub_delay_body)) {
                        Stepper(delayed, { v -> order { hub.set(HubSetting.DELAY, source.index, v) } }, HubSetting.DELAY.range, stringResource(R.string.hub_delay_value, delayed * 10))
                    }
                    if (gain != null) SettingRow(stringResource(R.string.hub_gain), stringResource(R.string.hub_gain_body)) {
                        Stepper(gain, { v -> order { hub.set(HubSetting.GAIN, source.index, v) } }, HubSetting.GAIN.range, decibels(gain - 15f))
                    }
                }
            }

            if (HubSpeaker.entries.all { state.setting(HubSetting.DISTANCE, it.code) != null && state.setting(HubSetting.LEVEL, it.code) != null }) HubSection {
                Text(stringResource(R.string.hub_speakers), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.hub_speakers_body), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                HubRoom(state, speaker) { speaker = it }
                val distance = state.setting(HubSetting.DISTANCE, speaker.code) ?: 0
                val level = state.setting(HubSetting.LEVEL, speaker.code) ?: 0
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(speakerName(speaker), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    val sounding = state.testing == speaker
                    SoftButton(stringResource(if (sounding) R.string.hub_test_stop else R.string.hub_test), { hub.testTone(speaker) }, icon = if (sounding) SilentIcon else SoundIcon)
                }
                SettingRow(stringResource(R.string.hub_distance), stringResource(R.string.hub_distance_body)) {
                    Stepper(distance, { v -> order { hub.set(HubSetting.DISTANCE, speaker.code, v) } }, HubSetting.DISTANCE.range, meters(distance))
                }
                SettingRow(
                    stringResource(if (speaker == HubSpeaker.SUBWOOFER) R.string.hub_bass else R.string.hub_level),
                    stringResource(if (speaker == HubSpeaker.SUBWOOFER) R.string.hub_bass_body else R.string.hub_level_body),
                ) {
                    Stepper(level, { v -> order { hub.set(HubSetting.LEVEL, speaker.code, v) } }, HubSetting.LEVEL.range, decibels((level - 30) / 2f))
                }
            }

            state.setting(HubSetting.MAX_VOLUME)?.let { max ->
                HubSection {
                    SettingRow(stringResource(R.string.hub_max), stringResource(R.string.hub_max_body)) {
                        Stepper(max / 5, { v -> order { hub.set(HubSetting.MAX_VOLUME, 0, v * 5) } }, 10..20, "$max")
                    }
                }
            }

            state.setting(HubSetting.BAR)?.let { bar ->
                HubSection {
                    Text(stringResource(R.string.hub_bar), style = MaterialTheme.typography.titleMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(HubBar.AUTO to R.string.hub_bar_auto, HubBar.ON to R.string.hub_bar_on, HubBar.OFF to R.string.hub_bar_off).forEach { (choice, name) ->
                            SelectableChip(stringResource(name), bar == choice.code, { if (bar != choice.code) order { hub.set(HubSetting.BAR, 0, choice.code) } })
                        }
                    }
                }
            }
        }
    }
}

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

/** The room from above, as in Platin's app: the screen, the sofa and every speaker with its distance, to touch one. */
@Composable
private fun HubRoom(state: HubState, selected: HubSpeaker, onSelect: (HubSpeaker) -> Unit) {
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
            val shape = LocalSkin.current.shape(RoundedCornerShape(20.dp))
            val name = speakerName(speaker)
            val level = state.setting(HubSetting.LEVEL, speaker.code) ?: 30
            val distance = state.setting(HubSetting.DISTANCE, speaker.code) ?: 0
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
                    if (state.testing == speaker) SoundIcon else if (speaker == HubSpeaker.SUBWOOFER) SubwooferIcon else SpeakerIcon,
                    null,
                    Modifier.size(28.dp),
                    tint = if (on) colors.primary else colors.onSurfaceVariant,
                )
                Text(meters(distance), style = MaterialTheme.typography.labelLarge, maxLines = 1)
                if (level != 30) Text(decibels((level - 30) / 2f), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

@Composable
private fun speakerName(speaker: HubSpeaker): String = stringResource(
    when (speaker) {
        HubSpeaker.FRONT_LEFT -> R.string.hub_front_left
        HubSpeaker.CENTER -> R.string.hub_center
        HubSpeaker.FRONT_RIGHT -> R.string.hub_front_right
        HubSpeaker.SURROUND_LEFT -> R.string.hub_surround_left
        HubSpeaker.SURROUND_RIGHT -> R.string.hub_surround_right
        HubSpeaker.SUBWOOFER -> R.string.hub_subwoofer
    },
)

/** A setting with what it is for and its control at the end. */
@Composable
private fun SettingRow(title: String, body: String? = null, control: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (body != null) Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        control()
    }
}
