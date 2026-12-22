package com.cehome.app

import kotlinx.coroutines.launch

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ce.kit.ui.glass.glassSpring
import com.ce.kit.ui.theme.CeTheme
import com.ce.kit.ui.theme.isDarkNow
import com.cehome.app.ui.HomeScreen
import com.cehome.app.ui.SettingsScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as CehomeApp
        // Google's access screens are shown from this activity.
        app.home.google.attach(this)
        // Only on a fresh start: a recreated activity gets the notification's intent again.
        if (savedInstanceState == null) runRoutineFrom(intent)
        val repo = app.settings
        setContent {
            val settings by repo.state.collectAsStateWithLifecycle()
            // Light or dark chosen in Settings (not the phone's): the clock and icons of the system bars follow it.
            val darkBars = settings.skin.darkBars(settings.isDarkNow())
            LaunchedEffect(darkBars) {
                val transparent = android.graphics.Color.TRANSPARENT
                val style = if (darkBars) androidx.activity.SystemBarStyle.dark(transparent)
                else androidx.activity.SystemBarStyle.light(transparent, transparent)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            // Once or twice a day (Updates skips earlier asks by itself): is there a newer Cehome on GitHub?
            LaunchedEffect(settings.checkUpdates) {
                if (settings.checkUpdates) runCatching { app.updates.check() }
            }
            CeTheme(settings) {
                var showSettings by rememberSaveable { mutableStateOf(false) }
                var toConnections by rememberSaveable { mutableStateOf(false) }
                AnimatedContent(showSettings, transitionSpec = { fadeIn(glassSpring()) togetherWith fadeOut(glassSpring()) }, label = "screen") { inSettings ->
                    if (inSettings) SettingsScreen(settings, repo, app, startOnConnections = toConnections, onBack = { showSettings = false })
                    else HomeScreen(app, onSettings = { toConnections = false; showSettings = true }, onConnections = { toConnections = true; showSettings = true })
                }
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        runRoutineFrom(intent)
    }

    /** The notification "could not finish arriving/leaving home": with Cehome on screen, Google Home takes the orders. */
    private fun runRoutineFrom(intent: android.content.Intent?) {
        val name = intent?.getStringExtra(com.cehome.app.routines.RoutineRunner.EXTRA_RUN) ?: return
        intent.removeExtra(com.cehome.app.routines.RoutineRunner.EXTRA_RUN)
        if (intent.getStringExtra(com.cehome.app.routines.RoutineRunner.EXTRA_KEY) != com.cehome.app.routines.RunKey.of(this)) return // another app
        // Opened again from the recent apps, maybe hours later: Android repeats the notification's intent, nobody tapped it.
        if (intent.flags and android.content.Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        val from = intent.getIntExtra(com.cehome.app.routines.RoutineRunner.EXTRA_FROM, 0)
        // The log of 21 Dec: the same retry ran twice, 14 s apart. One tap, one run.
        val now = System.currentTimeMillis()
        if (lastRetry?.first == name && now - lastRetry!!.second < 60_000) return
        lastRetry = name to now
        val app = application as CehomeApp
        app.appScope.launch {
            kotlinx.coroutines.delay(1_000) // let the screen come up first: Google Home wants the app in front
            com.cehome.app.routines.RoutineRunner.byHand(app, name, from)
        }
    }

    override fun onStart() {
        super.onStart()
        onScreen = true
        val app = application as CehomeApp
        app.home.start()
        app.hub.start()
        // The circle around home may have been lost while the location was off.
        app.appScope.launch { com.cehome.app.routines.RoutineRunner.watchHome(app) }
    }

    override fun onStop() {
        onScreen = false
        (application as CehomeApp).home.stop()
        (application as CehomeApp).hub.let { if (!it.inUse) it.stop() }
        super.onStop()
    }

    companion object {
        /** True while Cehome is on screen (a routine run behind it leaves the Hub's connection as it found it). */
        @Volatile var onScreen = false

        /** The routine retried last from its notification, and when. */
        private var lastRetry: Pair<String, Long>? = null
    }
}
