package com.cehome.app.ui

import com.ce.kit.ui.LinkIcon
import com.ce.kit.ui.centeredContent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ce.kit.ui.SegmentedControl
import com.ce.kit.ui.SelectableChip
import com.ce.kit.ui.SoftButton
import com.ce.kit.ui.Stepper
import com.ce.kit.ui.glass.GlassBackground
import com.ce.kit.ui.glass.GlassIconButton
import com.ce.kit.ui.glass.GlassSwitch
import com.ce.kit.ui.glass.onBackdrop
import com.ce.kit.ui.settings.BigRow
import com.ce.kit.ui.settings.IconBubble
import com.cehome.app.CehomeApp
import com.cehome.app.R
import com.cehome.app.hub.HubBar
import com.cehome.app.hub.HubGroup
import com.cehome.app.hub.HubSetting
import com.cehome.app.hub.HubSpeaker
import com.cehome.app.hub.HubState
import com.cehome.app.hub.SurroundHub
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal fun decibels(value: Float) = if (value == value.toInt().toFloat()) "%+d dB".format(value.toInt()).replace("+0", "0") else "%+.1f dB".format(value)

private fun meters(distance: Int) = "%.1f m".format(distance / 10f)

/** Sends an order that outlives the screen, as every order in Cehome, and says so if it fails. */
internal typealias HubOrder = (suspend () -> Boolean) -> Unit

/** Changing a speaker's place: touching the other one, waiting for the Hub, done. */
private enum class HubMove { NONE, PICK, WORKING, DONE }

private enum class HubPage { INPUT, SPEAKERS, BASS, EQUALIZER, DEVICE }

/** What is set once and left alone, sorted by what it is about. */
@Composable
fun HubAdvancedScreen(app: CehomeApp, onBack: () -> Unit) {
    val hub = app.hub
    val state by hub.state.collectAsState()
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(failed) { if (failed) { delay(3_000); failed = false } }
    var page by rememberSaveable { mutableStateOf<HubPage?>(null) }
    val source = state.source
    LaunchedEffect(state.ready, source?.index) { if (state.ready) runCatching { hub.readSettings() } }
    LaunchedEffect(state.ready) { if (!state.ready) onBack() }
    val order: HubOrder = { block -> app.appScope.launch { if (!block()) failed = true } }
    val toIndex = { page = null }
    val input = stringResource(R.string.hub_advanced_for, source?.let(state::nameOf).orEmpty())

    when (page) {
        null -> HubFrame(stringResource(R.string.hub_advanced), state.name, failed, onBack) {
            HubNote(R.string.hub_advanced_body)
            HubIndexRow(0, input, R.string.hub_page_input, LinkIcon) { page = HubPage.INPUT }
            HubIndexRow(1, stringResource(R.string.hub_speakers), R.string.hub_page_speakers, SpeakerIcon) { page = HubPage.SPEAKERS }
            HubIndexRow(2, stringResource(R.string.hub_bass), R.string.hub_page_bass, SubwooferIcon) { page = HubPage.BASS }
            HubIndexRow(3, stringResource(R.string.hub_equalizer), R.string.hub_page_equalizer, EqualizerIcon) { page = HubPage.EQUALIZER }
            HubIndexRow(4, stringResource(R.string.hub_device), R.string.hub_page_device, DevicesIcon) { page = HubPage.DEVICE }
        }
        HubPage.INPUT -> HubFrame(input, state.name, failed, toIndex) { InputPage(hub, state, order) }
        HubPage.SPEAKERS -> HubFrame(stringResource(R.string.hub_speakers), state.name, failed, toIndex) { SpeakersPage(hub, state, order) }
        HubPage.BASS -> HubFrame(stringResource(R.string.hub_bass), state.name, failed, toIndex) { BassPage(hub, state, order) }
        HubPage.EQUALIZER -> HubEqualizer(hub, state, failed, order, toIndex)
        HubPage.DEVICE -> HubFrame(stringResource(R.string.hub_device), state.name, failed, toIndex) { DevicePage(hub, state, order) }
    }
}

/** A screen of the Hub's settings: its title, the arrow back and its cards. */
@Composable
internal fun HubFrame(title: String, subtitle: String, failed: Boolean, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    BackHandler(onBack = onBack)
    // The pointerInput swallows touches so nothing under this screen receives them.
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } }) {
        GlassBackground {}
        Column(
            Modifier.centeredContent().windowInsetsPadding(WindowInsets.safeDrawing).verticalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.height(com.ce.kit.ui.CeHeaderHeight), verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), onBack)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(title, style = MaterialTheme.typography.titleLarge, color = onBackdrop(colors.onSurface), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        if (failed) stringResource(R.string.command_failed) else subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (failed) colors.error else onBackdrop(colors.onSurfaceVariant),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            content()
        }
    }
}

