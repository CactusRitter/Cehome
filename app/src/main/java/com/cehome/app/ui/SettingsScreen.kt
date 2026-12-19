package com.cehome.app.ui

import com.ce.kit.ui.settings.orderedSettingsRows
import com.ce.kit.ui.DownloadIcon
import com.ce.kit.ui.PaletteIcon
import com.ce.kit.ui.LinkIcon
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment
import androidx.compose.runtime.collectAsState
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
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ce.kit.ui.glass.GlassBackground
import com.ce.kit.ui.glass.GlassPill
import com.ce.kit.ui.glass.PillIcon
import com.ce.kit.ui.glass.glassSpring
import com.ce.kit.ui.glass.onBackdrop
import com.ce.kit.ui.glass.softBounceSpring
import com.ce.kit.ui.settings.BigRow
import com.ce.kit.ui.settings.CeAppearanceActions
import com.ce.kit.ui.settings.IconBubble
import com.ce.kit.ui.theme.Accent
import com.ce.kit.ui.theme.Skin
import com.ce.kit.ui.theme.ThemeMode
import com.ce.kit.ui.theme.ThemeStyle
import com.ce.kit.ui.PlaceIcon
import com.ce.kit.ui.BackupIcon
import com.ce.kit.ui.settings.BackupController
import com.ce.kit.ui.settings.BackupDialogs
import com.ce.kit.ui.settings.BackupOps
import com.ce.kit.ui.settings.BackupPage
import com.ce.kit.ui.settings.BackupSection
import com.ce.kit.ui.settings.BackupTexts
import com.ce.kit.ui.settings.rememberBackupController
import com.cehome.app.data.Backup
import com.cehome.app.BuildConfig
import com.cehome.app.R
import com.cehome.app.data.AppSettings
import com.cehome.app.data.SettingsRepository
import com.cehome.app.home.HomeRepository
import com.ce.kit.ui.settings.AppearancePage as KitAppearancePage

/** The screens of Settings, as in Cenotes: a short tree (main → section) walked with the Back button. */
private object SettingsRoute {
    const val MAIN = "main"
    const val CONNECTIONS = "connections"
    const val APPEARANCE = "appearance"
    const val UPDATES = "updates"
    const val DIAGNOSTICS = "diagnostics"
    const val PLUGS = "plugs"
    const val ROOM_ORDER = "room_order"
    const val HOME = "home"
    const val BACKUP = "backup"

    fun parent(route: String): String? = if (route == MAIN) null else MAIN
    fun depth(route: String): Int = if (route == MAIN) 0 else 1
}

@Composable
fun SettingsScreen(settings: AppSettings, repo: SettingsRepository, app: com.cehome.app.CehomeApp, startOnConnections: Boolean, onBack: () -> Unit) {
    var route by rememberSaveable { mutableStateOf(if (startOnConnections) SettingsRoute.CONNECTIONS else SettingsRoute.MAIN) }
    val goBack = { SettingsRoute.parent(route)?.let { route = it } ?: onBack() }
    val title = when (route) {
        SettingsRoute.CONNECTIONS -> stringResource(R.string.connections)
        SettingsRoute.APPEARANCE -> stringResource(R.string.appearance)
        SettingsRoute.UPDATES -> stringResource(R.string.settings_section_updates)
        SettingsRoute.DIAGNOSTICS -> stringResource(R.string.settings_section_diagnostics)
        SettingsRoute.PLUGS -> stringResource(R.string.settings_plugs)
        SettingsRoute.HOME -> stringResource(R.string.settings_home)
        SettingsRoute.ROOM_ORDER -> stringResource(R.string.settings_room_order)
        SettingsRoute.BACKUP -> stringResource(R.string.backup)
        else -> stringResource(R.string.settings)
    }
    // The plug waiting for "Treat as a light" to be confirmed: its dialog covers the whole screen, above the page.
    var asking by remember { mutableStateOf<Pair<String, String>?>(null) }
    val backupUi = rememberBackupUi(app)
    // The frame (pill, page transition, scroll, dock on wide screens) is the kit's, the same in every Ce app.
    com.ce.kit.ui.settings.SettingsShell(
        route = route, title = title, depth = SettingsRoute::depth, onBack = goBack,
        dock = settings.settingsDock, onDock = repo::setSettingsDock,
        overlay = {
            val pending = asking
            com.ce.kit.ui.GlassDialog(
                visible = pending != null,
                title = stringResource(R.string.plug_as_light_title, pending?.second.orEmpty()),
                message = stringResource(R.string.plug_as_light_body),
                confirmLabel = stringResource(R.string.plug_as_light_confirm),
                onConfirm = { pending?.let { repo.setPlugAsLight(it.first, true) }; asking = null },
                onDismiss = { asking = null },
                destructive = true,
            )
            BackupDialogs(backupUi)
        },
    ) { target ->
        when (target) {
            SettingsRoute.MAIN -> MainPage { route = it }
            SettingsRoute.CONNECTIONS -> ConnectionsPage(app)
            SettingsRoute.APPEARANCE -> AppearancePage(settings, repo)
            SettingsRoute.UPDATES -> com.ce.kit.ui.update.UpdatesPage(settings.checkUpdates, repo::setCheckUpdates, com.ce.kit.ui.settings.rememberRawText(R.raw.changelog))
            SettingsRoute.DIAGNOSTICS -> com.ce.kit.ui.update.DiagnosticsPage()
            SettingsRoute.PLUGS -> PlugsPage(app, settings) { asking = it }
            SettingsRoute.HOME -> HomePage(app)
            SettingsRoute.ROOM_ORDER -> RoomOrderPage(app)
            SettingsRoute.BACKUP -> BackupPage(backupUi)
        }
    }
}

