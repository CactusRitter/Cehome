package com.cehome.app.ui

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ce.kit.ui.AccentButton
import com.ce.kit.ui.SoftButton
import com.ce.kit.ui.glass.GlassProgressBar
import com.ce.kit.ui.settings.SettingsCard
import com.cehome.app.R
import com.cehome.app.hub.HubLink
import com.cehome.app.hue.FoundBridge
import com.google.home.PermissionsState
import kotlinx.coroutines.launch

private sealed interface HueStep {
    data object Idle : HueStep
    data object Searching : HueStep
    data class Found(val bridges: List<FoundBridge>) : HueStep
    data object NoneFound : HueStep
    data class Pairing(val bridge: FoundBridge) : HueStep
    data object PairFailed : HueStep
}

/** Where Cehome gets the house from: the Hue Bridge (at home) and Google Home (away and for the speakers). */
@Composable
fun ConnectionsPage(app: com.cehome.app.CehomeApp) {
    val home = app.home
    val scope = rememberCoroutineScope()
    var paired by remember { mutableStateOf(home.bridge.paired) }
    var step by remember { mutableStateOf<HueStep>(HueStep.Idle) }

    SettingsCard {
        Text(stringResource(R.string.hue_title), style = MaterialTheme.typography.titleSmall)
        Text(
            if (paired) stringResource(R.string.hue_paired, home.bridge.ip.orEmpty()) else stringResource(R.string.hue_body),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        when (val s = step) {
            HueStep.Searching -> {
                Text(stringResource(R.string.hue_searching), style = MaterialTheme.typography.bodyMedium)
                TimedProgress(8)
            }
            is HueStep.Found -> s.bridges.forEach { bridge ->
                AccentButton(stringResource(R.string.hue_pair_with, bridge.ip), {
                    step = HueStep.Pairing(bridge)
                    scope.launch {
                        val ok = home.bridge.pair(bridge.ip, Build.MODEL)
                        paired = home.bridge.paired
                        step = if (ok) HueStep.Idle else HueStep.PairFailed
                        if (ok) home.refresh()
                    }
                })
            }
            HueStep.NoneFound -> Text(stringResource(R.string.hue_none_found), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            is HueStep.Pairing -> {
                Text(stringResource(R.string.hue_press_button), style = MaterialTheme.typography.bodyMedium)
                TimedProgress(40)
            }
            HueStep.PairFailed -> Text(stringResource(R.string.hue_pair_failed), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            HueStep.Idle -> {}
        }
        if (step !is HueStep.Searching && step !is HueStep.Pairing) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AccentButton(stringResource(if (paired) R.string.hue_search_again else R.string.hue_search), {
                step = HueStep.Searching
                scope.launch {
                    val found = home.bridge.discover()
                    step = if (found.isEmpty()) HueStep.NoneFound else HueStep.Found(found)
                }
            })
            if (paired) SoftButton(stringResource(R.string.hue_forget), {
                home.bridge.forget()
                paired = false
                step = HueStep.Idle
                home.refresh()
            })
        }
    }

    HueCloudCard(app)

    val permission by home.google.permission.collectAsState(initial = PermissionsState.NOT_GRANTED)
    var asking by remember { mutableStateOf(false) }
    SettingsCard {
        Text(stringResource(R.string.google_title), style = MaterialTheme.typography.titleSmall)
        Text(
            stringResource(if (permission == PermissionsState.GRANTED) R.string.google_granted else R.string.google_body),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!asking) AccentButton(stringResource(if (permission == PermissionsState.GRANTED) R.string.google_change else R.string.google_grant), {
            asking = true
            scope.launch {
                runCatching { home.google.requestAccess() }
                asking = false
                home.refresh()
            }
        })
    }
    HubCard(app)
    SpotifyCard(app)
    TmdbCard(app)
}

/** The Surround Hub X: found once on the home network, then remembered; here too its highest volume. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun HubCard(app: com.cehome.app.CehomeApp) {
    val hub = app.hub
    val state by hub.state.collectAsState()
    val scope = rememberCoroutineScope()
    var searching by remember { mutableStateOf(false) }
    var missing by remember { mutableStateOf(false) }
    val known = state.link != HubLink.NOT_SET_UP
    // The switch comes first and is off by default: the Hub is not for everyone, so nothing of it shows until it is turned on.
    com.ce.kit.ui.settings.SwitchRow(R.string.hub_title, if (state.enabled) R.string.hub_switch_on else R.string.hub_switch_off, state.enabled) { hub.setEnabled(it); missing = false }
    if (!state.enabled) return
    SettingsCard {
        Text(
            when (state.link) {
                HubLink.NOT_SET_UP -> stringResource(R.string.hub_body)
                HubLink.CONNECTED -> stringResource(R.string.hub_connected, state.name)
                HubLink.CONNECTING -> stringResource(R.string.hub_connecting)
                HubLink.UNREACHABLE -> stringResource(R.string.hub_unreachable)
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (known) {
            Text(stringResource(R.string.hub_limit, state.limit), style = MaterialTheme.typography.bodyMedium)
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(20, 30, 40, 60, 100).forEach { limit -> com.ce.kit.ui.SelectableChip("$limit", state.limit == limit, { hub.setLimit(limit) }) }
            }
            Text(stringResource(R.string.hub_limit_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (searching) {
            Text(stringResource(R.string.hub_searching), style = MaterialTheme.typography.bodyMedium)
            TimedProgress(4)
        } else {
            if (missing) Text(stringResource(R.string.hub_not_found), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AccentButton(stringResource(if (known) R.string.hue_search_again else R.string.hub_search), {
                    searching = true
                    missing = false
                    scope.launch {
                        missing = runCatching { !hub.search() }.getOrDefault(true)
                        searching = false
                    }
                })
                if (known) SoftButton(stringResource(R.string.hub_forget), { missing = false; hub.forget() })
            }
        }
    }
}

/** The Philips Hue account: the same lights away from home, also with the phone locked. */
@Composable
private fun HueCloudCard(app: com.cehome.app.CehomeApp) {
    val cloud = app.home.cloud
    val scope = rememberCoroutineScope()
    var connected by remember { mutableStateOf(cloud.connected) }
    var working by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val signIn = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { result ->
        scope.launch {
            working = true
            failed = !(cloud.auth.handleResult(result.data) && cloud.connect())
            connected = cloud.connected
            working = false
            if (connected) app.home.refresh()
        }
    }
    if (!cloud.auth.isConfigured) return
    SettingsCard {
        Text(stringResource(R.string.hue_cloud_title), style = MaterialTheme.typography.titleSmall)
        Text(
            stringResource(if (connected) R.string.hue_cloud_connected else R.string.hue_cloud_body),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (working) TimedProgress(12)
        else if (failed) Text(stringResource(R.string.hue_cloud_failed), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        if (!working) {
            if (connected) SoftButton(stringResource(R.string.hue_cloud_disconnect), { cloud.forget(); connected = false; app.home.refresh() })
            else AccentButton(stringResource(R.string.hue_cloud_connect), { failed = false; cloud.auth.signInIntent()?.let(signIn::launch) })
        }
    }
}

/** Spotify: signing in and out lives here, not in the Music tab. */
@Composable
private fun SpotifyCard(app: com.cehome.app.CehomeApp) {
    val spotify = app.spotify
    val state by spotify.state.collectAsState()
    val scope = rememberCoroutineScope()
    val signIn = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { result ->
        scope.launch { if (spotify.auth.handleResult(result.data)) { spotify.signedIn(); runCatching { spotify.refresh(true) } } }
    }
    SettingsCard {
        Text(stringResource(R.string.spotify_connect_title), style = MaterialTheme.typography.titleSmall)
        Text(
            stringResource(when { !state.configured -> R.string.spotify_not_configured; state.signedIn -> R.string.spotify_connected; else -> R.string.spotify_connect_body }),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (state.configured) {
            if (state.signedIn) SoftButton(stringResource(R.string.spotify_disconnect), { spotify.signedOut() })
            else AccentButton(stringResource(R.string.spotify_connect), { spotify.auth.signInIntent()?.let(signIn::launch) }, icon = MusicIcon)
        }
    }
}

/** The Movie Database, for the covers of the films: his own free key, tried before it is kept. */
@Composable
private fun TmdbCard(app: com.cehome.app.CehomeApp) {
    val connected by app.tmdb.connected.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    // Not saved with the screen: a key does not belong in there.
    var key by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<Int?>(null) }
    var trying by remember { mutableStateOf(false) }
    val connect: () -> Unit = {
        trying = true
        problem = null
        scope.launch {
            try {
                app.tmdb.connect(key)
                key = ""
                app.filmFinder.start()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                problem = if (e is com.cehome.app.films.BadKeyException) R.string.tmdb_bad_key else R.string.tmdb_no_answer
            } finally {
                trying = false
            }
        }
    }
    SettingsCard {
        Text(stringResource(R.string.tmdb_title), style = MaterialTheme.typography.titleSmall)
        Text(
            stringResource(if (connected) R.string.tmdb_connected else R.string.tmdb_body),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (connected) SoftButton(stringResource(R.string.tmdb_disconnect), { app.tmdb.forget() })
        else {
            com.ce.kit.ui.GlassTextField(
                key, { key = it; problem = null }, label = stringResource(R.string.tmdb_key), singleLine = true, isError = problem != null,
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Password, imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                // The keyboard may cover the button: its own key does the same.
                keyboardActions = androidx.compose.foundation.text.KeyboardActions { if (key.isNotBlank() && !trying) connect() },
            )
            problem?.let { Text(stringResource(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AccentButton(stringResource(R.string.tmdb_connect), connect, enabled = key.isNotBlank() && !trying)
                SoftButton(stringResource(R.string.tmdb_get_key), {
                    runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://www.themoviedb.org/settings/api"))) }
                })
            }
        }
        // What TMDB asks for in exchange: its logo as it is, and this sentence.
        androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(R.drawable.tmdb_logo), "TMDB", Modifier.width(110.dp))
        Text(stringResource(R.string.tmdb_notice), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The kit's progress bar filling up over [seconds] (searching for the bridge, waiting for its button). */
@Composable
private fun TimedProgress(seconds: Int) {
    val fraction by androidx.compose.runtime.produceState(0f, seconds) {
        val start = System.currentTimeMillis()
        while (value < 1f) {
            kotlinx.coroutines.delay(250)
            value = ((System.currentTimeMillis() - start) / (seconds * 1000f)).coerceAtMost(1f)
        }
    }
    GlassProgressBar(fraction, Modifier.fillMaxWidth())
}