/** A line of explanation over the background. */
@Composable
internal fun HubNote(text: Int) = Text(
    stringResource(text),
    Modifier.padding(horizontal = 12.dp),
    style = MaterialTheme.typography.bodySmall,
    color = onBackdrop(MaterialTheme.colorScheme.onSurfaceVariant),
)

@Composable
private fun HubIndexRow(index: Int, title: String, body: Int, icon: ImageVector, onClick: () -> Unit) =
    BigRow(title, stringResource(body), index, onClick) { IconBubble { Icon(icon, null, tint = MaterialTheme.colorScheme.onPrimaryContainer) } }

@Composable
private fun InputPage(hub: SurroundHub, state: HubState, order: HubOrder) {
    val source = state.source ?: return
    HubNote(R.string.hub_input_note)
    HubSection {
        state.setting(HubSetting.DELAY, source.index)?.let { delayed ->
            SettingRow(stringResource(R.string.hub_delay), stringResource(R.string.hub_delay_body)) {
                Stepper(delayed, { v -> order { hub.set(HubSetting.DELAY, source.index, v) } }, HubSetting.DELAY.range, stringResource(R.string.hub_delay_value, delayed * 10))
            }
        }
        state.setting(HubSetting.GAIN, source.index)?.let { gain ->
            SettingRow(stringResource(R.string.hub_gain), stringResource(R.string.hub_gain_body)) {
                Stepper(gain, { v -> order { hub.set(HubSetting.GAIN, source.index, v) } }, HubSetting.GAIN.range, decibels(gain - 15f))
            }
        }
    }
}