@Composable
private fun MainPage(onRoute: (String) -> Unit) {
    val rows: List<Triple<String, String, Pair<String, ImageVector>>> = orderedSettingsRows(
        appearance = Triple(stringResource(R.string.appearance), stringResource(R.string.settings_row_appearance_body), SettingsRoute.APPEARANCE to PaletteIcon),
        backup = Triple(stringResource(R.string.backup), stringResource(R.string.backup_summary), SettingsRoute.BACKUP to BackupIcon),
        own = listOf(
            Triple(stringResource(R.string.connections), stringResource(R.string.connections_body), SettingsRoute.CONNECTIONS to LinkIcon),
            Triple(stringResource(R.string.settings_room_order), stringResource(R.string.settings_room_order_body), SettingsRoute.ROOM_ORDER to ListViewIcon),
            Triple(stringResource(R.string.settings_plugs), stringResource(R.string.settings_plugs_body), SettingsRoute.PLUGS to PlugIcon),
            Triple(stringResource(R.string.settings_home), stringResource(R.string.settings_home_body), SettingsRoute.HOME to PlaceIcon),
        ),
        updates = Triple(stringResource(R.string.settings_section_updates), stringResource(com.ce.kit.R.string.settings_version, BuildConfig.VERSION_NAME), SettingsRoute.UPDATES to DownloadIcon),
        diagnostics = Triple(stringResource(R.string.settings_section_diagnostics), stringResource(R.string.settings_row_diagnostics_body), SettingsRoute.DIAGNOSTICS to Icons.Filled.Info),
    )
    rows.forEachIndexed { index, (title, body, target) ->
        BigRow(title, body, index, onClick = { onRoute(target.first) }) {
            IconBubble { Icon(target.second, null, tint = MaterialTheme.colorScheme.onPrimaryContainer) }
        }
    }
    Text(
        stringResource(R.string.version, BuildConfig.VERSION_NAME),
        Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 16.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = onBackdrop(MaterialTheme.colorScheme.onSurfaceVariant),
        textAlign = TextAlign.Center,
    )
}

/**
 * Settings → Plugs: every plug of the house, and for each one "Treat as a light". Turning it on asks first, in words
 * that say what it means; turning it off does not ask (it only makes the plug safer).
 */
@Composable
private fun PlugsPage(app: com.cehome.app.CehomeApp, settings: AppSettings, onAsk: (Pair<String, String>) -> Unit) {
    val house by app.home.state.collectAsState()
    val plugs = house.rooms.flatMap { room -> room.lights.filter { it.plug }.map { com.cehome.app.home.plugKey(room, it) to (room.name to it.name) } }
    val colors = MaterialTheme.colorScheme
    Text(stringResource(R.string.plugs_intro), Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.bodyMedium, color = onBackdrop(colors.onSurfaceVariant))
    if (plugs.isEmpty()) Text(stringResource(R.string.plugs_none), Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.bodyMedium, color = onBackdrop(colors.onSurface))
    plugs.forEach { (key, where) ->
        val on = key in settings.plugsAsLights
        com.ce.kit.ui.settings.SettingsCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(PlugIcon, null, tint = if (on) colors.primary else colors.onSurfaceVariant)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(where.second, style = MaterialTheme.typography.titleSmall)
                    Text(where.first + " · " + stringResource(R.string.plug_as_light), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
                com.ce.kit.ui.glass.GlassSwitch(on, { want -> if (want) onAsk(key to where.second) else app.settings.setPlugAsLight(key, false) })
            }
        }
    }
}

