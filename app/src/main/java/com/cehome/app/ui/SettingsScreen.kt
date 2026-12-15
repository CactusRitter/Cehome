package com.cehome.app.ui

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

    fun parent(route: String): String? = if (route == MAIN) null else MAIN
    fun depth(route: String): Int = if (route == MAIN) 0 else 1
}

@Composable
fun SettingsScreen(settings: AppSettings, repo: SettingsRepository, app: com.cehome.app.CehomeApp, startOnConnections: Boolean, onBack: () -> Unit) {
    var route by rememberSaveable { mutableStateOf(if (startOnConnections) SettingsRoute.CONNECTIONS else SettingsRoute.MAIN) }
    val goBack = { SettingsRoute.parent(route)?.let { route = it } ?: onBack() }
    BackHandler(onBack = goBack)
    val title = when (route) {
        SettingsRoute.CONNECTIONS -> stringResource(R.string.connections)
        SettingsRoute.APPEARANCE -> stringResource(R.string.appearance)
        SettingsRoute.UPDATES -> stringResource(R.string.settings_section_updates)
        SettingsRoute.DIAGNOSTICS -> stringResource(R.string.settings_section_diagnostics)
        else -> stringResource(R.string.settings)
    }
    GlassBackground {
        Column(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            GlassPill(Modifier.padding(horizontal = 12.dp).fillMaxWidth()) {
                PillIcon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), goBack)
                Text(
                    title,
                    Modifier.weight(1f).padding(horizontal = 8.dp),
                    style = MaterialTheme.typography.titleMedium,
                    color = onBackdrop(MaterialTheme.colorScheme.onSurface),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            // Going deeper grows the new screen in from a little smaller; going back does the opposite (as in Cenotes).
            AnimatedContent(
                targetState = route,
                modifier = Modifier.weight(1f),
                transitionSpec = {
                    if (SettingsRoute.depth(targetState) >= SettingsRoute.depth(initialState)) {
                        (fadeIn(glassSpring()) + scaleIn(softBounceSpring(), initialScale = 0.94f)) togetherWith
                            (fadeOut(tween(120)) + scaleOut(glassSpring(), targetScale = 1.03f))
                    } else {
                        (fadeIn(glassSpring()) + scaleIn(softBounceSpring(), initialScale = 1.04f)) togetherWith
                            (fadeOut(tween(120)) + scaleOut(glassSpring(), targetScale = 0.94f))
                    }.using(SizeTransform(clip = false))
                },
                label = "settingsPage",
            ) { target ->
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    when (target) {
                        SettingsRoute.MAIN -> MainPage { route = it }
                        SettingsRoute.CONNECTIONS -> ConnectionsPage(app)
                        SettingsRoute.APPEARANCE -> AppearancePage(settings, repo)
                        SettingsRoute.UPDATES -> com.ce.kit.ui.update.UpdatesPage(settings.checkUpdates, repo::setCheckUpdates, rememberChangelog())
                        SettingsRoute.DIAGNOSTICS -> com.ce.kit.ui.update.DiagnosticsPage()
                    }
                }
            }
        }
    }
}

@Composable
private fun MainPage(onRoute: (String) -> Unit) {
    val rows: List<Triple<String, String, Pair<String, ImageVector>>> = listOf(
        Triple(stringResource(R.string.connections), stringResource(R.string.connections_body), SettingsRoute.CONNECTIONS to LinkIcon),
        Triple(stringResource(R.string.appearance), stringResource(R.string.settings_row_appearance_body), SettingsRoute.APPEARANCE to PaletteIcon),
        Triple(stringResource(R.string.settings_section_updates), stringResource(com.ce.kit.R.string.settings_version, BuildConfig.VERSION_NAME), SettingsRoute.UPDATES to DownloadIcon),
        Triple(stringResource(R.string.settings_section_diagnostics), stringResource(R.string.settings_row_diagnostics_body), SettingsRoute.DIAGNOSTICS to Icons.Filled.Info),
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
    KitAppearancePage(settings, actions) {}
}

/** The bundled release notes (res/raw/changelog), read once. */
@Composable
private fun rememberChangelog(): String {
    val context = LocalContext.current
    return remember { context.resources.openRawResource(R.raw.changelog).bufferedReader().use { it.readText() } }
}
