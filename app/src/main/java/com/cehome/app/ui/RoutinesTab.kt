package com.cehome.app.ui

import com.ce.kit.ui.animatedFill
import com.ce.kit.ui.CeSwap
import com.ce.kit.ui.CeReveal
import com.ce.kit.ui.CeItem
import com.ce.kit.ui.CeRadius
import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ce.kit.ui.GlassDialog
import com.ce.kit.ui.GlassTextField
import com.ce.kit.ui.SelectableChip
import com.ce.kit.ui.SoftButton
import com.ce.kit.ui.WindowTokens
import com.ce.kit.ui.centeredContent
import com.ce.kit.ui.glass.GlassKind
import com.ce.kit.ui.glass.GlassSwitch
import com.ce.kit.ui.glass.glass
import com.ce.kit.ui.glass.onBackdrop
import com.ce.kit.ui.springClickable
import com.cehome.app.CehomeApp
import com.cehome.app.R
import com.cehome.app.routines.HomePlace
import com.cehome.app.routines.Routine
import com.cehome.app.routines.RoutineRunner
import com.cehome.app.routines.RoutineText
import com.cehome.app.routines.RoutineTime
import com.cehome.app.routines.RunRecord
import com.cehome.app.routines.SKIP_CONDITION
import com.cehome.app.routines.SKIP_LATE
import com.cehome.app.routines.SKIP_OFF
import com.cehome.app.routines.SKIP_RESTING
import com.cehome.app.routines.SkipRecord
import com.cehome.app.routines.Starter
import com.cehome.app.routines.Step
import com.cehome.app.routines.LightMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.time.Duration
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.util.Date

private enum class Filter(val label: Int) { ALL(R.string.rt_filter_all), PLACE(R.string.rt_filter_place), TIME(R.string.rt_filter_time) }

/** What the tab shows: the routines, their history and the home place. */
private class RoutineData(val routines: List<Routine>, val history: Map<String, List<RunRecord>>, val skips: List<SkipRecord>, val place: HomePlace?)

/** One line of the activity list: a run (ok or failed) or a start that did not go ahead ([ok] null). */
private data class Entry(val at: Long, val routine: String, val ok: Boolean?, val text: String)

private fun Routine.matches(f: Filter) = when (f) {
    Filter.ALL -> true
    Filter.PLACE -> starters.any { it == Starter.Arrive || it == Starter.Leave }
    Filter.TIME -> starters.any { it is Starter.At }
}

/** The automatic routine that starts next at a time (those that start on arriving or leaving have no time), and when. */
private fun nextRun(routines: List<Routine>, place: HomePlace?, now: ZonedDateTime): Pair<Routine, ZonedDateTime>? =
    routines.mapNotNull { r -> nextOf(r, place, now)?.let { r to it } }.minByOrNull { it.second.toInstant() }

private fun nextOf(r: Routine, place: HomePlace?, now: ZonedDateTime): ZonedDateTime? {
    if (!r.enabled || r.steps.isEmpty()) return null
    return r.starters.filterIsInstance<Starter.At>().mapNotNull { RoutineTime.next(it, now, place) }.minByOrNull { it.toInstant() }
}

private fun clockOf(at: Long): String = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(at))

/** 0 for today, 1 for yesterday, more for older. */
private fun daysAgo(at: Long, now: ZonedDateTime): Long =
    ChronoUnit.DAYS.between(java.time.Instant.ofEpochMilli(at).atZone(now.zone).toLocalDate(), now.toLocalDate())

/** "Today, 7:15", "Yesterday, 7:15" or the date. */
private fun whenLabel(context: android.content.Context, at: Long, now: ZonedDateTime): String = when (daysAgo(at, now)) {
    0L -> context.getString(R.string.today_at, clockOf(at))
    1L -> context.getString(R.string.yesterday_at, clockOf(at))
    else -> DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(at)) + ", " + clockOf(at)
}

