package com.cehome.app.ui

import androidx.compose.animation.togetherWith
import com.ce.kit.ui.glass.glassSpring
import com.ce.kit.ui.CeRadius
import com.ce.kit.ui.centeredContent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.size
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ce.kit.ui.GlassDialog
import com.ce.kit.ui.GlassTextField
import com.ce.kit.ui.SelectableChip
import com.ce.kit.ui.SoftButton
import com.ce.kit.ui.TextAction
import com.ce.kit.ui.glass.GlassBackground
import com.ce.kit.ui.glass.GlassIconButton
import com.ce.kit.ui.glass.GlassKind
import com.ce.kit.ui.glass.glass
import com.ce.kit.ui.glass.onBackdrop
import com.ce.kit.ui.theme.LocalSkin
import com.cehome.app.CehomeApp
import com.cehome.app.R
import com.ce.kit.ui.settings.SettingsCard
import com.ce.kit.ui.glass.GlassSwitch
import androidx.compose.material.icons.filled.Star
import com.cehome.app.hub.HubLink
import com.cehome.app.hub.HubMode
import com.cehome.app.hub.HubProtocol
import com.cehome.app.hub.HubSource
import com.cehome.app.hub.HubState
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The key that opens [HubScreen] through [LocalDetail]. */
const val HUB_KEY = "h:hub"

@Composable
fun modeName(mode: HubMode): String = when (mode) {
    HubMode.DIRECT -> stringResource(R.string.hub_direct)
    HubMode.AUTO -> stringResource(R.string.hub_auto)
    HubMode.STEREO -> stringResource(R.string.hub_stereo)
    HubMode.DOLBY_MUSIC -> "Dolby Music"
    HubMode.DOLBY_MOVIE -> "Dolby Movie"
    HubMode.DTS -> "DTS Neural:X"
    HubMode.NIGHT -> stringResource(R.string.hub_night)
}

/** One line for the Hub's card: the input and the sound mode, or why they are not there. */
@Composable
fun hubStatus(hub: HubState): String = when {
    hub.link == HubLink.UNREACHABLE -> stringResource(R.string.unreachable)
    hub.link != HubLink.CONNECTED -> stringResource(R.string.hub_connecting)
    hub.on == false -> stringResource(R.string.state_off)
    else -> listOfNotNull(hub.source?.let(hub::nameOf), hub.mode?.let { modeName(it) }).joinToString(" · ")
}

