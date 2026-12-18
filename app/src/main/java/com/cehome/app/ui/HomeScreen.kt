package com.cehome.app.ui

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import com.ce.kit.ui.GlassDrawerSheet
import com.ce.kit.ui.glass.GlassKind
import com.ce.kit.ui.glass.glass
import com.ce.kit.ui.glass.popIn
import com.ce.kit.ui.glass.pressScale
import kotlinx.coroutines.launch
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
import androidx.compose.material.icons.filled.Settings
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
        if (wide && detail.value != null) DetailPanelWidth else 0.dp,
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
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        Box(
                            Modifier.pressScale(0.85f).size(44.dp).clip(CircleShape)
                                .clickable(role = Role.Button, onClickLabel = stringResource(R.string.settings)) { scope.launch { drawerState.close() }; onSettings() },
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Filled.Settings, stringResource(R.string.settings), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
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
                    MenuRow(LinkIcon, stringResource(R.string.connections), false, revealed, 5 * 22) { scope.launch { drawerState.close() }; onConnections() }
                }
            },
            scrimColor = MaterialTheme.colorScheme.scrim.copy(alpha = 0.3f),
        ) {
        Box(Modifier.fillMaxSize()) {
            // As in Cenotes: the background and the content are what the floating glass blurs (siblings, never ancestors).
            GlassBackground(Modifier.hazeSource(haze, zIndex = com.ce.kit.ui.glass.GlassLayers.BACKGROUND)) {}
            val padding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = BottomBarSpace)
            Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(start = if (looks.detailOnLeft) panelSpace else 0.dp, end = if (looks.detailOnLeft) 0.dp else panelSpace)) {
                Column(Modifier.fillMaxSize()) {
                    // As in Cenotes and Cemail: the menu on the left, the title in the middle, what the screen adds on the right.
                    Box(Modifier.fillMaxWidth().height(72.dp).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                        GlassIconButton(Icons.Filled.Menu, stringResource(R.string.menu_open), { scope.launch { drawerState.open() } }, Modifier.align(Alignment.CenterStart), hazeState = haze)
                        Column(Modifier.padding(horizontal = 64.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                stringResource(when (tab) { Tab.MUSIC -> R.string.tab_music; Tab.DEVICES -> R.string.tab_devices; Tab.ROUTINES -> R.string.tab_routines; else -> R.string.home_title }),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = onBackdrop(MaterialTheme.colorScheme.onSurface),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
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
                        if (tab == Tab.ROUTINES) GlassIconButton(Icons.Filled.Add, stringResource(R.string.routine_new), {
                            sheet.value = { NewRoutineDialog(app, onDismiss = { sheet.value = null }) { id -> openRoutine = id; sheet.value = null } }
                        }, Modifier.align(Alignment.CenterEnd), hazeState = haze)
                    }
                    // Pull down on Home or Devices to read the house again (there is no refresh button).
                    var refreshing by remember { mutableStateOf(false) }
                    androidx.compose.material3.pulltorefresh.PullToRefreshBox(
                        isRefreshing = refreshing,
                        onRefresh = { scope.launch { refreshing = true; home.refresh(); delay(1_200); refreshing = false } },
                        modifier = Modifier.weight(1f),
                    ) {
                    AnimatedContent(tab, Modifier.fillMaxSize().hazeSource(haze, zIndex = com.ce.kit.ui.glass.GlassLayers.CONTENT), transitionSpec = { fadeIn(glassSpring()) togetherWith fadeOut(glassSpring()) }, label = "tab") { shown ->
                        when (shown) {
                            Tab.HOME -> StartTab(app, state, padding, onDevices = { tab = Tab.DEVICES }, onMusic = { tab = Tab.MUSIC }, onSettings = onConnections)
                            Tab.DEVICES -> DevicesTab(home, state, padding)
                            Tab.MUSIC -> MusicTab(app, padding, onConnections)
                            Tab.ROUTINES -> RoutinesTab(app, padding) { openRoutine = it }
                        }
                    }
                    }
                }
                GlassPill(Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp), height = 66.dp) {
                    PillTab(Icons.Filled.Home, stringResource(R.string.tab_home), tab == Tab.HOME, { tab = Tab.HOME })
                    PillTab(DevicesIcon, stringResource(R.string.tab_devices), tab == Tab.DEVICES, { tab = Tab.DEVICES })
                    PillTab(MusicIcon, stringResource(R.string.tab_music), tab == Tab.MUSIC, { tab = Tab.MUSIC })
                    PillTab(RoutineIcon, stringResource(R.string.tab_routines), tab == Tab.ROUTINES, { tab = Tab.ROUTINES })
                }
            }
            val hub by app.hub.state.collectAsState()
            DetailFrame(wide, looks.detailOnLeft, detail.value) { key ->
                // The Hub's card from Google Home opens the Hub's own screen at home; away, the usual one (power and volume).
                // Once there it stays there: coming back to Cehome must not wait for Google Home to know which card it was.
                val media = state.media.firstOrNull { "m:" + it.id == key }
                val isHub = media != null && media.name == hub.name && hub.link == HubLink.CONNECTED
                LaunchedEffect(isHub) { if (isHub) detail.value = HUB_KEY }
                if (key == HUB_KEY || isHub) HubScreen(app) { detail.value = null }
                else DetailScreen(app, key) { detail.value = null }
            }
            openRoutine?.let { id -> RoutineEditor(app, id, onBack = { openRoutine = null }, onOpen = { openRoutine = it }) }
            sheet.value?.invoke()
        }
        }
    }
}

