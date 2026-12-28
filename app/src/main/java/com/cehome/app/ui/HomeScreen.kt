package com.cehome.app.ui

import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.AnimatedVisibility
import com.ce.kit.ui.LinkIcon
import androidx.compose.foundation.background
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.vector.ImageVector
import com.ce.kit.ui.GlassDrawerSheet
import com.ce.kit.ui.glass.glass
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import com.ce.kit.ui.glass.GlassBackground
import com.ce.kit.ui.glass.GlassIconButton
import com.ce.kit.ui.glass.PillTab
import com.ce.kit.ui.glass.SlidingPill
import com.ce.kit.ui.glass.glassSpring
import com.cehome.app.CehomeApp
import com.cehome.app.R
import com.cehome.app.home.Source
import com.cehome.app.hub.HubLink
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

/** Whether the tab has something under the header, which then blurs it: each tab says it with [TellScrolled]. */
val LocalScrolled = androidx.compose.runtime.staticCompositionLocalOf<MutableState<Boolean>?> { null }

/** Tells the header about the list of a tab; null for a tab whose lists end lower, under something that stays. */
@Composable
fun TellScrolled(state: androidx.compose.foundation.gestures.ScrollableState?) {
    val told = LocalScrolled.current ?: return
    LaunchedEffect(state) { if (state == null) told.value = false else androidx.compose.runtime.snapshotFlow { state.canScrollBackward }.collect { told.value = it } }
}

/** Space the floating bar takes over the content (the content scrolls under it). */
val BottomBarSpace = 112.dp

