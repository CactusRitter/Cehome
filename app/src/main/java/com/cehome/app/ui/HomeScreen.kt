package com.cehome.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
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
import com.ce.kit.ui.glass.GlassIconButton
import com.ce.kit.ui.glass.GlassPill
import com.ce.kit.ui.glass.PillTab
import com.ce.kit.ui.glass.glassSpring
import com.ce.kit.ui.glass.onBackdrop
import com.cehome.app.CehomeApp
import com.cehome.app.R
import com.cehome.app.home.Source
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.delay

enum class Tab { HOME, DEVICES, MUSIC, ROUTINES }

/**
 * Where the tabs open their sheets: drawn last, above the floating bars. A tab sets the content (which reads the
 * latest state by itself) and clears it with null when the sheet is gone.
 */
val LocalSheet = androidx.compose.runtime.staticCompositionLocalOf<MutableState<(@Composable () -> Unit)?>> { error("no sheet host") }

/** The key of the device whose own screen is open ([DetailScreen]); null for none. */
val LocalDetail = androidx.compose.runtime.staticCompositionLocalOf<MutableState<String?>> { error("no detail host") }

/** Space the floating bar takes over the content (the content scrolls under it). */
val BottomBarSpace = 112.dp

/** Cehome's main screen, laid out as SmartThings: the home's name on top and a floating bar with named tabs below. */
@Composable
fun HomeScreen(app: CehomeApp, onSettings: () -> Unit) {
    val home = app.home
    val state by home.state.collectAsState()
    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
    // The routine whose steps are shown in "Rutinas" (here because "+", up in the header, opens the new one).
    var openRoutine by rememberSaveable { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(home) { home.failures.collect { failed = true } }
    LaunchedEffect(failed) { if (failed) { delay(3_000); failed = false } }

    val sheet = remember { mutableStateOf<(@Composable () -> Unit)?>(null) }
    val detail = rememberSaveable { mutableStateOf<String?>(null) }
    val haze = dev.chrisbanes.haze.rememberHazeState()
    androidx.compose.runtime.CompositionLocalProvider(LocalSheet provides sheet, LocalDetail provides detail, com.ce.kit.ui.glass.LocalHazeState provides haze) {
        Box(Modifier.fillMaxSize()) {
            // As in Cenotes: the background and the content are what the floating glass blurs (siblings, never ancestors).
            GlassBackground(Modifier.hazeSource(haze, zIndex = com.ce.kit.ui.glass.GlassLayers.BACKGROUND)) {}
            val padding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = BottomBarSpace)
            Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                Column(Modifier.fillMaxSize()) {
                    Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 20.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(if (tab == Tab.MUSIC) R.string.tab_music else R.string.home_title),
                                style = MaterialTheme.typography.headlineSmall,
                                color = onBackdrop(MaterialTheme.colorScheme.onSurface),
                            )
                            val where = when {
                                failed -> stringResource(R.string.command_failed)
                                tab == Tab.MUSIC -> null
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
                        if (tab == Tab.HOME || tab == Tab.DEVICES) GlassIconButton(Icons.Filled.Refresh, stringResource(R.string.refresh), home::refresh)
                        if (tab == Tab.ROUTINES) GlassIconButton(Icons.Filled.Add, stringResource(R.string.routine_new), {
                            sheet.value = { NewRoutineDialog(app, onDismiss = { sheet.value = null }) { id -> openRoutine = id; sheet.value = null } }
                        })
                    }
                    AnimatedContent(tab, Modifier.weight(1f).hazeSource(haze, zIndex = com.ce.kit.ui.glass.GlassLayers.CONTENT), transitionSpec = { fadeIn(glassSpring()) togetherWith fadeOut(glassSpring()) }, label = "tab") { shown ->
                        when (shown) {
                            Tab.HOME -> StartTab(app, state, padding, onDevices = { tab = Tab.DEVICES }, onSettings = onSettings)
                            Tab.DEVICES -> DevicesTab(home, state, padding, app.settings::toggleFavorite)
                            Tab.MUSIC -> MusicTab(app, padding)
                            Tab.ROUTINES -> RoutinesTab(app, padding, openRoutine) { openRoutine = it }
                        }
                    }
                }
                GlassPill(Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp), height = 66.dp) {
                    PillTab(Icons.Filled.Home, stringResource(R.string.tab_home), tab == Tab.HOME, { tab = Tab.HOME })
                    PillTab(DevicesIcon, stringResource(R.string.tab_devices), tab == Tab.DEVICES, { tab = Tab.DEVICES })
                    PillTab(MusicIcon, stringResource(R.string.tab_music), tab == Tab.MUSIC, { tab = Tab.MUSIC })
                    PillTab(RoutineIcon, stringResource(R.string.tab_routines), tab == Tab.ROUTINES, { tab = Tab.ROUTINES })
                    PillTab(Icons.Filled.Menu, stringResource(R.string.tab_menu), false, onSettings)
                }
            }
            detail.value?.let { key -> DetailScreen(app, key) { detail.value = null } }
            sheet.value?.invoke()
        }
    }
}