/** "Today 23:00 · in 1 h 25 min". */
private fun nextText(context: android.content.Context, at: ZonedDateTime, now: ZonedDateTime): String {
    val time = RoutineText.clock(at.hour * 60 + at.minute)
    val day = when (ChronoUnit.DAYS.between(now.toLocalDate(), at.toLocalDate())) {
        0L -> context.getString(R.string.rt_next_today, time)
        1L -> context.getString(R.string.rt_next_tomorrow, time)
        else -> RoutineText.dayName(context, at.dayOfWeek.value) + " " + time
    }
    val mins = Duration.between(now, at).toMinutes().coerceAtLeast(1)
    val rel = when {
        mins < 60 -> context.getString(R.string.rt_in_min, mins.toInt())
        mins < 24 * 60 -> if (mins % 60 == 0L) context.getString(R.string.rt_in_h, (mins / 60).toInt()) else context.getString(R.string.rt_in_hm, (mins / 60).toInt(), (mins % 60).toInt())
        else -> context.getString(R.string.rt_in_d, (mins / (24 * 60)).toInt())
    }
    return "$day · $rel"
}

/** The short labels of what a routine does, at most three and how many more. */
private fun tags(context: android.content.Context, r: Routine): List<String> {
    val all = r.steps.mapNotNull { s ->
        when (s) {
            is Step.Lights -> if (s.mode == LightMode.OFF) R.string.rt_tag_lights_off else R.string.rt_tag_lights_on
            Step.AllOff -> R.string.rt_tag_lights_off
            is Step.Scene -> R.string.rt_tag_scene
            is Step.Plug -> R.string.rt_tag_plug
            is Step.Music, Step.MusicPause, is Step.MusicVolume -> R.string.rt_tag_music
            is Step.Media -> R.string.rt_tag_media
            is Step.Hub -> R.string.rt_tag_hub
            is Step.Notify -> R.string.rt_tag_notify
            is Step.Run -> R.string.rt_tag_run
            is Step.Wait -> null
        }
    }.distinct().map { context.getString(it) }
    return if (all.size <= 3) all else all.take(3) + context.getString(R.string.rt_tag_more, all.size - 3)
}

/** Runs and skipped starts of all routines together, newest first. */
private fun entries(context: android.content.Context, data: RoutineData): List<Entry> {
    val names = data.routines.associate { it.id to it.name }
    val runs = data.history.flatMap { (id, list) ->
        val name = names[id] ?: return@flatMap emptyList()
        list.map { r ->
            Entry(r.at, name, r.ok, if (r.ok) context.getString(R.string.rt_act_ok) else context.getString(R.string.rt_act_failed, r.failed ?: context.getString(R.string.rt_failed_short)))
        }
    }
    val skipped = data.skips.mapNotNull { s ->
        val name = names[s.id] ?: return@mapNotNull null
        Entry(
            s.at, name, null,
            when (s.reason) {
                SKIP_CONDITION -> context.getString(R.string.rt_act_skip_cond, s.detail.orEmpty())
                SKIP_RESTING -> context.getString(R.string.rt_act_skip_rest)
                SKIP_OFF -> context.getString(R.string.rt_act_skip_off)
                SKIP_LATE -> context.getString(R.string.rt_act_skip_late)
                else -> context.getString(R.string.rt_act_skip_cond, s.detail.orEmpty())
            },
        )
    }
    return (runs + skipped).sortedByDescending { it.at }
}

@Composable
private fun accent(i: Int): Pair<Color, Color> {
    val c = MaterialTheme.colorScheme
    return when (i % 3) { 0 -> c.primary to c.onPrimary; 1 -> c.tertiary to c.onTertiary; else -> c.secondary to c.onSecondary }
}

@Composable
private fun Bubble(r: Routine, index: Int, size: androidx.compose.ui.unit.Dp = 44.dp) {
    val (bg, fg) = accent(index)
    Box(Modifier.size(size).clip(RoundedCornerShape(size / 3)).background(bg), contentAlignment = Alignment.Center) {
        Icon(if (r.manual) RoutineIcon else starterIcon(r.starters.first()), null, Modifier.size(size / 2), tint = fg)
    }
}

