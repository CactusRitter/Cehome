package com.cehome.app.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ce.kit.ui.SelectableChip
import com.ce.kit.ui.Stepper
import com.ce.kit.ui.glass.GlassBackground
import com.ce.kit.ui.glass.GlassIconButton
import com.ce.kit.ui.glass.onBackdrop
import com.cehome.app.CehomeApp
import com.cehome.app.R
import com.cehome.app.hub.HubBar
import com.cehome.app.hub.HubProtocol
import com.cehome.app.hub.HubSetting
import com.cehome.app.hub.HubSpeaker
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 15 steps of 1 dB or 30 of half a dB are 0 dB. */
private fun decibels(value: Float) = if (value == value.toInt().toFloat()) "%+d dB".format(value.toInt()).replace("+0", "0") else "%+.1f dB".format(value)

/** What is set once and left alone: delay and level of the input, bass, distances, the Hub's own limit and its bar. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HubAdvancedScreen(app: CehomeApp, onBack: () -> Unit) {
    val hub = app.hub
    val state by hub.state.collectAsState()
    val colors = MaterialTheme.colorScheme
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(failed) { if (failed) { delay(3_000); failed = false } }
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

            val bass = HubProtocol.BASS_GROUPS.mapNotNull { state.setting(HubSetting.BASS, it) }
            if (bass.size == HubProtocol.BASS_GROUPS.size) HubSection {
                SettingRow(stringResource(R.string.hub_bass), stringResource(if (bass.distinct().size == 1) R.string.hub_bass_body else R.string.hub_bass_mixed)) {
                    Stepper(bass.first(), { v -> order { hub.setBass(v) } }, HubSetting.BASS.range, decibels((bass.first() - 30) / 2f))
                }
            }

            if (HubSpeaker.entries.all { state.setting(HubSetting.DISTANCE, it.code) != null }) HubSection {
                Text(stringResource(R.string.hub_distances), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.hub_distances_body), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                HubSpeaker.entries.forEach { speaker ->
                    val distance = state.setting(HubSetting.DISTANCE, speaker.code) ?: return@forEach
                    SettingRow(speakerName(speaker)) {
                        Stepper(distance, { v -> order { hub.set(HubSetting.DISTANCE, speaker.code, v) } }, HubSetting.DISTANCE.range, "%.1f m".format(distance / 10f))
                    }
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
