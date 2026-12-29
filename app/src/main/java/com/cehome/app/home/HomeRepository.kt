package com.cehome.app.home

import kotlin.math.roundToInt
import android.content.Context
import com.ce.kit.log.AppLog
import com.cehome.app.google.GoogleHouse
import com.cehome.app.hue.HueAuth
import com.cehome.app.hue.HueBridge
import com.cehome.app.hue.HueCloud
import com.cehome.app.hue.HueSource
import com.cehome.app.hue.HueTimer
import com.google.home.PermissionsState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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
 * live updates), away from home through the Philips Hue cloud if it is connected, and otherwise from Google Home; speakers, TVs and projectors always come from Google Home.
 */
class HomeRepository(private val context: Context, private val scope: CoroutineScope, val google: GoogleHouse) {
    private companion object {
        /** Marks the id of a scene replayed through Google Home. */
        const val CACHED = "cached:"
    }

    val bridge = HueBridge(context)
    /** Another only in the tests. */
    internal var cloud = HueCloud(HueAuth(context))
    private val hue = HueSource(bridge)
    private val sceneCache = SceneCache(context)

    private val mediaMemory = MediaMemory(context)

    private val _state = MutableStateFlow(HomeState(media = mediaMemory.last()))
    val state: StateFlow<HomeState> = _state.asStateFlow()

    /** A command the house refused (after one retry): the screen says so for a moment. */
    private val _failures = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val failures: SharedFlow<Unit> = _failures

    private var stream: EventSource? = null
    private var refreshJob: Job? = null
    private var started = false

    /** Which stretch of looking at the house this is ([HomeState.session]): each time on screen, and each reading while it is not. */
    private val session = java.util.concurrent.atomic.AtomicInteger()

    /** Cehome came on screen: read the house and follow the bridge's changes. */
    fun start() {
        started = true
        session.incrementAndGet()
        refresh()
        mediaJob?.cancel()
        mediaJob = scope.launch { followMedia() }
        runCatching { connectivity.registerDefaultNetworkCallback(networkWatch) }
    }

    /** While Cehome is on screen, what happens to the speakers and screens elsewhere (their remote, another app) shows up. */
    private suspend fun followMedia() {
        while (true) {
            delay(5_000)
            if (_state.value.loading || !mediaAllowed) continue
            val now = runCatching { google.media() }.onFailure { if (it is kotlinx.coroutines.CancellationException && it !is kotlinx.coroutines.TimeoutCancellationException) throw it }
                .also { HouseLog.shared.note("Google Home", "live reading", it.exceptionOrNull()?.let { e -> "failed, ${e.javaClass.simpleName}" } ?: "ok") }.getOrNull() ?: continue
            _state.update { s ->
                // Google takes some seconds to confirm an order: what was just asked for stays meanwhile.
                s.copy(media = settled(s.media, now))
            }
        }
    }

    private var leftOut = emptySet<String>()

    private fun settled(before: List<Media>, now: List<Media>): List<Media> {
        // Google answered nothing at all: the reading that failed is already in the log.
        if (now.isEmpty()) return mediaMemory.settle(before, now)
        val missing = before.filter { old -> now.none { it.id == old.id } }.map { it.name }.toSet()
        if (missing != leftOut) AppLog.i("Google Home", if (missing.isEmpty()) "nothing left out" else "left out: $missing")
        leftOut = missing
        return mediaMemory.settle(before, now.map { m -> before.firstOrNull { it.id == m.id && recently(m.id) } ?: m })
    }

    /** Whether Google Home lets Cehome in, as far as it has said. */
    @Volatile private var mediaAllowed = false
    private var mediaJob: Job? = null
    private val mediaOrders = java.util.concurrent.ConcurrentHashMap<String, Long>()

    private fun recently(id: String): Boolean = mediaOrders[id]?.let { android.os.SystemClock.elapsedRealtime() - it < 8_000 } == true

    /** Cehome left the screen: stop listening (Android would cut the connection anyway). */
    fun stop() {
        started = false
        mediaJob?.cancel()
        runCatching { connectivity.unregisterNetworkCallback(networkWatch) }
        val old = stream
        stream = null
        old?.cancel()
    }