@Composable
private fun Pill(text: String, color: Color = MaterialTheme.colorScheme.primary) {
    Text(
        text, Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.14f)).padding(horizontal = 9.dp, vertical = 3.dp),
        style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1,
    )
}

/** The whole state of the tab, shared by the phone and tablet layouts. */
private class Ui(
    val data: RoutineData,
    val now: ZonedDateTime,
    val running: String?,
    val outcome: Pair<String, Boolean?>?,
    val setEnabled: (Routine, Boolean) -> Unit,
    val run: (Routine) -> Unit,
    val open: (String) -> Unit,
)

@Composable
private fun Control(ui: Ui, r: Routine) {
    if (r.manual) {
        val running = ui.outcome?.let { it.first == r.id && it.second == null } == true
        if (r.steps.isNotEmpty()) RoundButton(PlayIcon, running, stringResource(R.string.routine_run_now), { ui.run(r) })
    } else GlassSwitch(r.enabled, { ui.setEnabled(r, it) })
}

/** The "Last: yesterday 19:40 ✓ ok" line, or "Off". */
@Composable
private fun LastLine(ui: Ui, r: Routine) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val last = ui.data.history[r.id]?.firstOrNull()
    if (!r.manual && !r.enabled) {
        Text(stringResource(R.string.rt_off), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
    } else if (last != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.rt_last, whenLabel(context, last.at, ui.now)), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
        if (last.ok) Pill("✓ " + stringResource(R.string.rt_ok), colors.primary) else Pill("✗ " + stringResource(R.string.rt_failed_short), colors.error)
    }
}

/** A routine as a card (phone): icon, name, what starts it or when it is next, the switch, what it does and the last run. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RoutineCard(ui: Ui, r: Routine, index: Int, highlighted: Boolean, next: ZonedDateTime?) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val shape = tileShape()
    val running = ui.outcome?.let { it.first == r.id && it.second == null } == true
    val outcome = ui.outcome?.takeIf { it.first == r.id }?.second
    Column(
        Modifier.anchorOnPress().fillMaxWidth().glass(shape, GlassKind.Card).clip(shape)
            .background(animatedFill(if (highlighted) colors.tertiaryContainer.copy(alpha = 0.55f) else null))
            .springClickable(onClick = { ui.open(r.id) }).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Bubble(r, index)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(r.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    when {
                        running -> stringResource(R.string.routines_running)
                        outcome == true -> stringResource(R.string.routine_done)
                        outcome == false -> stringResource(R.string.routine_incomplete)
                        next != null -> nextText(context, next, ui.now)
                        else -> RoutineText.summary(context, r)
                    },
                    style = MaterialTheme.typography.bodySmall, color = if (outcome == false) colors.error else colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Control(ui, r)
        }
        val labels = tags(context, r)
        if (labels.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { labels.forEach { Pill(it) } }
        LastLine(ui, r)
    }
}

/** The list of activity lines; [withDay] sets the day apart (tablet) instead of showing today only. */
@Composable
private fun ActivityLines(list: List<Entry>) {
    val colors = MaterialTheme.colorScheme
    if (list.isEmpty()) Text(stringResource(R.string.rt_activity_none), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        list.forEach { e ->
            Row(verticalAlignment = Alignment.Top) {
                Text(clockOf(e.at), Modifier.width(76.dp), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(e.routine) }
                        append(" · "); append(e.text)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = when (e.ok) { false -> colors.error; null -> colors.onSurfaceVariant; else -> colors.onSurface },
                )
            }
        }
    }
}

