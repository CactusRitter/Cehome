package com.cehome.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ce.kit.ui.glass.GlassBackground
import com.ce.kit.ui.glass.GlassPill
import com.ce.kit.ui.glass.PillIcon
import com.ce.kit.ui.glass.glassSpring
import com.ce.kit.ui.glass.onBackdrop
import com.cehome.app.CehomeApp
import com.cehome.app.R
import com.cehome.app.home.Source
import kotlinx.coroutines.delay
import dev.chrisbanes.haze.hazeSource

enum class Tab { HOUSE, MUSIC, ROUTINES }

/**
 * Where the tabs open their sheets: drawn last, above the floating bars. A tab sets the content (which reads the
 * latest state by itself) and clears it with null when the sheet is gone.
 */
val LocalSheet = androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.runtime.MutableState<(@Composable () -> Unit)?>> { error("no sheet host") }

/** Space the floating bars take over the content (the content scrolls under them). */
val TopBarSpace = 76.dp
val BottomBarSpace = 96.dp

/** Cehome's main screen: the house, the music and the routines, with a glass bar on top and a floating one below. */
@Composable
fun HomeScreen(app: CehomeApp, onSettings: () -> Unit) {
    val home = app.home
    val state by home.state.collectAsState()
    var tab by rememberSaveable { mutableStateOf(Tab.HOUSE) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(home) { home.failures.collect { failed = true } }
    LaunchedEffect(failed) { if (failed) { delay(3_000); failed = false } }

    val sheet = remember { mutableStateOf<(@Composable () -> Unit)?>(null) }
    val haze = dev.chrisbanes.haze.rememberHazeState()
    androidx.compose.runtime.CompositionLocalProvider(LocalSheet provides sheet, com.ce.kit.ui.glass.LocalHazeState provides haze) {
    Box(Modifier.fillMaxSize()) {
        // As in Cenotes: the background and the content are what the floating glass blurs (siblings, never ancestors).
        GlassBackground(Modifier.hazeSource(haze, zIndex = com.ce.kit.ui.glass.GlassLayers.BACKGROUND)) {}
        val padding = PaddingValues(start = 12.dp, end = 12.dp, top = TopBarSpace, bottom = BottomBarSpace)
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            AnimatedContent(tab, Modifier.fillMaxSize().hazeSource(haze, zIndex = com.ce.kit.ui.glass.GlassLayers.CONTENT), transitionSpec = { fadeIn(glassSpring()) togetherWith fadeOut(glassSpring()) }, label = "tab") { shown ->
                when (shown) {
                    Tab.HOUSE -> HouseTab(home, state, padding, onSettings)
                    Tab.MUSIC -> MusicTab(app, padding)
                    Tab.ROUTINES -> RoutinesTab(app, padding)
                }
            }
            GlassPill(Modifier.padding(horizontal = 12.dp, vertical = 8.dp).fillMaxWidth().align(Alignment.TopCenter)) {
                Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                    Text(
                        stringResource(when (tab) { Tab.HOUSE -> R.string.tab_house; Tab.MUSIC -> R.string.tab_music; Tab.ROUTINES -> R.string.tab_routines }),
                        style = MaterialTheme.typography.titleMedium,
                        color = onBackdrop(MaterialTheme.colorScheme.onSurface),
                    )
                    val where = when {
                        failed -> stringResource(R.string.command_failed)
                        tab != Tab.HOUSE -> null
                        state.loading -> stringResource(R.string.loading)
                        state.lightsFrom == Source.HUE -> stringResource(R.string.source_hue)
                        state.lightsFrom == Source.GOOGLE -> stringResource(R.string.source_google)
                        else -> null
                    }
                    if (where != null) Text(
                        where,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (failed) MaterialTheme.colorScheme.error else onBackdrop(MaterialTheme.colorScheme.onSurfaceVariant),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (tab == Tab.HOUSE) PillIcon(Icons.Filled.Refresh, stringResource(R.string.refresh), home::refresh)
                PillIcon(Icons.Filled.Settings, stringResource(R.string.settings), onSettings)
            }
            // The floating tab bar (as SmartThings' new pill-shaped bar).
            GlassPill(Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp)) {
                PillIcon(Icons.Filled.Home, stringResource(R.string.tab_house), { tab = Tab.HOUSE }, selected = tab == Tab.HOUSE, width = 72.dp)
                PillIcon(MusicIcon, stringResource(R.string.tab_music), { tab = Tab.MUSIC }, selected = tab == Tab.MUSIC, width = 72.dp)
                PillIcon(RoutineIcon, stringResource(R.string.tab_routines), { tab = Tab.ROUTINES }, selected = tab == Tab.ROUTINES, width = 72.dp)
            }
        }
        sheet.value?.invoke()
    }
    }
}