    private val connectivity = context.getSystemService(android.net.ConnectivityManager::class.java)
    private var lastLocal: Boolean? = null

    /** Arriving home (Wi‑Fi) or leaving it (mobile data) while Cehome is open: read the house again from the right place. */
    private val networkWatch = object : android.net.ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: android.net.Network, caps: android.net.NetworkCapabilities) = changed()
        override fun onLost(network: android.net.Network) = changed()

        private fun changed() {
            val local = onLocalNetwork()
            if (local == lastLocal) return
            val first = lastLocal == null
            lastLocal = local
            if (!first) refresh()
        }
    }

    fun refresh() {
        refreshJob?.cancel()
        refreshJob = scope.launch { load() }
    }

    /** Reads the house now and waits for it (routines, which may run while Cehome is closed). */
    suspend fun loadNow(): HomeState {
        if (!started) session.incrementAndGet()
        refreshJob?.cancel()
        load()
        return _state.value
    }

    /** Away from home the rooms offer the scenes last seen on the bridge. */
    /** "Room/plug" names of the plugs that feed a lamp (Settings → Plugs); every other plug stays out of room orders. */
    @Volatile var plugsAsLights: Set<String> = emptySet()
        set(value) { field = value; _state.update { it.copy(rooms = marked(it.rooms)) } }

    /** Settings → Room order. */
    @Volatile var roomOrder: List<String> = emptyList()
        set(value) { field = value; _state.update { it.copy(rooms = marked(it.rooms)) } }

    private fun marked(rooms: List<Room>): List<Room> = orderRooms(rooms, roomOrder).map { room ->
        room.copy(lights = room.lights.map { l -> if (l.plug) l.copy(asLight = plugKey(room, l) in plugsAsLights) else l })
    }

    private fun withScenes(rooms: List<Room>): List<Room> = rooms.map { room ->
        room.copy(scenes = sceneCache.of(room.name).map { Scene(CACHED + room.name + "/" + it.name, it.name, active = false) })
    }

    /**
     * Like [loadNow] but without waiting for Google Home when the bridge is here or its cloud answers: for the widget, Quick Settings
     * and the steps of a routine that are for lights, which must be quick.
     */
    suspend fun loadLights(): HomeState {
        val from = if (bridgeNearby() && loadHue()) Source.HUE else if (loadCloud()) Source.CLOUD else return loadNow()
        val reading = if (started) session.get() else session.incrementAndGet()
        _state.update { it.copy(rooms = marked(hue.rooms()), lightsFrom = from, loading = false, problem = null, session = reading) }
        return _state.value
    }

    /** Whether the bridge can be reached from here (the phone is on a Wi‑Fi or wired network and a bridge is paired). */
    fun bridgeNearby(): Boolean = bridge.paired && onLocalNetwork()

    /**
     * Whether the bridge really answers now (any Wi‑Fi counts for [bridgeNearby]; only the home one reaches it). [search]
     * also looks for it at another address, which takes some seconds.
     */
    suspend fun bridgeAnswers(search: Boolean = false): Boolean = bridgeNearby() && if (search) loadHue() else hueAnswers()

    private suspend fun hueAnswers(): Boolean = withTimeoutOrNull(5_000) { runCatching { hue.load() }.isSuccess } == true

    /**
     * Whether to read Google Home: only a clear "not granted" says no. Right after start the SDK first reports
     * "uninitialized" (wait for the real answer) and, on a slow connection, may say "unavailable": then try anyway.
     */
    private suspend fun googleGranted(): Boolean {
        val first = withTimeoutOrNull(15_000) { google.permission.first { it != PermissionsState.PERMISSIONS_STATE_UNINITIALIZED } }
        if (first != PermissionsState.NOT_GRANTED) return true
        // A "no" right at the start is often only the SDK still waking up (the log showed "not allowed" and a moment later "allowed",
        // and the speakers and favourites vanished in between): give it a few seconds to say yes before believing it.
        return withTimeoutOrNull(4_000) { google.permission.first { it != PermissionsState.NOT_GRANTED && it != PermissionsState.PERMISSIONS_STATE_UNINITIALIZED } } != null
    }

    private suspend fun load() {
        val reading = session.get()
        _state.update { it.copy(loading = true, session = reading) }
        // Both at once: away from home the bridge can take seconds to fail, and Google Home is needed anyway for the speakers.
        val googleJob = scope.async {
            val granted = googleGranted()
            granted to if (granted) runCatching { google.load() }.onFailure { AppLog.e("Google Home", "load failed", it) }.getOrNull() else null
        }
        val near = bridgeNearby() && loadHue()
        val hueOk = near || loadCloud()
        val (granted, fromGoogle) = googleJob.await()
        mediaAllowed = granted
        val rooms = marked(if (hueOk) hue.rooms().also { sceneCache.save(hue.sceneRecipes()) } else withScenes(fromGoogle?.first.orEmpty()))
        _state.value = HomeState(
            rooms = rooms,
            // Google Home may say "not granted" for a moment while it starts: the speakers seen last stay meanwhile.
            media = if (granted) settled(_state.value.media, fromGoogle?.second.orEmpty()) else _state.value.media,
            lightsFrom = if (near) Source.HUE else if (hueOk) Source.CLOUD else if (fromGoogle != null) Source.GOOGLE else null,
            loading = false,
            problem = when {
                !bridge.paired && !cloud.connected && !granted -> Problem.NOT_SET_UP
                !hueOk && fromGoogle == null -> Problem.UNREACHABLE
                else -> null
            },
            session = reading,
        )
        HouseLog.shared.note("Home", "", _state.value.run { "lights from ${lightsFrom ?: "nowhere"}, ${rooms.size} rooms, ${rooms.sumOf { it.lights.size }} lights, ${media.size} speakers and screens, Google Home ${if (granted) "allowed" else "not allowed"}${problem?.let { ", $it" }.orEmpty()}" })
        HouseLog.shared.note("Hue", "cloud", if (cloud.connected) "connected" else "not connected")
        if (near && started) listen()
        if (hueOk) scope.launch { runCatching { if (cloud.connected) cloud.auth.keepFresh() }.onFailure { AppLog.i("Hue", "cloud: not renewed yet, ${it.message}") } }
    }

    /** Reads the house through the Philips Hue cloud, which also answers with the phone locked. */
    private suspend fun loadCloud(): Boolean = cloud.connected &&
        runCatching { hue.load(cloud) }.onFailure {
            AppLog.e("Hue", "cloud: could not read", it)
            if (it is java.io.IOException) NetworkLook.explain(context, "api.meethue.com", cloud.network)
        }.isSuccess

    /** The bridge can only answer over Wi‑Fi or Ethernet: on mobile data (away) it is not even tried. */
    fun onLocalNetwork(): Boolean {
        // The emulator reaches the home network through the PC (its own Wi‑Fi is fake): only for testing debug builds.
        if (com.cehome.app.BuildConfig.DEBUG && android.os.Build.HARDWARE == "ranchu") return true
        val caps = connectivity.getNetworkCapabilities(connectivity.activeNetwork) ?: return false
        return caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) || caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    /** Reads the bridge; if it no longer answers at its address, looks for it again (the router may have moved it). */
    private suspend fun loadHue(): Boolean {
        if (hueAnswers()) return true
        val known = bridge.ip ?: return false
        if (!bridge.pinned) return false // without its certificate there is no telling ours from another
        val found = runCatching { bridge.discover() }.getOrDefault(emptyList())
        val other = found.singleOrNull()?.ip?.takeIf { it != known } ?: return false
        bridge.moveTo(other)
        if (hueAnswers()) return true
        // Somebody else's bridge, on their Wi‑Fi (its certificate is not ours): ours is still where it was.
        if (bridge.paired) bridge.moveTo(known)
        return false
    }

    private fun listen() {
        // The stream being replaced closes with "canceled": that is not a failure, and reading the house again because of it
        // opened a new stream, which closed the old one again… every 3 s while Cehome was open (and the speakers blinked).
        val old = stream
        stream = null
        old?.cancel()
        var me: EventSource? = null
        me = hue.listen(
            onChange = { reload ->
                if (stream !== me) return@listen
                if (reload) refresh() else _state.update { it.copy(rooms = marked(hue.rooms())) }
            },
            onClosed = { error ->
                if (stream !== me) return@listen
                if (error != null) AppLog.i("Hue", "Event stream closed: $error")
                // While Cehome is on screen: a stream the bridge closed is simply reopened; one that failed (the phone left
                // the home Wi‑Fi, the bridge went away) means reading the house again, which picks Google Home if needed.
                if (started) scope.launch {
                    delay(3_000)
                    if (!started || stream !== me) return@launch
                    if (error == null && _state.value.lightsFrom == Source.HUE) listen() else refresh()
                }
            },
        )
        stream = me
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
        room.lamps.forEach { l -> patchLight(l.id) { it.copy(on = on) } }
        send {
            switchRoom(room, on)
        }
    }

    fun setRoomLevel(room: Room, level: Float) {
        val lamps = room.lamps.filter { it.level != null }
        lamps.forEach { l -> patchLight(l.id) { it.copy(level = level, on = level > 0.005f) } }
        // Light by light, never the room's group: the group would switch its plugs as well.
        sendLevel(room.id) {
            eachOf(lamps.filter { it.reachable }) { if (it.source == Source.HUE) hue.setLightLevel(it.id, level) else google.setLevel(it.id, level) }
        }
    }

    /** Choosing a colour also turns the light on. */
    fun setLightColor(light: Light, color: LightColor) {
        patchLight(light.id) { it.copy(on = true, color = color) }
        send { if (light.source == Source.HUE) hue.setColor(light.id, color) else googleColor(light, color) }
    }

    fun setRoomColor(room: Room, color: LightColor) {
        val lights = room.lamps.filter { it.reachable && (it.colors || (it.whites && color is LightColor.White)) }
        lights.forEach { l -> patchLight(l.id) { it.copy(on = true, color = color) } }
        send { eachOf(lights) { if (it.source == Source.HUE) hue.setColor(it.id, color) else googleColor(it, color) } }
    }

    private suspend fun googleColor(light: Light, color: LightColor) {
        google.setOn(light.id, true)
        google.setColor(light.id, color)
    }

    /** A room is switched light by light, all at once: one that fails does not stop the others. */
    private suspend fun eachOf(lights: List<Light>, order: suspend (Light) -> Unit) {
        val failed = coroutineScope { lights.map { async { runCatching { order(it) }.exceptionOrNull() } }.awaitAll() }.filterNotNull()
        failed.firstOrNull()?.let { throw it }
    }

    fun recall(scene: Scene) = send {
        recallScene(scene)
        // Only the bridge at home tells what the scene changed; from elsewhere the house is read again.
        if (_state.value.lightsFrom != Source.HUE) refresh() else _state.update { it.copy(rooms = marked(hue.rooms())) }
    }

    /** The bridge's "turn off in…" timer of a light or a room's group (at home only). */
    suspend fun timer(id: String): HueTimer? = runCatching { hue.timer(id) }.onFailure { AppLog.e("Timer", "could not read", it) }.getOrNull()

    /** Sets, changes or cancels (null) that timer; false if the bridge refused. */
    suspend fun setTimer(id: String, minutes: Int?): Boolean =
        runCatching { hue.setTimer(id, minutes) }.onFailure { AppLog.e("Timer", "could not set", it) }.isSuccess

    // --- The same commands, waited for (routines run them in order and need to know whether they worked) ---

    /** Every light of the room at once, never its plugs (and never the bridge's group, which holds the plugs too). */
    suspend fun switchRoom(room: Room, on: Boolean) = eachOf(room.lamps.filter { it.reachable }) { switchLight(it, on) }

    /** Every light of the house at once, never a plug: one that fails does not leave the ones of the other rooms on. */
    suspend fun allOff(rooms: List<Room>) = eachOf(rooms.flatMap { it.lamps }.filter { it.reachable }.distinctBy { it.id }) { switchLight(it, false) }

    suspend fun switchLight(light: Light, on: Boolean) =
        if (light.source == Source.HUE) hue.setLight(light.id, on) else google.setOn(light.id, on)

    /**
     * A routine's light step, all lights at once: [on] true or false switches them, null changes only those already on.
     * Brightness and colour go only to lights that can show them; the fade only through the bridge.
     */
    suspend fun applyLights(lights: List<Light>, on: Boolean?, level: Float?, color: LightColor?, fadeMs: Int) =
        eachOf(lights.filter { it.reachable && (on != null || it.on) }) { light ->
            val dim = level?.takeIf { light.level != null }
            val shade = color?.takeIf { light.colors || (light.whites && it is LightColor.White) }
            if (light.source == Source.HUE) hue.apply(light.id, on, dim, shade, fadeMs)
            else when {
                on == false -> google.setOn(light.id, false)
                else -> {
                    if (dim != null) google.setLevel(light.id, dim) else if (on == true) google.setOn(light.id, true)
                    if (shade != null) google.setColor(light.id, shade)
                }
            }
        }

    /** The volume of a speaker, a TV or a projector, waited for (0..1). */
    suspend fun setVolumeNow(media: Media, volume: Float) = google.setVolume(media.id, volume)

    // --- For the widget and the tiles: wait for the order, then show it (nobody else reads the house with Cehome closed) ---

    suspend fun switchRoomNow(room: Room, on: Boolean) {
        switchRoom(room, on)
        room.lamps.forEach { l -> patchLight(l.id) { it.copy(on = on) } }
    }

    suspend fun allOffNow(rooms: List<Room>) {
        allOff(rooms)
        rooms.flatMap { it.lamps }.forEach { l -> patchLight(l.id) { it.copy(on = false) } }
    }

    suspend fun switchLightNow(light: Light, on: Boolean) {
        switchLight(light, on)
        patchLight(light.id) { it.copy(on = on) }
    }

    suspend fun switchMediaNow(media: Media, on: Boolean) {
        google.setOn(media.id, on)
        _state.update { s -> s.copy(media = s.media.map { if (it.id == media.id) it.copy(on = on) else it }) }
    }

    /** A scene of the bridge, or (away) the same thing done light by light through Google Home. */
    suspend fun recallScene(scene: Scene) {
        if (!scene.id.startsWith(CACHED)) return hue.recallLightsOnly(scene.id, _state.value.rooms.flatMap { it.lights }.filter { it.asLight }.map { it.id }.toSet())
        val room = _state.value.rooms.firstOrNull { r -> r.scenes.any { it.id == scene.id } } ?: error("no room for ${scene.name}")
        val recipe = sceneCache.of(room.name).firstOrNull { it.name == scene.name } ?: error("no scene ${scene.name}")
        eachOf(room.lamps.filter { it.reachable }) { light ->
            val step = recipe.steps.firstOrNull { it.light == light.name } ?: return@eachOf
            when {
                !step.on -> google.setOn(light.id, false)
                step.level != null && light.level != null -> google.setLevel(light.id, step.level.coerceAtLeast(0.01f))
                else -> google.setOn(light.id, true)
            }
            val color = step.color
            if (step.on && color != null && (light.colors || (light.whites && color is LightColor.White))) google.setColor(light.id, color)
        }
    }

    /** Whoever switches a speaker better than Google Home (the Hub at home); null leaves it to Google. */
    var switcher: (Media) -> (suspend (Boolean) -> Boolean)? = { null }

    fun setMediaOn(media: Media, on: Boolean) {
        AppLog.i("Command", "${media.name}: ${if (on) "on" else "off"}${if (switcher(media) != null) ", to the Hub itself" else ""}")
        switcher(media)?.let { switch -> return send { check(switch(on)) { "${media.name} did not answer" } } }
        mediaOrders[media.id] = android.os.SystemClock.elapsedRealtime()
        _state.update { s -> s.copy(media = s.media.map { if (it.id == media.id) it.copy(on = on) else it }) }
        send { google.setOn(media.id, on) }
    }

    fun setVolume(media: Media, volume: Float) {
        mediaOrders[media.id] = android.os.SystemClock.elapsedRealtime()
        _state.update { s -> s.copy(media = s.media.map { if (it.id == media.id) it.copy(volume = volume) else it }) }
        sendLevel(media.id) {
            AppLog.i("Command", "${media.name}: volume ${(volume * 100).roundToInt()} %")
            google.setVolume(media.id, volume)
        }
    }
}