/** The routines as cards: the ones run by hand (▶ runs one) and the automatic ones (the switch turns one on or off). A tap opens it. */
@Composable
fun RoutinesTab(app: CehomeApp, padding: PaddingValues, onOpen: (String) -> Unit) {
    val context = LocalContext.current
    val store = app.routines
    val routines by store.routines.collectAsState()
    val history by store.history.collectAsState()
    val skips by store.skips.collectAsState()
    val place by store.place.collectAsState()
    val data = RoutineData(routines, history, skips, place)
    // The routine run last from its card and how it went (null while it runs).
    var result by remember { mutableStateOf<Pair<String, Boolean?>?>(null) }
    // The clock for "in 25 min" and "today" moves on every half minute.
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val now by produceState(ZonedDateTime.now(), owner) { owner.everyOnScreen(30_000) { value = ZonedDateTime.now() } }

    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    fun run(r: Routine) {
        if (result?.first == r.id && result?.second == null) return
        result = r.id to null
        app.appScope.launch {
            val ok = RoutineRunner.byHand(context, r.id)
            result = r.id to ok
            delay(4_000)
            if (result == r.id to ok) result = null
        }
    }
    fun setEnabled(r: Routine, on: Boolean) {
        store.save(r.copy(enabled = on))
        if (on && !com.ce.kit.notify.Notifications.permissionGranted(context)) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        app.appScope.launch { RoutineRunner.sync(context) }
    }
    val ui = Ui(data, now, null, result, ::setEnabled, ::run) { id -> onOpen(id) }
    val wide = LocalConfiguration.current.screenWidthDp >= WindowTokens.expandedWidth.value
    if (wide) { TellScrolled(null); RoutinesWide(ui, padding, onEdit = onOpen) } else RoutinesPhone(ui, padding)
}

