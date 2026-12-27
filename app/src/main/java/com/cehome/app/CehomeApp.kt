package com.cehome.app

import kotlinx.coroutines.launch

import android.app.Application
import com.cehome.app.data.SettingsRepository
import com.cehome.app.home.HomeRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map

open class CehomeApp : Application() {
    override fun onCreate() {
        super.onCreate()
        home.switcher = { media -> if (hub.connected && hub.state.value.name == media.name) hub::setPower else null }
        com.ce.kit.CeKit.init(this, com.ce.kit.CeAppConfig("Cehome", BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE, "CactusRitter/Cehome"))
        com.ce.kit.log.Health.counts = { linkedMapOf("routines" to routines.routines.value.size, "waiting" to routines.laters.all().size, "films" to films.films.value.size) }
        appScope.launch { com.cehome.app.routines.RoutineRunner.sync(this@CehomeApp) }
        // Keeps the widget and the tiles as the house is (once it has settled).
        appScope.launch {
            combine(home.state, settings.state.map { it.favorites }.distinctUntilChanged(), routines.routines) { state, _, _ -> state }
                .collectLatest { state ->
                    delay(700)
                    com.cehome.app.shortcuts.Shortcuts.publish(this@CehomeApp, state)
                }
        }
        // Routines started by a light or a plug that goes on or off (seen while Cehome is open and follows the house).
        appScope.launch {
            val watch = com.cehome.app.home.HouseWatch()
            home.state.collect { now ->
                val before = watch.before(now) ?: return@collect
                com.cehome.app.routines.RoutineRunner.changed(before, now.rooms, routines.routines.value).forEach { id ->
                    com.cehome.app.routines.RoutineRunner.start(this@CehomeApp, id, com.cehome.app.routines.Cause.DEVICE)
                }
            }
        }
        // Plugs chosen to go with the lights (Settings → Plugs).
        // The widgets wear the theme and the colour of the app.
        appScope.launch {
            settings.state.map { it.themeMode to it.accentPalette }.distinctUntilChanged().drop(1).collect {
                com.cehome.app.shortcuts.Shortcuts.redraw(this@CehomeApp)
                com.cehome.app.shortcuts.updateMusicWidgets(this@CehomeApp)
            }
        }
        appScope.launch { settings.state.map { it.plugsAsLights }.distinctUntilChanged().collect { home.plugsAsLights = it } }
        appScope.launch { settings.state.map { it.roomOrder }.distinctUntilChanged().collect { home.roomOrder = it } }
        // For Settings → Diagnostics: what the Hub says, once it has settled.
        appScope.launch {
            hub.state.collectLatest { h ->
                delay(1_500)
                com.cehome.app.home.HouseLog.shared.note("Hub", "", "${h.link} on=${h.on} input=${h.source?.name} mode=${h.mode} format=${h.format} volume=${h.volume?.value} limit=${h.limit}")
            }
        }
        // The same for the music widget and tiles: what plays.
        appScope.launch {
            spotify.state.collectLatest { com.cehome.app.shortcuts.MusicShortcuts.publish(this@CehomeApp, it) }
        }
    }

    val settings: SettingsRepository by lazy { SettingsRepository(this) }

    /** Lives as long as the process: commands sent while leaving a screen always finish. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default + kotlinx.coroutines.CoroutineExceptionHandler { _, error -> com.ce.kit.log.CrashLog.write(this, error) })

    /** The house: Hue at home, Google Home away and for the speakers. */
    val home: HomeRepository by lazy { HomeRepository(this, appScope, googleHouse()) }

    protected open fun googleHouse(): com.cehome.app.google.GoogleHouse = com.cehome.app.google.GoogleHome(this)

    /** The Surround Hub X at home: input, volume and sound mode. */
    val hub: com.cehome.app.hub.SurroundHub by lazy { com.cehome.app.hub.SurroundHub(this, appScope) { home.onLocalNetwork() } }

    /** Arriving and leaving home. */
    val routines: com.cehome.app.routines.RoutineStore by lazy { com.cehome.app.routines.RoutineStore(this) }

    /** The music (Spotify Connect: any speaker, the Nest Audio included). */
    open val spotify: com.cehome.app.spotify.Spotify by lazy { com.cehome.app.spotify.Spotify(this) }

    /** The shelf of films, and where their covers come from. */
    val films: com.cehome.app.films.FilmStore by lazy { com.cehome.app.films.FilmStore(this) }
    open val tmdb: com.cehome.app.films.Tmdb by lazy { com.cehome.app.films.Tmdb(this) }
    val filmFinder: com.cehome.app.films.FilmFinder by lazy { com.cehome.app.films.FilmFinder(films, tmdb, appScope) }

    /** Which film a barcode is. */
    val languageFinder: com.cehome.app.films.LanguageFinder by lazy { com.cehome.app.films.LanguageFinder(films, appScope) }
    open val boxFinder: com.cehome.app.films.BoxFinder by lazy { com.cehome.app.films.BoxFinder({ films.films.value }, tmdb) }

    /** New versions published on GitHub (Settings → Updates and the notice at the top of the house). */
    val updates: com.ce.kit.update.Updates get() = com.ce.kit.CeKit.updates
}