@Composable
private fun SpeakersPage(hub: SurroundHub, state: HubState, order: HubOrder) {
    var speaker by rememberSaveable { mutableStateOf(HubSpeaker.CENTER) }
    var move by remember { mutableStateOf(HubMove.NONE) }
    DisposableEffect(Unit) { onDispose { hub.stopTone() } }
    HubNote(R.string.hub_speakers_body)
    if (HubSpeaker.entries.any { state.setting(HubSetting.DISTANCE, it.code) == null || state.setting(HubSetting.LEVEL, it.code) == null }) return
    fun level(of: HubSpeaker) = state.setting(HubSetting.LEVEL, of.code) ?: 30
    fun distance(of: HubSpeaker) = state.setting(HubSetting.DISTANCE, of.code) ?: 0
    HubSection {
        val select = { chosen: HubSpeaker ->
            val from = speaker
            if (move == HubMove.PICK && chosen != from && chosen != HubSpeaker.SUBWOOFER) {
                move = HubMove.WORKING
                order { hub.swap(from, chosen).also { done -> move = if (done) HubMove.DONE else HubMove.NONE } }
            } else if (move != HubMove.WORKING) move = HubMove.NONE
            speaker = chosen
        }
        HubRoom(speaker, select, state.testing, { meters(distance(it)) }) { each -> level(each).takeIf { it != 30 }?.let { decibels((it - 30) / 2f) } }
    }
    HubSection {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(speakerName(speaker), style = MaterialTheme.typography.titleMedium)
                // The Hub lists the speakers it knows, also when they are switched off: it does not say more.
                state.paired?.let { all ->
                    val paired = all.firstOrNull { it.channel == speaker.code }
                    Text(
                        paired?.let { stringResource(R.string.hub_paired, it.name) } ?: stringResource(R.string.hub_not_paired),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (paired == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            val sounding = state.testing == speaker
            SoftButton(stringResource(if (sounding) R.string.hub_test_stop else R.string.hub_test), { hub.testTone(speaker) }, icon = if (sounding) SilentIcon else SoundIcon)
        }
        // The subwoofer is of another kind: it has no other place to go.
        if (speaker != HubSpeaker.SUBWOOFER && state.paired?.any { it.channel == speaker.code } == true) {
            val body = when (move) {
                HubMove.NONE -> R.string.hub_move_body
                HubMove.PICK -> R.string.hub_move_pick
                HubMove.WORKING -> R.string.hub_move_working
                HubMove.DONE -> R.string.hub_move_done
            }
            SettingRow(stringResource(R.string.hub_move), stringResource(body)) {
                val picking = move == HubMove.PICK
                if (move != HubMove.WORKING) SoftButton(stringResource(if (picking) com.ce.kit.R.string.action_cancel else R.string.hub_move_do), { move = if (picking) HubMove.NONE else HubMove.PICK })
            }
        }
        SettingRow(stringResource(R.string.hub_distance), stringResource(R.string.hub_distance_body)) {
            Stepper(distance(speaker), { v -> order { hub.set(HubSetting.DISTANCE, speaker.code, v) } }, HubSetting.DISTANCE.range, meters(distance(speaker)))
        }
        SettingRow(stringResource(R.string.hub_level), stringResource(R.string.hub_level_body)) {
            Stepper(level(speaker), { v -> order { hub.set(HubSetting.LEVEL, speaker.code, v) } }, HubSetting.LEVEL.range, decibels((level(speaker) - 30) / 2f))
        }
    }
}

/** The crossovers Platin's app offers; 0 is the whole sound and, for the subwoofer, 1 is nothing. */
private val SpeakerCrossovers = listOf(0) + (40..200 step 10)
private val SubwooferCrossovers = listOf(1) + (40..200 step 10) + 0

/** Steps through [values]; a value from elsewhere that is not among them counts as the nearest. */
@Composable
internal fun ListStepper(value: Int, values: List<Int>, label: String, onValue: (Int) -> Unit) {
    val at = values.indexOf(value).takeIf { it >= 0 } ?: values.indices.minBy { abs(values[it] - value) }
    Stepper(at, { onValue(values[it]) }, values.indices, label)
}

@Composable
private fun BassPage(hub: SurroundHub, state: HubState, order: HubOrder) {
    val groups = listOf(HubGroup.FRONT to R.string.hub_group_front, HubGroup.CENTER to R.string.hub_center, HubGroup.SURROUND to R.string.hub_group_surround)
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val group = groups[tab].first
    HubNote(R.string.hub_bass_note)
    HubSection {
        SegmentedControl(groups.map { stringResource(it.second) }, tab, { tab = it }, Modifier.fillMaxWidth())
        state.setting(HubSetting.HIGH_PASS, group.code)?.let { hz ->
            SettingRow(stringResource(R.string.hub_high_pass), stringResource(R.string.hub_high_pass_body)) {
                ListStepper(hz, SpeakerCrossovers, if (hz == 0) stringResource(R.string.hub_everything) else "$hz Hz") { v -> order { hub.set(HubSetting.HIGH_PASS, group.code, v) } }
            }
        }
        val low = state.setting(HubSetting.LOW_PASS, group.code)
        if (low != null) SettingRow(stringResource(R.string.hub_low_pass), stringResource(R.string.hub_low_pass_body)) {
            val label = when (low) {
                0 -> stringResource(R.string.hub_everything)
                1 -> stringResource(R.string.hub_nothing)
                else -> "$low Hz"
            }
            ListStepper(low, SubwooferCrossovers, label) { v -> order { hub.set(HubSetting.LOW_PASS, group.code, v) } }
        }
        if (low != 1) BassLevel(hub, state, group, R.string.hub_bass_level, R.string.hub_bass_level_body, order)
    }
    if (state.setting(HubSetting.BASS, HubGroup.EFFECTS.code) != null) HubSection {
        BassLevel(hub, state, HubGroup.EFFECTS, R.string.hub_effects, R.string.hub_effects_body, order)
    }
    state.setting(HubSetting.CROSSOVER_FREE)?.let { free ->
        HubSection {
            HubSwitch(stringResource(R.string.hub_keep_bass), stringResource(R.string.hub_keep_bass_body), free == 0) { keep ->
                order { hub.set(HubSetting.CROSSOVER_FREE, 0, if (keep) 0 else 1) }
            }
        }
    }
}

@Composable
private fun BassLevel(hub: SurroundHub, state: HubState, group: HubGroup, title: Int, body: Int, order: HubOrder) {
    val bass = state.setting(HubSetting.BASS, group.code) ?: return
    SettingRow(stringResource(title), stringResource(body)) {
        Stepper(bass, { v -> order { hub.set(HubSetting.BASS, group.code, v) } }, HubSetting.BASS.range, decibels((bass - 30) / 2f))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DevicePage(hub: SurroundHub, state: HubState, order: HubOrder) {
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
    HubSection {
        Text(stringResource(R.string.hub_info), style = MaterialTheme.typography.titleMedium)
        state.remote?.let { InfoRow(stringResource(R.string.hub_remote), stringResource(if (it.connected) R.string.hub_remote_on else R.string.hub_remote_off)) }
        state.paired?.let { InfoRow(stringResource(R.string.hub_paired_speakers), "${it.size}") }
        listOf("mcu" to R.string.hub_version_system, "ls9" to R.string.hub_version_streaming, "sumt" to R.string.hub_version_wisa).forEach { (part, name) ->
            state.versions[part]?.takeIf { it.isNotBlank() }?.let { InfoRow(stringResource(name), it) }
        }
        Text(stringResource(R.string.hub_info_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun InfoRow(name: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Text(value, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A setting with what it is for and its control at the end. */
@Composable
internal fun SettingRow(title: String, body: String? = null, control: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (body != null) Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        control()
    }
}

/** The same with a switch; the whole row is the touch target. */
@Composable
internal fun HubSwitch(title: String, body: String?, checked: Boolean, onChange: (Boolean) -> Unit) =
    Box(Modifier.toggleable(value = checked, role = Role.Switch, onValueChange = onChange)) { SettingRow(title, body) { GlassSwitch(checked, null) } }
