package com.cehome.app.home

import android.content.Context
import com.ce.kit.log.AppLog
import com.cehome.app.google.GoogleHome
import com.cehome.app.hue.HueBridge
import com.cehome.app.hue.HueSource
import com.google.home.PermissionsState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.sse.EventSource

/**
 * The house as Cehome shows it. Lights come from the Hue Bridge when it answers on this network (fast, with scenes and
 * live updates) and otherwise from Google Home (away from home); speakers, TVs and projectors always come from Google Home.
 */
class HomeRepository(context: Context, private val scope: CoroutineScope) {
    val bridge = HueBridge(context)
    private val hue = HueSource(bridge)
    val google = GoogleHome(context)

    private val _state = MutableStateFlow(HomeState())
    val state: StateFlow<HomeState> = _state.asStateFlow()

    /** A command the house refused (after one retry): the screen says so for a moment. */
    private val _failures = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val failures: SharedFlow<Unit> = _failures

    private var stream: EventSource? = null
    private var refreshJob: Job? = null
    private var started = false

    /** Cehome came on screen: read the house and follow the bridge's changes. */
    fun start() {
        started = true
        refresh()
    }

    /** Cehome left the screen: stop listening (Android would cut the connection anyway). */
    fun stop() {
        started = false
        stream?.cancel()
        stream = null
    }

    fun refresh() {
        refreshJob?.cancel()
        refreshJob = scope.launch { load() }
    }

    private suspend fun googleGranted(): Boolean =
        withTimeoutOrNull(5_000) { google.permission.first() } == PermissionsState.GRANTED

    private suspend fun load() {
        _state.update { it.copy(loading = true) }
        val hueOk = bridge.paired && loadHue()
        val granted = googleGranted()
        val fromGoogle = if (granted) runCatching { google.load() }.onFailure { AppLog.e("Google Home", "load failed", it) }.getOrNull() else null
        val rooms = if (hueOk) hue.rooms() else fromGoogle?.first.orEmpty()
        _state.value = HomeState(
            rooms = rooms,
            media = fromGoogle?.second.orEmpty(),
            lightsFrom = if (hueOk) Source.HUE else if (fromGoogle != null) Source.GOOGLE else null,
            loading = false,
            problem = when {
                !bridge.paired && !granted -> Problem.NOT_SET_UP
                !hueOk && fromGoogle == null -> Problem.UNREACHABLE
                else -> null
            },
        )
        if (hueOk && started) listen()
    }

    /** Reads the bridge; if it no longer answers at its address, looks for it again (the router may have moved it). */
    private suspend fun loadHue(): Boolean {
        if (withTimeoutOrNull(5_000) { runCatching { hue.load() }.isSuccess } == true) return true
        val found = runCatching { bridge.discover() }.getOrDefault(emptyList())
        val other = found.singleOrNull()?.ip?.takeIf { it != bridge.ip } ?: return false
        bridge.moveTo(other)
        return withTimeoutOrNull(5_000) { runCatching { hue.load() }.isSuccess } == true
    }

    private fun listen() {
        stream?.cancel()
        stream = hue.listen(
            onChange = { reload ->
                if (reload) refresh() else _state.update { it.copy(rooms = hue.rooms()) }
            },
            onClosed = { error ->
                if (error != null) AppLog.i("Hue", "Event stream closed: $error")
                // Reconnect while Cehome is on screen (the bridge closes idle streams now and then).
                if (started) scope.launch { delay(3_000); if (started && _state.value.lightsFrom == Source.HUE) listen() }
            },
        )
    }

    // --- Commands: the screen changes at once, then the house confirms (or the real state comes back) ---

    private fun send(block: suspend () -> Unit) {
        scope.launch {
            runCatching { block() }.onFailure {
                AppLog.e("Command", "failed", it)
                _failures.tryEmit(Unit)
                refresh()
            }
        }
    }

    private val levelJobs = HashMap<String, Job>()

    /** Sliders send many values: only the last one after a short pause goes to the house. */
    private fun sendLevel(key: String, block: suspend () -> Unit) {
        synchronized(levelJobs) {
            levelJobs[key]?.cancel()
            levelJobs[key] = scope.launch {
                delay(250)
                runCatching { block() }.onFailure { AppLog.e("Command", "failed", it); _failures.tryEmit(Unit); refresh() }
            }
        }
    }

    private fun patchLight(id: String, change: (Light) -> Light) = _state.update { s ->
        s.copy(rooms = s.rooms.map { r -> r.copy(lights = r.lights.map { if (it.id == id) change(it) else it }) })
    }

    fun setLight(light: Light, on: Boolean) {
        patchLight(light.id) { it.copy(on = on) }
        send { if (light.source == Source.HUE) hue.setLight(light.id, on) else google.setOn(light.id, on) }
    }

    fun setLightLevel(light: Light, level: Float) {
        patchLight(light.id) { it.copy(level = level, on = level > 0.005f) }
        sendLevel(light.id) { if (light.source == Source.HUE) hue.setLightLevel(light.id, level) else google.setLevel(light.id, level) }
    }

    fun setRoom(room: Room, on: Boolean) {
        room.lights.forEach { l -> patchLight(l.id) { it.copy(on = on) } }
        send {
            if (room.groupId != null) hue.setGroup(room.groupId, on)
            else room.lights.filter { it.reachable }.forEach { google.setOn(it.id, on) }
        }
    }

    fun setRoomLevel(room: Room, level: Float) {
        room.lights.filter { it.level != null }.forEach { l -> patchLight(l.id) { it.copy(level = level, on = level > 0.005f) } }
        sendLevel(room.id) {
            if (room.groupId != null) hue.setGroupLevel(room.groupId, level)
            else room.lights.filter { it.reachable && it.level != null }.forEach { google.setLevel(it.id, level) }
        }
    }

    fun recall(scene: Scene) = send { hue.recall(scene.id) }

    fun setMediaOn(media: Media, on: Boolean) {
        _state.update { s -> s.copy(media = s.media.map { if (it.id == media.id) it.copy(on = on) else it }) }
        send { google.setOn(media.id, on) }
    }

    fun setVolume(media: Media, volume: Float) {
        _state.update { s -> s.copy(media = s.media.map { if (it.id == media.id) it.copy(volume = volume) else it }) }
        sendLevel(media.id) { google.setVolume(media.id, volume) }
    }
}
