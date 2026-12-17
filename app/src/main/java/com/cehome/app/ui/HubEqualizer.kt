package com.cehome.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ce.kit.ui.AccentButton
import com.ce.kit.ui.PlainIconButton
import com.ce.kit.ui.SelectableChip
import com.ce.kit.ui.SoftButton
import com.ce.kit.ui.Stepper
import com.ce.kit.ui.glass.GlassSlider
import com.cehome.app.R
import com.cehome.app.hub.FilterType
import com.cehome.app.hub.HubFilter
import com.cehome.app.hub.HubGroup
import com.cehome.app.hub.HubSetting
import com.cehome.app.hub.HubSpeaker
import com.cehome.app.hub.HubState
import com.cehome.app.hub.SurroundHub
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.roundToInt

/** The usual steps of an equalizer, a third of an octave apart. */
private val Frequencies = listOf(
    20, 25, 32, 40, 50, 63, 80, 100, 125, 160, 200, 250, 315, 400, 500, 630, 800,
    1000, 1250, 1600, 2000, 2500, 3150, 4000, 5000, 6300, 8000, 10000, 12500, 16000, 20000,
)

/** In hundredths, from the widest zone to the narrowest. */
private val Widths = listOf(50, 70, 100, 140, 200, 300, 400, 600, 800)

private val Gains = -10..10

/** Where each kind of filter starts: on the voices, the bass or the treble. */
private val FilterType.startHz get() = when (this) {
    FilterType.PEAK -> 1000
    FilterType.LOW_SHELF -> 100
    FilterType.HIGH_PASS, FilterType.HIGH_PASS_SOFT -> 80
    FilterType.HIGH_SHELF, FilterType.LOW_PASS, FilterType.LOW_PASS_SOFT -> 8000
}

/** Without the zeros (and the decimal sign) that say nothing at the end. */
private fun short(value: Float) = "%.2f".format(value).trimEnd('0').trimEnd(',', '.')

private fun hertz(hz: Int) = if (hz < 1000) "$hz Hz" else "${short(hz / 1000f)} kHz"

@Composable
private fun filterName(type: FilterType?): String = stringResource(
    when (type) {
        FilterType.PEAK -> R.string.hub_filter_peak
        FilterType.LOW_SHELF -> R.string.hub_filter_bass
        FilterType.HIGH_SHELF -> R.string.hub_filter_treble
        FilterType.HIGH_PASS -> R.string.hub_filter_cut_bass
        FilterType.HIGH_PASS_SOFT -> R.string.hub_filter_cut_bass_soft
        FilterType.LOW_PASS -> R.string.hub_filter_cut_treble
        FilterType.LOW_PASS_SOFT -> R.string.hub_filter_cut_treble_soft
        null -> R.string.hub_filter_other
    },
)