/** The Surround Hub X at home: what it receives, its volume, its input and its sound mode. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HubScreen(app: CehomeApp, onBack: () -> Unit) {
    val hub = app.hub
    val real by hub.state.collectAsState()
    val state = real
    val house by app.home.state.collectAsState()
    val settings by app.settings.state.collectAsState()
    // The Hub's entry in the house: what its star marks as a favourite, as for any other device.
    val device = house.devices().firstOrNull { it.key.startsWith("m:") && it.name == state.name }
    val colors = MaterialTheme.colorScheme
    var failed by remember { mutableStateOf(false) }
    var advanced by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<HubSource?>(null) }
    LaunchedEffect(failed) { if (failed) { delay(3_000); failed = false } }
    // The remote's power button is not announced: ask while this screen is open, unhurriedly.
    LaunchedEffect(state.link) {
        delay(HUB_READ_DELAY)
        while (state.link == HubLink.CONNECTED) { runCatching { hub.readAll() }; delay(15_000) }
    }
    // The order outlives the screen, as every order in Cehome.
    fun order(block: suspend () -> Boolean) { app.appScope.launch { if (!block()) failed = true } }

    // The advanced settings open as the Settings of the app do.
    androidx.compose.animation.AnimatedContent(
        advanced, if (LocalInPanel.current) Modifier else Modifier.fillMaxSize(),
        transitionSpec = { androidx.compose.animation.fadeIn(glassSpring()) togetherWith androidx.compose.animation.fadeOut(glassSpring()) },
        label = "hubSettings",
    ) { settingsOpen ->
    if (settingsOpen) {
        // The pointerInput swallows touches so nothing under this screen receives them.
        Box(Modifier.pointerInput(Unit) { detectTapGestures { } }) { HubAdvancedScreen(app) { advanced = false } }
        return@AnimatedContent
    }
    BackHandler(onBack = onBack)
    // The pointerInput swallows touches so nothing under this screen receives them.
    val inPanel = LocalInPanel.current
    Box((if (inPanel) Modifier else Modifier.fillMaxSize()).pointerInput(Unit) { detectTapGestures { } }) {
        if (!inPanel) GlassBackground {}
        Column(
            (if (inPanel) Modifier.fillMaxWidth() else Modifier.centeredContent().windowInsetsPadding(WindowInsets.safeDrawing)).verticalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // The same header and on/off row as every other device; what is the Hub's own comes below.
            com.ce.kit.ui.CeBackHeader(
                onBack.takeUnless { LocalFixedPanel.current }, stringResource(R.string.back), state.name,
                subtitle = listOfNotNull(stringResource(R.string.home_title), device?.room).joinToString(" · "),
                end = {
                    if (device != null) {
                        val favorite = device.stable in settings.favorites
                        GlassIconButton(Icons.Filled.Star, stringResource(if (favorite) R.string.favorite_remove else R.string.favorite_add), { app.settings.toggleFavorite(device.stable) }, tint = if (favorite) colors.primary else colors.onSurfaceVariant)
                    }
                },
            )
            com.ce.kit.ui.CeReveal(state.link == HubLink.CONNECTED) { SettingsCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (failed) stringResource(R.string.command_failed) else hubStatus(state),
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium,
                        color = if (failed) colors.error else colors.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    // Not through Google Home: it does not notice when the projector or the remote switch the Hub off, nor does it wake it.
                    val on = state.on
                    if (on != null) GlassSwitch(on, { order { hub.setPower(!on) } })
                }
            } }
            // Connecting, off or everything: each state takes the place of the last one.
            com.ce.kit.ui.CeSwap(if (state.link != HubLink.CONNECTED) state.link else state.on != false, Modifier.fillMaxWidth()) { now -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (now is HubLink) {
                HubSection { Text(stringResource(if (now == HubLink.UNREACHABLE) R.string.hub_unreachable else R.string.hub_connecting), style = MaterialTheme.typography.bodyMedium) }
                return@Column
            }
            if (now == false) {
                HubSection { Text(stringResource(R.string.hub_off), style = MaterialTheme.typography.bodyMedium) }
                return@Column
            }

            state.volume?.let { volume ->
                val limit = state.limit.toFloat()
                LevelCard(
                    stringResource(R.string.volume),
                    (volume.value / limit).coerceIn(0f, 1f),
                    enabled = !volume.locked,
                    onRelease = true,
                    // Above the limit (set with another app) the real number shows, not the end of the bar.
                    number = { fraction -> if (volume.value > limit && fraction >= 1f) "${volume.value}" else "${(fraction * limit).roundToInt()}" },
                ) { value -> order { hub.setVolume((value * limit).roundToInt()) } }
                if (volume.locked) HubSection {
                    Text(stringResource(R.string.hub_locked, volume.value), style = MaterialTheme.typography.bodyMedium)
                    SoftButton(stringResource(R.string.hub_unlock), { order { hub.unlock() } })
                } else Text(
                    stringResource(R.string.hub_volume_hint),
                    Modifier.padding(horizontal = 12.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = onBackdrop(colors.onSurfaceVariant),
                )
            }

            HubSection {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.hub_source), style = MaterialTheme.typography.titleMedium)
                        state.format?.let(HubProtocol::signal)?.let { signal ->
                            Text(
                                if (HubProtocol.noSignal(signal)) stringResource(R.string.hub_no_signal) else stringResource(R.string.hub_signal, signal),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }
                    // A plain pencil: a small side action, not a button of its own.
                    state.source?.let { source -> androidx.compose.material3.IconButton({ renaming = source }) { androidx.compose.material3.Icon(Icons.Filled.Edit, stringResource(R.string.hub_rename), Modifier.size(20.dp)) } }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.sources.forEach { source -> SelectableChip(state.nameOf(source), source.active, { if (!source.active) order { hub.choose(source) } }) }
                }
            }

            HubSection {
                Text(stringResource(R.string.hub_mode), style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HubMode.entries.forEach { mode -> SelectableChip(modeName(mode), state.mode == mode, { if (state.mode != mode) order { hub.setMode(mode) } }) }
                }
            }
            // Touched once and left alone: out of the way, at the end.
            TextAction(stringResource(R.string.hub_advanced), { advanced = true }, Modifier.align(Alignment.CenterHorizontally), onBackdrop(colors.onSurfaceVariant))
            } }
        }
        var name by remember(renaming?.index) { mutableStateOf(renaming?.let { state.names[it.index] }.orEmpty()) }
        val shown = renaming
        GlassDialog(
            visible = shown != null,
            title = stringResource(R.string.hub_rename),
            message = stringResource(R.string.hub_rename_body, shown?.name.orEmpty()),
            confirmLabel = stringResource(R.string.hub_rename_save),
            onConfirm = { shown?.let { hub.rename(it.index, name) }; renaming = null },
            onDismiss = { renaming = null },
        ) { GlassTextField(name, { name = it.take(24) }, Modifier.fillMaxWidth(), placeholder = shown?.name, singleLine = true) }
    }
    }
}

@Composable
internal fun HubSection(content: @Composable ColumnScope.() -> Unit) {
    val shape = LocalSkin.current.shape(RoundedCornerShape(CeRadius.sheet))
    Column(Modifier.fillMaxWidth().glass(shape, GlassKind.Card).clip(shape).padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
}