/** Cehome's main screen, laid out as SmartThings: the home's name on top and a floating bar with named tabs below. */
@Composable
fun HomeScreen(app: CehomeApp, onSettings: () -> Unit, onConnections: () -> Unit) {
    val home = app.home
    val house by home.state.collectAsState()
    val hubNow by app.hub.state.collectAsState()
    val state = house.withHub(hubNow)
    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
    // The routine whose steps are shown in "Rutinas" (here because "+", up in the header, opens the new one).
    var openRoutine by rememberSaveable { mutableStateOf<String?>(null) }
    // The shelf of films, from the menu: it is not one of the tabs of the house.
    var films by rememberSaveable { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(home) { home.failures.collect { failed = true } }
    LaunchedEffect(failed) { if (failed) { delay(3_000); failed = false } }

    val sheet = remember { mutableStateOf<(@Composable () -> Unit)?>(null) }
    val detail = rememberSaveable { mutableStateOf<String?>(null) }
    // On a wide screen a device opens in a panel beside the rooms, on the side chosen in Settings → Appearance (César, 2026-12-18).
    val looks by app.settings.state.collectAsState()
    val wide = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= com.ce.kit.ui.WindowTokens.expandedWidth.value
    val motion = com.ce.kit.ui.LocalMotion.current
    // The rooms make room for the panel with the same spring that brings it in, so both move as one.
    val panelSpace by androidx.compose.animation.core.animateDpAsState(
        if (wide && detail.value != null && looks.detailLook != DetailLook.FLOATING.ordinal) DetailPanelWidth else 0.dp,
        if (detail.value != null) motion.enter() else motion.exit(),
        label = "panelSpace",
    )
    val haze = dev.chrisbanes.haze.rememberHazeState()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    androidx.compose.runtime.CompositionLocalProvider(LocalSheet provides sheet, LocalDetail provides detail, com.ce.kit.ui.glass.LocalHazeState provides haze) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            // The menu opens only with its ☰ button, never with a swipe (César, 2026-12-18, the same in every Ce app); a swipe still closes it.
            gesturesEnabled = drawerState.isOpen,
            drawerContent = {
                GlassDrawerSheet({ scope.launch { drawerState.close() } }) {
                    com.ce.kit.ui.DrawerSettingsButton(stringResource(R.string.settings)) { scope.launch { drawerState.close() }; onSettings() }
                    val revealed = drawerState.targetValue == DrawerValue.Open
                    val places = listOf(
                        Triple(Tab.HOME, Icons.Filled.Home, R.string.tab_home),
                        Triple(Tab.DEVICES, DevicesIcon, R.string.tab_devices),
                        Triple(Tab.MUSIC, MusicIcon, R.string.tab_music),
                        Triple(Tab.ROUTINES, RoutineIcon, R.string.tab_routines),
                    )
                    places.forEachIndexed { i, (place, icon, text) ->
                        MenuRow(icon, stringResource(text), tab == place, revealed, (i + 1) * 22) { tab = place; scope.launch { drawerState.close() } }
                    }
                    MenuRow(FilmIcon, stringResource(R.string.tab_films), films, revealed, 5 * 22) { films = true; scope.launch { drawerState.close() } }
                    MenuRow(LinkIcon, stringResource(R.string.connections), false, revealed, 6 * 22) { scope.launch { drawerState.close() }; onConnections() }
                }
            },
            scrimColor = MaterialTheme.colorScheme.scrim.copy(alpha = 0.3f),
        ) {
        Box(Modifier.fillMaxSize()) {
            // As in Cenotes: the background and the content are what the floating glass blurs (siblings, never ancestors).
            GlassBackground(Modifier.hazeSource(haze, zIndex = com.ce.kit.ui.glass.GlassLayers.BACKGROUND)) {}
            val scrolled = remember { mutableStateOf(false) }
            Box(
                Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                    .padding(start = if (looks.detailOnLeft) panelSpace else 0.dp, end = if (looks.detailOnLeft) 0.dp else panelSpace),
            ) {
                com.ce.kit.ui.CeUnderHeader(scrolled.value, hazeState = haze, header = {
                    // As in Cenotes and Cemail: the menu on the left, the title in the middle, what the screen adds on the right.
                    com.ce.kit.ui.CeHeader(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        start = { GlassIconButton(Icons.Filled.Menu, stringResource(R.string.menu_open), { scope.launch { drawerState.open() } }, hazeState = haze) },
                        title = {
                            val where = when {
                                failed -> stringResource(R.string.command_failed)
                                tab == Tab.MUSIC -> null
                                state.loading -> stringResource(R.string.loading)
                                state.lightsFrom == Source.HUE -> stringResource(R.string.source_hue)
                                state.lightsFrom == Source.CLOUD -> stringResource(R.string.source_cloud)
                                state.lightsFrom == Source.GOOGLE -> stringResource(R.string.source_google)
                                else -> null
                            }
                            com.ce.kit.ui.CeHeaderTitle(
                                stringResource(when (tab) { Tab.MUSIC -> R.string.tab_music; Tab.DEVICES -> R.string.tab_devices; Tab.ROUTINES -> R.string.tab_routines; else -> R.string.home_title }),
                                subtitle = where,
                                subtitleColor = if (failed) MaterialTheme.colorScheme.error else androidx.compose.ui.graphics.Color.Unspecified,
                            )
                        },
                        end = {
                            AnimatedVisibility(tab == Tab.ROUTINES, enter = fadeIn(motion.enter()) + scaleIn(motion.enter(), 0.6f), exit = fadeOut(motion.exit()) + scaleOut(motion.exit(), 0.6f)) {
                                GlassIconButton(Icons.Filled.Add, stringResource(R.string.routine_new), {
                                    sheet.value = { NewRoutineDialog(app, onDismiss = { sheet.value = null }) { id -> openRoutine = id; sheet.value = null } }
                                }, hazeState = haze)
                            }
                        },
                    )
                }) { top ->
                    val padding = PaddingValues(start = 12.dp, end = 12.dp, top = top + 8.dp, bottom = BottomBarSpace)
                    // Pull down on Home or Devices to read the house again (there is no refresh button).
                    var refreshing by remember { mutableStateOf(false) }
                    val pull = androidx.compose.material3.pulltorefresh.rememberPullToRefreshState()
                    androidx.compose.material3.pulltorefresh.PullToRefreshBox(
                        isRefreshing = refreshing,
                        onRefresh = { scope.launch { refreshing = true; home.refresh(); delay(1_200); refreshing = false } },
                        modifier = Modifier.fillMaxSize(),
                        state = pull,
                        // It comes out from under the header, not from behind the clock.
                        indicator = { androidx.compose.material3.pulltorefresh.PullToRefreshDefaults.Indicator(pull, refreshing, Modifier.align(Alignment.TopCenter).padding(top = top)) },
                    ) {
                        androidx.compose.runtime.CompositionLocalProvider(LocalScrolled provides scrolled) {
                            AnimatedContent(tab, Modifier.fillMaxSize(), transitionSpec = { fadeIn(glassSpring()) togetherWith fadeOut(glassSpring()) }, label = "tab") { shown ->
                                when (shown) {
                                    Tab.HOME -> StartTab(app, state, padding, onDevices = { tab = Tab.DEVICES }, onMusic = { tab = Tab.MUSIC }, onSettings = onConnections)
                                    Tab.DEVICES -> DevicesTab(app, state, padding, onMusic = { tab = Tab.MUSIC }, onSettings = onConnections)
                                    Tab.MUSIC -> MusicTab(app, padding, onConnections)
                                    Tab.ROUTINES -> RoutinesTab(app, padding) { openRoutine = it }
                                }
                            }
                        }
                    }
                }
                SlidingPill(
                    items = Tab.entries.toList(), selected = tab, onSelect = { tab = it },
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp),
                    height = 66.dp, highlightHeight = 56.dp,
                ) { item, state, track ->
                    val icon = when (item) { Tab.HOME -> Icons.Filled.Home; Tab.DEVICES -> DevicesIcon; Tab.MUSIC -> MusicIcon; Tab.ROUTINES -> RoutineIcon }
                    val label = when (item) { Tab.HOME -> R.string.tab_home; Tab.DEVICES -> R.string.tab_devices; Tab.MUSIC -> R.string.tab_music; Tab.ROUTINES -> R.string.tab_routines }
                    PillTab(icon, stringResource(label), if (state.dragging) state.hovered else state.selected, { tab = item }, showBackground = false, modifier = track)
                }
            }
            val hub by app.hub.state.collectAsState()
            // The Hub's card from Google Home opens the Hub's own screen at home; away, the usual one (power and volume).
            // Once there it stays there: coming back to Cehome must not wait for Google Home to know which card it was.
            val media = state.media.firstOrNull { "m:" + it.id == detail.value }
            val isHub = media != null && media.name == hub.name && hub.link == HubLink.CONNECTED
            LaunchedEffect(isHub) { if (isHub) detail.value = HUB_KEY }
            DetailFrame(wide, looks.detailOnLeft, DetailLook.entries[looks.detailLook], if (isHub) HUB_KEY else detail.value, { detail.value = null }) { key ->
                if (key == HUB_KEY) HubScreen(app) { detail.value = null }
                else DetailScreen(app, key, { detail.value = null }, null)
            }
            com.ce.kit.ui.CeOverlay(openRoutine, Modifier.fillMaxSize()) { id -> RoutineEditor(app, id, onBack = { openRoutine = null }, onOpen = { openRoutine = it }) }
            com.ce.kit.ui.CeOverlay(Unit.takeIf { films }, Modifier.fillMaxSize()) { FilmsScreen(app, wide, looks, onBack = { films = false }, onConnections = onConnections) }
            com.ce.kit.ui.CeLeaving(sheet.value) { it() }
        }
        }
    }
}



/** One row of the side menu: the kit's [com.ce.kit.ui.DrawerRow], popping in one after another when the menu opens. */
@Composable
private fun MenuRow(icon: ImageVector, text: String, selected: Boolean, revealed: Boolean, delayMillis: Int, onClick: () -> Unit) =
    com.ce.kit.ui.DrawerRow(icon, text, selected, onClick, revealed = revealed, delayMillis = delayMillis)