/** A curve for each speaker, made of filters, and Platin's room correction. */
@Composable
internal fun HubEqualizer(hub: SurroundHub, state: HubState, failed: Boolean, order: HubOrder, onBack: () -> Unit) {
    var speaker by rememberSaveable { mutableStateOf(HubSpeaker.CENTER) }
    // The filter being written and its place (null for a new one).
    var editing by remember { mutableStateOf<Pair<Int?, HubFilter>?>(null) }
    LaunchedEffect(state.ready) { if (state.ready) runCatching { hub.readEqualizer() } }
    val curve = state.curveOf(speaker)
    val filters = curve?.let { state.filters[it.id] }

    val now = editing
    if (now != null && curve != null && filters != null) {
        val (place, filter) = now
        HubFilterPage(speaker, filter, filters.filterKeys { it != place }.values.filterNotNull(), failed, { editing = null }) { made ->
            editing = null
            if (place == null || made != filter) order { hub.setFilter(curve.id, place, made) }
        }
    } else HubFrame(stringResource(R.string.hub_equalizer), state.name, failed, onBack) {
        HubNote(R.string.hub_equalizer_body)
        HubSection {
            HubRoom(
                speaker,
                { speaker = it },
                null,
                { each ->
                    when (val count = state.curveOf(each)?.let { state.filters[it.id]?.size }) {
                        null -> "…"
                        0 -> stringResource(R.string.hub_curve_flat)
                        else -> pluralStringResource(R.plurals.hub_curve_filters, count, count)
                    }
                },
            ) { each -> if (state.curveOf(each)?.let { !it.active && !state.filters[it.id].isNullOrEmpty() } == true) stringResource(R.string.hub_curve_off) else null }
        }
        if (curve != null && filters != null) HubSection {
            if (filters.isEmpty()) Text(speakerName(speaker), style = MaterialTheme.typography.titleMedium)
            else HubSwitch(speakerName(speaker), null, curve.active) { on -> order { hub.setCurve(curve.id, on) } }
            CurveGraph(filters.values.filterNotNull(), curve.active || filters.isEmpty())
            filters.toSortedMap().forEach { (place, filter) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(
                        Modifier.weight(1f).then(if (filter != null) Modifier.clickable(role = Role.Button) { editing = place to filter } else Modifier).padding(vertical = 8.dp),
                    ) {
                        Text(filterName(filter?.type), style = MaterialTheme.typography.bodyLarge)
                        if (filter != null) Text(
                            listOfNotNull(hertz(filter.hz), if (filter.type.hasGain) decibels(filter.gain.toFloat()) else null).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    PlainIconButton(Icons.Filled.Delete, stringResource(R.string.hub_filter_delete), { order { hub.deleteFilter(curve.id, place) } })
                }
            }
            if (filters.size < SurroundHub.MAX_FILTERS) {
                SoftButton(stringResource(R.string.hub_filter_add), { editing = null to HubFilter(FilterType.PEAK, FilterType.PEAK.startHz) }, icon = Icons.Filled.Add)
            }
        }
        val groups = listOf(HubGroup.FRONT, HubGroup.CENTER, HubGroup.SURROUND)
        if (groups.all { state.setting(HubSetting.ROOM, it.code) != null }) HubSection {
            HubSwitch(stringResource(R.string.hub_room), stringResource(R.string.hub_room_body), groups.any { state.setting(HubSetting.ROOM, it.code) != 0 }) { on ->
                order { groups.map { hub.set(HubSetting.ROOM, it.code, if (on) 1 else 0) }.all { it } }
            }
        }
    }
}

/** One filter, seen on the curve while it is made; nothing reaches the Hub until it is saved. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HubFilterPage(speaker: HubSpeaker, start: HubFilter, others: List<HubFilter>, failed: Boolean, onBack: () -> Unit, onSave: (HubFilter) -> Unit) {
    var filter by remember { mutableStateOf(start) }
    HubFrame(stringResource(R.string.hub_filter), speakerName(speaker), failed, onBack) {
        HubSection { CurveGraph(others + filter, true, filter.hz) }
        HubSection {
            Text(stringResource(R.string.hub_filter_type), style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterType.entries.forEach { type ->
                    SelectableChip(filterName(type), filter.type == type, {
                        if (filter.type != type) {
                            // A frequency already chosen stays.
                            val hz = if (filter.hz == filter.type.startHz) type.startHz else filter.hz
                            filter = HubFilter(type, hz, if (type.hasQ && !type.hasGain) 70 else 100, if (type.hasGain) filter.gain else 0)
                        }
                    })
                }
            }
        }
        HubSection {
            val at = Frequencies.indices.minBy { abs(Frequencies[it] - filter.hz) }
            SettingRow(stringResource(R.string.hub_frequency), stringResource(R.string.hub_frequency_body)) {
                ListStepper(filter.hz, Frequencies, hertz(filter.hz)) { filter = filter.copy(hz = it) }
            }
            GlassSlider(at.toFloat(), { filter = filter.copy(hz = Frequencies[it.roundToInt()]) }, valueRange = 0f..Frequencies.lastIndex.toFloat())
            if (filter.type.hasGain) SettingRow(stringResource(R.string.hub_filter_gain), stringResource(R.string.hub_filter_gain_body)) {
                Stepper(filter.gain, { filter = filter.copy(gain = it) }, Gains, decibels(filter.gain.toFloat()))
            }
            if (filter.type.hasQ) SettingRow(
                stringResource(R.string.hub_filter_q),
                stringResource(if (filter.type.hasGain) R.string.hub_filter_q_body else R.string.hub_filter_q_cut_body),
            ) {
                ListStepper(filter.q, Widths, "Q ${short(filter.q / 100f)}") { filter = filter.copy(q = it) }
            }
        }
        AccentButton(stringResource(R.string.hub_filter_save), { onSave(filter) }, Modifier.fillMaxWidth(), enabled = !filter.type.hasGain || filter.gain != 0)
    }
}

private val GraphPoints = HubFilter.spread(160)

/** What [filters] do together, from 20 Hz to 20 kHz; [mark] is the frequency being moved. */
@Composable
private fun CurveGraph(filters: List<HubFilter>, active: Boolean, mark: Int? = null) {
    val colors = MaterialTheme.colorScheme
    val curve = remember(filters) { HubFilter.response(filters, GraphPoints) }
    val top = max(12.0, curve.max() + 2).toFloat()
    val description = stringResource(R.string.hub_curve)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Canvas(Modifier.fillMaxWidth().height(140.dp).semantics { contentDescription = description }) {
            fun y(decibels: Float) = (size.height / 2 * (1 - decibels / top)).coerceIn(0f, size.height)
            fun x(hz: Int) = ln(hz / 20f) / ln(1000f) * size.width
            for (line in listOf(-6f, 6f)) drawLine(colors.outline.copy(alpha = 0.4f), Offset(0f, y(line)), Offset(size.width, y(line)), 1.dp.toPx())
            for (line in listOf(100, 1000, 10000)) drawLine(colors.outline.copy(alpha = 0.4f), Offset(x(line), 0f), Offset(x(line), size.height), 1.dp.toPx())
            drawLine(colors.outline, Offset(0f, y(0f)), Offset(size.width, y(0f)), 1.dp.toPx())
            if (mark != null) drawLine(colors.primary.copy(alpha = 0.4f), Offset(x(mark), 0f), Offset(x(mark), size.height), 2.dp.toPx())
            val path = Path()
            curve.forEachIndexed { i, decibels ->
                val px = size.width * i / (curve.size - 1)
                if (i == 0) path.moveTo(px, y(decibels.toFloat())) else path.lineTo(px, y(decibels.toFloat()))
            }
            drawPath(path, if (active) colors.primary else colors.outline, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf(R.string.hub_filter_bass, R.string.hub_voices, R.string.hub_filter_treble).forEach {
                Text(stringResource(it), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            }
        }
    }
}