/** One row of the side menu (as in Cenotes): a glass pill, raised and with its icon in the accent colour when it is the one on screen. */
@Composable
private fun MenuRow(icon: ImageVector, text: String, selected: Boolean, revealed: Boolean, delayMillis: Int, onClick: () -> Unit) {
    Row(
        Modifier
            .popIn(revealed, delayMillis = delayMillis, initialScale = 0.8f)
            .pressScale(0.96f)
            .fillMaxWidth()
            .glass(RoundedCornerShape(50), if (selected) GlassKind.Pinned else GlassKind.Card)
            .selectable(selected = selected, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, null, tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Width of the device panel beside the rooms on a wide screen. */
private val DetailPanelWidth = 440.dp

/**
 * Where the open device [key] goes: on a phone the whole screen; on a wide screen a panel beside the rooms, on the left
 * or the right ([onLeft], Settings → Appearance). The panel slides in from its own edge and back out with the kit's
 * enter/exit springs ([com.ce.kit.ui.LocalMotion], a plain fade with reduced motion); while it leaves it keeps showing
 * the device it had.
 */
@Composable
private fun DetailFrame(wide: Boolean, onLeft: Boolean, key: String?, content: @Composable (String) -> Unit) {
    if (!wide) { key?.let { content(it) }; return }
    val motion = com.ce.kit.ui.LocalMotion.current
    var shown by remember { mutableStateOf(key) }
    if (key != null) shown = key
    Box(Modifier.fillMaxSize()) {
        val from = { width: Int -> if (onLeft) -width else width }
        androidx.compose.animation.AnimatedVisibility(
            visible = key != null,
            modifier = Modifier.align(if (onLeft) Alignment.CenterStart else Alignment.CenterEnd),
            enter = if (motion.reduced) fadeIn(motion.fade()) else fadeIn(motion.enter()) + androidx.compose.animation.slideInHorizontally(motion.enter(), from),
            exit = if (motion.reduced) fadeOut(motion.fade()) else fadeOut(motion.exit()) + androidx.compose.animation.slideOutHorizontally(motion.exit(), from),
        ) {
            Box(
                Modifier.fillMaxHeight().width(DetailPanelWidth).padding(8.dp)
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(32.dp)),
            ) { shown?.let { content(it) } }
        }
    }
}