@Composable
private fun RoutinesPhone(ui: Ui, padding: PaddingValues) {
    val context = LocalContext.current
    val hint = MaterialTheme.typography.bodySmall
    var filter by rememberSaveable { mutableStateOf(Filter.ALL) }
    val routines = ui.data.routines
    val next = if (filter != Filter.PLACE) nextRun(routines, ui.data.place, ui.now) else null
    val shown = routines.filter { it.matches(filter) && it.id != next?.first?.id }
    val count = routines.count { it.matches(filter) }
    val today = remember(ui.data, ui.now.toLocalDate()) { entries(context, ui.data).filter { daysAgo(it.at, ui.now) == 0L } }
    val colors = MaterialTheme.colorScheme
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    TellScrolled(list)
    LazyColumn(Modifier.centeredContent(), list, contentPadding = padding, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item(key = "filters") {
            LazyRow(contentPadding = PaddingValues(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(Filter.entries.size) { i -> SelectableChip(stringResource(Filter.entries[i].label), filter == Filter.entries[i], { filter = Filter.entries[i] }) }
            }
        }
        if (next != null) {
            item(key = "nextTitle") { CeItem { BackdropTitle(stringResource(R.string.rt_next)) } }
            item(key = "next:" + next.first.id) { CeItem { RoutineCard(ui, next.first, routines.indexOf(next.first), true, next.second) } }
        }
        // The one above is not counted again among the rest.
        if (shown.isNotEmpty() || next == null) item(key = "allTitle") { CeItem { BackdropTitle(if (next == null) stringResource(R.string.rt_all_count, shown.size) else stringResource(R.string.rt_rest_count, shown.size)) } }
        if (routines.isEmpty()) item { Text(stringResource(R.string.routines_auto_hint), Modifier.padding(horizontal = 8.dp), style = hint, color = onBackdrop(colors.onSurfaceVariant)) }
        shown.forEach { r -> item(r.id) { CeItem { RoutineCard(ui, r, routines.indexOf(r), false, nextOf(r, ui.data.place, ui.now)) } } }
        if (ui.data.place == null && routines.any(RoutineRunner::needsPlace)) item {
            Text(stringResource(R.string.home_place_in_settings), Modifier.padding(horizontal = 8.dp), style = hint, color = colors.error)
        }
        item(key = "todayTitle") { CeItem { BackdropTitle(stringResource(R.string.rt_activity_today)) } }
        item(key = "today") {
            val shape = tileShape()
            CeItem { Column(Modifier.fillMaxWidth().glass(shape, GlassKind.Card).clip(shape).padding(16.dp)) { ActivityLines(today.take(10)) } }
        }
        item(key = "note") { CeItem { Text(stringResource(R.string.routines_note), Modifier.padding(horizontal = 8.dp), style = hint, color = onBackdrop(colors.onSurfaceVariant)) } }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RoutinesWide(ui: Ui, padding: PaddingValues, onEdit: (String) -> Unit) {
    val context = LocalContext.current
    val shape = tileShape()
    val colors = MaterialTheme.colorScheme
    var filter by rememberSaveable { mutableStateOf(Filter.ALL) }
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    val routines = ui.data.routines
    val next = if (filter != Filter.PLACE) nextRun(routines, ui.data.place, ui.now) else null
    val shown = routines.filter { it.matches(filter) && it.id != next?.first?.id }
    val chosen = routines.firstOrNull { it.id == picked } ?: next?.first ?: routines.firstOrNull()
    val all = remember(ui.data, ui.now.toLocalDate()) { entries(context, ui.data) }
    Row(Modifier.fillMaxSize().padding(padding), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        // Left: the filters, the next routine and all of them.
        Column(Modifier.width(300.dp).fillMaxHeight().glass(shape, GlassKind.Card).clip(shape).verticalScroll(rememberScrollState()).padding(14.dp)) {
            Text(stringResource(R.string.tab_routines), style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Filter.entries.forEach { f -> SelectableChip(stringResource(f.label), filter == f, { filter = f }) } }
            @Composable
            fun Row(r: Routine, sub: String, highlight: Boolean) {
                val sel = chosen?.id == r.id
                androidx.compose.foundation.layout.Row(
                    Modifier.fillMaxWidth().padding(vertical = 2.dp).clip(RoundedCornerShape(CeRadius.tile))
                        .background(animatedFill(if (sel) colors.primaryContainer.copy(alpha = 0.9f) else if (highlight) colors.tertiaryContainer.copy(alpha = 0.55f) else null))
                        .springClickable(onClick = { picked = r.id }).padding(horizontal = 10.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Bubble(r, routines.indexOf(r), 36.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(r.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(sub, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (!r.manual) GlassSwitch(r.enabled, { ui.setEnabled(r, it) })
                }
            }
            @Composable
            fun sub(r: Routine): String {
                val last = ui.data.history[r.id]?.firstOrNull()
                val base = nextOf(r, ui.data.place, ui.now)?.let { nextText(context, it, ui.now) } ?: RoutineText.summary(context, r)
                return when {
                    !r.manual && !r.enabled -> RoutineText.summary(context, r) + " · " + stringResource(R.string.rt_off)
                    last != null && next?.first?.id != r.id -> base + " · " + (if (last.ok) "✓" else "✗") + " " + whenLabel(context, last.at, ui.now)
                    else -> base
                }
            }
            CeReveal(next) { next -> Column {
                Text(stringResource(R.string.rt_next).uppercase(), Modifier.padding(start = 8.dp, top = 14.dp, bottom = 4.dp), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                Row(next.first, sub(next.first), true)
            } }
            if (shown.isNotEmpty() || next == null) Text((if (next == null) stringResource(R.string.rt_all_count, shown.size) else stringResource(R.string.rt_rest_count, shown.size)).uppercase(), Modifier.padding(start = 8.dp, top = 14.dp, bottom = 4.dp), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            // All of them are here, the filter opens and closes their rows.
            routines.forEach { r -> androidx.compose.runtime.key(r.id) { CeReveal(r in shown) { Row(r, sub(r), false) } } }
        }
        // Middle: the chosen routine in three blocks.
        CeSwap(chosen, Modifier.weight(1f).fillMaxHeight(), contentKey = { it?.id }) { chosen -> if (chosen == null) com.ce.kit.ui.PaneHint(RoutineIcon, stringResource(R.string.routines_none)) else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (chosen != null) {
                val r = chosen
                val own = nextOf(r, ui.data.place, ui.now)
                val last = ui.data.history[r.id]?.firstOrNull()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Bubble(r, routines.indexOf(r), 48.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(r.name, style = MaterialTheme.typography.headlineSmall, color = onBackdrop(colors.onSurface), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val line = listOfNotNull(
                            own?.let { stringResource(R.string.rt_next_is, nextText(context, it, ui.now)) },
                            last?.let { stringResource(R.string.rt_last, whenLabel(context, it.at, ui.now)) + if (it.ok) " ✓" else " ✗" },
                        ).joinToString(" · ")
                        if (line.isNotEmpty()) Text(line, style = MaterialTheme.typography.bodySmall, color = onBackdrop(colors.onSurfaceVariant))
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (r.steps.isNotEmpty()) SoftButton(stringResource(R.string.rt_run_now), { ui.run(r) }, icon = PlayIcon)
                        SoftButton(stringResource(R.string.rt_edit), { onEdit(r.id) })
                    }
                }
                @Composable
                fun Block(title: String, tint: Color = Color.Transparent, content: @Composable () -> Unit) {
                    Column(Modifier.fillMaxWidth().glass(shape, GlassKind.Card).clip(shape).background(tint).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(title.uppercase(), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                        content()
                    }
                }
                @Composable
                fun Line(icon: ImageVector, title: String, detail: String) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(icon, null, Modifier.size(22.dp), tint = colors.primary)
                        Spacer(Modifier.width(12.dp))
                        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (detail.isNotEmpty()) Text(detail, Modifier.padding(start = 12.dp).weight(1f, fill = false), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                Block(stringResource(R.string.rt_when)) {
                    if (r.manual) Line(RoutineIcon, stringResource(R.string.rt_when_manual), "")
                    else r.starters.forEach { s -> RoutineText.starter(context, s).let { (t, d) -> Line(starterIcon(s), t, d) } }
                }
                if (r.conditions.isNotEmpty()) Block(stringResource(if (r.anyCondition) R.string.rt_only_if_any else R.string.rt_only_if)) {
                    r.conditions.forEach { c -> RoutineText.condition(context, c).let { (t, d) -> Line(conditionIcon(c), t, d) } }
                }
                if (r.steps.isNotEmpty()) Block(stringResource(R.string.rt_then), colors.tertiaryContainer.copy(alpha = 0.4f)) {
                    r.steps.forEach { s -> RoutineText.step(context, s).let { (t, d) -> Line(stepIcon(s), t, d) } }
                }
            }
        } }
        // Right: what happened today and yesterday.
        Column(Modifier.width(300.dp).fillMaxHeight().glass(shape, GlassKind.Card).clip(shape).verticalScroll(rememberScrollState()).padding(16.dp)) {
            Text(stringResource(R.string.rt_activity), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.rt_activity_sub), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            val today = all.filter { daysAgo(it.at, ui.now) == 0L }
            val yesterday = all.filter { daysAgo(it.at, ui.now) == 1L }
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.rt_today).uppercase(), Modifier.padding(bottom = 6.dp), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            ActivityLines(today)
            if (yesterday.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Text(stringResource(R.string.rt_yesterday).uppercase(), Modifier.padding(bottom = 6.dp), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                ActivityLines(yesterday)
            }
        }
    }
}

/** The name of a new routine; [onCreated] receives its id, to open it. It starts run by hand and with no steps. */
@Composable
fun NewRoutineDialog(app: CehomeApp, onDismiss: () -> Unit, onCreated: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    GlassDialog(
        visible = true,
        title = stringResource(R.string.routine_new),
        message = "",
        confirmLabel = stringResource(R.string.add),
        onConfirm = {
            val routine = Routine("r" + System.currentTimeMillis(), name.trim())
            app.routines.save(routine)
            onCreated(routine.id)
        },
        onDismiss = onDismiss,
        confirmEnabled = name.isNotBlank(),
    ) {
        GlassTextField(name, { name = it }, placeholder = stringResource(R.string.routine_name_hint), singleLine = true)
    }
}
