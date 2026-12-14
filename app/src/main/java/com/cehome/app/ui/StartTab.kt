package com.cehome.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ce.kit.ui.AccentButton
import com.ce.kit.ui.SectionTitle
import com.ce.kit.ui.glass.GlassKind
import com.ce.kit.ui.glass.glass
import com.ce.kit.ui.glass.onBackdrop
import com.ce.kit.ui.settings.IconBubble
import com.ce.kit.ui.settings.SettingsCard
import com.ce.kit.ui.springClickable
import com.ce.kit.ui.theme.LocalSkin
import com.ce.kit.ui.update.UpdateBanner
import com.cehome.app.CehomeApp
import com.cehome.app.R
import com.cehome.app.home.HomeState
import com.cehome.app.home.Problem
import com.cehome.app.routines.RoutineRunner
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** "Inicio": how many lights are on, the favourites and the routines that can be run with a tap. */
@Composable
fun StartTab(app: CehomeApp, state: HomeState, padding: PaddingValues, onDevices: () -> Unit, onSettings: () -> Unit) {
    val home = app.home
    val open = LocalDetail.current
    val settings by app.settings.state.collectAsState()
    val routines by app.routines.routines.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // The routine just tapped: null while it runs, then whether every step worked.
    var ran by remember { mutableStateOf<Pair<String, Boolean?>?>(null) }
    val all = state.devices()
    val chosen = settings.favorites.mapNotNull { key -> all.firstOrNull { it.stable == key } }.distinctBy { it.key }
    // Until a favourite is chosen, the rooms stand in for them.
    val shown = chosen.ifEmpty { state.rooms.map { device(it) } }

    LazyVerticalGrid(
        DeviceColumns,
        Modifier.fillMaxSize(),
        contentPadding = padding,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "update", span = { GridItemSpan(maxLineSpan) }) { UpdateBanner() }
        state.problem?.let { problem -> item(key = "problem", span = { GridItemSpan(maxLineSpan) }) { ProblemCard(problem, onSettings, home::refresh) } }
        if (state.rooms.isNotEmpty()) item(key = "panel", span = { GridItemSpan(maxLineSpan) }) {
            val on = state.rooms.sumOf { room -> room.lights.count { it.on && it.reachable && !it.plug } }
            Panel(
                stringResource(R.string.lights_panel),
                if (on == 0) stringResource(R.string.room_all_off) else pluralStringResource(R.plurals.room_lights_on, on, on),
                on > 0,
                onDevices,
            )
        }
        item(key = "favTitle", span = { GridItemSpan(maxLineSpan) }) { SectionTitle(stringResource(R.string.favorites)) }
        items(shown, key = { "f:" + it.key }) { d ->
            DeviceCard(d, { toggle(home, state, d.key) }, { open.value = d.key }, showRoom = true, onFavorite = { app.settings.toggleFavorite(d.stable) })
        }
        if (chosen.isEmpty() && state.rooms.isNotEmpty()) item(key = "favHint", span = { GridItemSpan(maxLineSpan) }) {
            Text(stringResource(R.string.favorites_hint), Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.bodySmall, color = onBackdrop(MaterialTheme.colorScheme.onSurfaceVariant))
        }
        val runnable = routines.filter { it.actions.isNotEmpty() }
        if (runnable.isNotEmpty()) item(key = "routTitle", span = { GridItemSpan(maxLineSpan) }) { SectionTitle(stringResource(R.string.tab_routines)) }
        items(runnable, key = { "rt:" + it.id }) { routine ->
            val status = ran?.takeIf { it.first == routine.id }
            RoutineTile(
                routineName(routine),
                stringResource(
                    when {
                        status == null -> R.string.routine_run_now
                        status.second == null -> R.string.routines_running
                        status.second == true -> R.string.routine_done
                        else -> R.string.routine_incomplete
                    },
                ),
                selected = status != null,
            ) {
                ran = routine.id to null
                scope.launch {
                    ran = routine.id to RoutineRunner.run(context, routine.id, waitForHome = false)
                    delay(3_000)
                    ran = null
                }
            }
        }
    }
}

@Composable
private fun Panel(title: String, status: String, lit: Boolean, onClick: () -> Unit) {
    val shape = LocalSkin.current.shape(RoundedCornerShape(32.dp))
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().glass(shape, GlassKind.Card).clip(shape).springClickable(onClick = onClick).padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBubble(44.dp, background = if (lit) colors.primaryContainer else colors.surfaceVariant.copy(alpha = 0.6f)) {
            Icon(LightIcon, null, Modifier.size(24.dp), tint = if (lit) colors.primary else colors.onSurfaceVariant)
        }
        Spacer(Modifier.width(14.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(status, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
    }
}

/** A routine as a card (the same size as a device's): name and what a tap does, with its round icon. */
@Composable
fun RoutineTile(name: String, hint: String, selected: Boolean = false, onClick: () -> Unit) {
    val shape = LocalSkin.current.shape(RoundedCornerShape(32.dp))
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().height(100.dp).glass(shape, GlassKind.Card).clip(shape).springClickable(onClick = onClick).padding(start = 18.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(hint, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        IconBubble(48.dp, background = if (selected) colors.primaryContainer else colors.surfaceVariant.copy(alpha = 0.6f)) {
            Icon(RoutineIcon, null, Modifier.size(24.dp), tint = if (selected) colors.primary else colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun ProblemCard(problem: Problem, onSettings: () -> Unit, onRetry: () -> Unit) {
    SettingsCard {
        Text(
            stringResource(if (problem == Problem.NOT_SET_UP) R.string.problem_not_set_up_title else R.string.problem_unreachable_title),
            style = MaterialTheme.typography.titleSmall,
        )
        Text(
            stringResource(if (problem == Problem.NOT_SET_UP) R.string.problem_not_set_up_body else R.string.problem_unreachable_body),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (problem == Problem.NOT_SET_UP) AccentButton(stringResource(R.string.connect), onSettings)
        else AccentButton(stringResource(R.string.retry), onRetry)
    }
}