/** The kit's Appearance page, with what each choice stores. */
@Composable
private fun AppearancePage(settings: AppSettings, repo: SettingsRepository) {
    val actions = remember(repo) {
        object : CeAppearanceActions {
            override fun setSkin(skin: Skin) = repo.setSkin(skin)
            override fun setThemeMode(mode: ThemeMode) = repo.setThemeMode(mode)
            override fun setDepth3d(on: Boolean) = repo.setDepth3d(on)
            override fun setThemeStyle(style: ThemeStyle) = repo.setThemeStyle(style)
            override fun setAccent(accent: Accent) = repo.setAccent(accent)
            override fun setCustomHue(hue: Float) = repo.setCustomHue(hue)
            override fun setTransparency(percent: Int) = repo.setTransparency(percent)
        }
    }
    KitAppearancePage(settings, actions, extra = {
        // Only on wide screens (tablets, open foldables): how a device opens (side or floating window, César 2026-12-18)
        // and, for the side window, which side, with the kit's card (as Cemail's list side).
        if (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= com.ce.kit.ui.WindowTokens.expandedWidth.value) com.ce.kit.ui.settings.SettingsCard {
            Text(stringResource(R.string.detail_look_title), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.detail_look_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(DetailLook.SIDE to R.string.detail_look_side, DetailLook.FLOATING to R.string.detail_look_floating).forEach { (look, label) ->
                    com.ce.kit.ui.settings.ChoiceChip(stringResource(label), settings.detailLook == look.ordinal) { repo.setDetailLook(look.ordinal) }
                }
            }
        }
        if (settings.detailLook == DetailLook.SIDE.ordinal) com.ce.kit.ui.settings.SideChoiceCard(
            stringResource(R.string.detail_style_title),
            stringResource(R.string.detail_style_body),
            onRight = !settings.detailOnLeft,
        ) { right -> repo.setDetailOnLeft(!right) }
    })
}

// --- Backup ---

// The page, the dialogs and the controller are common (CeKit ui/settings/BackupUi.kt); here only what is Cehome's.

private const val HUB = "hub"
private const val ROUTINES = "routines"
private const val SETTINGS = "settings"

private val backupSections = listOf(
    BackupSection(HUB, R.string.backup_hub),
    BackupSection(ROUTINES, R.string.backup_routines),
    BackupSection(SETTINGS, R.string.backup_settings),
)

private val backupTexts = BackupTexts(
    title = R.string.backup,
    summary = R.string.backup_summary,
    create = R.string.backup_create,
    import = R.string.backup_import,
    working = R.string.backup_working,
    createTitle = R.string.backup_create_title,
    createConfirm = R.string.backup_create_confirm,
    restoreTitle = R.string.backup_restore_title,
    restoreConfirm = R.string.backup_restore_confirm,
    notThisApp = R.string.backup_not_cehome,
    tooNew = R.string.backup_too_new,
    failed = R.string.backup_failed,
)

private class CehomeBackupOps(private val backup: Backup, private val resources: android.content.res.Resources) : BackupOps {
    override suspend fun inspect(uri: android.net.Uri): Set<String> {
        val c = backup.inspect(uri)
        return setOfNotNull(HUB.takeIf { c.hub }, ROUTINES.takeIf { c.routines }, SETTINGS.takeIf { c.settings })
    }

    override suspend fun export(uri: android.net.Uri, chosen: Set<String>): String {
        backup.export(uri, HUB in chosen, ROUTINES in chosen, SETTINGS in chosen)
        return resources.getString(R.string.backup_exported)
    }

    override suspend fun import(uri: android.net.Uri, chosen: Set<String>): String {
        val r = backup.import(uri, HUB in chosen, ROUTINES in chosen, SETTINGS in chosen)
        return listOfNotNull(
            if (r.hub) resources.getString(R.string.backup_imported_hub) else null,
            r.routines?.let { resources.getString(R.string.backup_imported_routines, it) },
            if (r.settings) resources.getString(R.string.backup_imported_settings) else null,
            resources.getString(R.string.backup_reconnect),
        ).joinToString(" ")
    }

    override fun fileName(chosen: Set<String>, date: String): String = resources.getString(R.string.backup_file, date)
}

@Composable
private fun rememberBackupUi(app: com.cehome.app.CehomeApp): BackupController {
    val resources = androidx.compose.ui.platform.LocalResources.current
    val ops = remember(app) { CehomeBackupOps(Backup(app), resources) }
    // The app's scope: a restore that changes the routines and the hub goes on if the screen is recreated meanwhile.
    return rememberBackupController(ops, backupSections, backupTexts, app.appScope)
}
