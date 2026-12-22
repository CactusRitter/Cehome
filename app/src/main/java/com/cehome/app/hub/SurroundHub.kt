package com.cehome.app.hub

import android.content.Context
import com.ce.kit.log.AppLog
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

enum class HubLink { NOT_SET_UP, CONNECTING, CONNECTED, UNREACHABLE }

data class HubState(
    /** The switch in Connections: off, Cehome does not look for the Hub, nor connect, nor show anything of it. */
    val enabled: Boolean = false,
    val link: HubLink = HubLink.NOT_SET_UP,
    val name: String = "",
    val on: Boolean? = null,
    val sources: List<HubSource> = emptyList(),
    val mode: HubMode? = null,
    /** As the Hub writes it, such as "Dolby Music (PCM 2.0)". */
    val format: String? = null,
    val volumes: Map<Int, HubMessage.Volume> = emptyMap(),
    /** The advanced settings read so far, by setting and input or speaker (0 for the whole Hub). */
    val settings: Map<Pair<HubSetting, Int>, Int> = emptyMap(),
    /** The speakers the Hub is paired with; null until read. */
    val paired: List<HubPaired>? = null,
    val versions: Map<String, String> = emptyMap(),
    val remote: HubMessage.Remote? = null,
    val curves: List<HubCurve> = emptyList(),
    /** The filters of each curve by their place in it, once read; a null filter is of a kind Cehome does not know. */
    val filters: Map<Int, Map<Int, HubFilter?>> = emptyMap(),
    /** The speaker with the test tone on. */
    val testing: HubSpeaker? = null,
    /** Your own names for the inputs, by the Hub's number. */
    val names: Map<Int, String> = emptyMap(),
    /** The highest volume Cehome sends. */
    val limit: Int = DEFAULT_LIMIT,
) {
    val source: HubSource? get() = sources.firstOrNull { it.active }
    val volume: HubMessage.Volume? get() = source?.let { volumes[it.index] }
    val ready: Boolean get() = link == HubLink.CONNECTED && on != false

    fun setting(setting: HubSetting, id: Int = 0): Int? = settings[setting to id]

    fun curveOf(speaker: HubSpeaker): HubCurve? = curves.firstOrNull { speaker.code in it.channels }

    fun nameOf(source: HubSource): String = names[source.index] ?: source.name

    companion object { const val DEFAULT_LIMIT = 30 }
}

/**
 * The Platin Surround Hub X at home: input, volume and sound mode over its open control port. One connection while
 * Cehome is on screen; the Hub tells every connected app what changes, except the remote's power button and volume.
 */
class SurroundHub(context: Context, private val scope: CoroutineScope, private val atHome: () -> Boolean) {
    private val prefs = context.getSharedPreferences("surround_hub", Context.MODE_PRIVATE)
    private val finder = HubFinder(context)

    private fun savedState() = HubState(
        enabled = enabled,
        link = if (!enabled || ip == null) HubLink.NOT_SET_UP else HubLink.CONNECTING,
        name = prefs.getString(KEY_NAME, "").orEmpty(),
        names = prefs.all.filterKeys { it.startsWith(KEY_SOURCE) }.mapNotNull { (k, v) -> k.removePrefix(KEY_SOURCE).toIntOrNull()?.let { it to v.toString() } }.toMap(),
        limit = prefs.getInt(KEY_LIMIT, HubState.DEFAULT_LIMIT),
    )

    private val _state = MutableStateFlow(savedState())
    val state: StateFlow<HubState> = _state.asStateFlow()

    val ip: String? get() = prefs.getString(KEY_IP, null)

    /** Off by default: it is César's Hub. Without a saved choice, a phone that already knows the Hub keeps it on. */
    val enabled: Boolean get() = if (prefs.contains(KEY_ENABLED)) prefs.getBoolean(KEY_ENABLED, false) else ip != null

    /** Another only in the tests. */
    internal var port = HubProtocol.PORT

    private var job: Job? = null
    @Volatile private var socket: Socket? = null
    private val writing = Mutex()

    /**
     * Whether the Hub is on the line now. [HubState.link] is for the screen: it still says connected after hanging up, so
     * coming back to Cehome does not blink. Routines, which run with Cehome closed, must not believe it.
     */
    @Volatile var connected = false
        private set

    /** A routine is giving it orders: leaving the screen then does not hang up, the routine does when it is done. */
    @Volatile var inUse = false

    /** Connects and waits until the Hub has said how it is (what is known from before may be old); false if it does not answer. */
    suspend fun connect(): Boolean {
        start()
        if (withTimeoutOrNull(20_000) { while (!connected) delay(100) } == null) return false
        delay(1_000) // the questions of readAll and their answers
        return connected
    }

    /** Waits a little for something the Hub is about to say; false if it does not. */
    suspend fun known(what: (HubState) -> Boolean): Boolean = withTimeoutOrNull(5_000) { state.first(what) } != null

    /** The volume to go back to after silence, by input. */
    private val beforeSilence = HashMap<Int, Int>()

    fun start() {
        if (!enabled || ip == null || job?.isActive == true) return
        job = scope.launch(Dispatchers.IO) { stayConnected() }
    }

    fun stop() {
        val listening = job
        job = null
        val sounding = tone?.takeIf { it.isActive }
        if (sounding == null && !moving.isLocked) {
            listening?.cancel()
            close()
            return
        }
        // The tone is silenced, and two speakers changing places get there, before hanging up.
        val s = socket
        scope.launch {
            if (sounding != null) withTimeoutOrNull(1_000) { sounding.cancelAndJoin() }
            withTimeoutOrNull(15_000) { moving.withLock { } }
            listening?.cancel()
            if (job == null) close() else runCatching { s?.close() }
        }
    }

    /** Looks for the Hub and remembers it; false if none answers. */
    suspend fun search(): Boolean {
        val hub = finder.find() ?: return false
        stop()
        remember(hub)
        start()
        return true
    }

    /** For a backup: what Cehome keeps about the Hub (where it is, its name, the names of its inputs, the volume limit). The curves live in the Hub itself. */
    fun exportValues(): org.json.JSONObject = com.ce.kit.backup.PrefsBackup.export(prefs)

    /** Brings back what a backup kept about the Hub, in place of what is here, and connects again if it can. */
    fun restoreValues(values: org.json.JSONObject) {
        stop()
        prefs.edit().clear().apply()
        com.ce.kit.backup.PrefsBackup.importChecked(prefs, values) { savedState() }
        _state.value = savedState()
        start()
    }

    /** The switch: on connects (if the Hub is known); off hangs up and the Hub disappears from the app. What was saved stays. */
    fun setEnabled(on: Boolean) {
        prefs.edit().putBoolean(KEY_ENABLED, on).apply()
        if (on) {
            _state.value = savedState()
            start()
        } else {
            stop()
            _state.value = savedState()
        }
    }

    fun forget() {
        stop()
        val on = enabled
        prefs.edit().clear().putBoolean(KEY_ENABLED, on).apply()
        _state.value = savedState()
    }

    private fun remember(hub: FoundHub) {
        prefs.edit().putString(KEY_IP, hub.ip).putString(KEY_NAME, hub.name).apply()
        _state.update { it.copy(link = HubLink.CONNECTING, name = hub.name) }
    }

    fun rename(source: Int, name: String) {
        val clean = name.trim()
        prefs.edit().apply { if (clean.isEmpty()) remove(KEY_SOURCE + source) else putString(KEY_SOURCE + source, clean) }.apply()
        _state.update { it.copy(names = if (clean.isEmpty()) it.names - source else it.names + (source to clean)) }
    }

    fun setLimit(limit: Int) {
        prefs.edit().putInt(KEY_LIMIT, limit).apply()
        _state.update { it.copy(limit = limit) }
    }

    // --- The connection ---

    private suspend fun stayConnected() {
        var fails = 0
        while (currentCoroutineContext().isActive) {
            val address = ip ?: return
            if (atHome()) {
                if (fails > 0) _state.update { if (it.link == HubLink.CONNECTED) it.copy(link = HubLink.CONNECTING) else it }
                val worked = runCatching { listen(address) }.onFailure { if (fails == 0) AppLog.i("Hub", "connection: ${it.message}") }.getOrDefault(false)
                fails = if (worked) 1 else fails + 1
                // The router may have given it another address: look for it once, then only now and then.
                if (!worked && fails % 5 == 1) finder.find()?.takeIf { it.ip != address }?.let { remember(it); fails = 0 }
            } else fails = 2
            if (fails > 1) _state.update { it.copy(link = HubLink.UNREACHABLE) }
            delay(if (fails <= 1) 1_000 else 6_000)
        }
    }

    /** Connects, reads everything once and follows the changes until the connection ends. True if it got to talk. */
    private suspend fun listen(address: String): Boolean {
        val splitter = HubProtocol.Splitter()
        var talked = false
        val s = Socket()
        socket = s
        try {
            s.connect(InetSocketAddress(address, port), 3_000)
            s.tcpNoDelay = true
            s.keepAlive = true
            val asking = scope.launch { runCatching { readAll() } }
            try {
                val buffer = ByteArray(4096)
                while (true) {
                    val n = s.getInputStream().read(buffer)
                    if (n < 0) break
                    for (body in splitter.add(buffer, n)) HubProtocol.parse(body)?.let { talked = true; heard(it) }
                }
            } finally {
                asking.cancel()
            }
        } catch (e: java.io.IOException) {
            if (!talked) throw e
        } finally {
            runCatching { s.close() }
            if (socket === s) close()
        }
        return talked
    }

    private val line = Any()

    private fun close() = synchronized(line) {
        runCatching { socket?.close() }
        socket = null
        connected = false
    }

    /** The lists that come one frame at a time, until they are whole. */
    private val arriving = ConcurrentHashMap<Int, Map<Int, HubFilter?>>()
    @Volatile private var pairing = emptyList<HubPaired>()
    /** How many times the whole list of speakers has come. */
    @Volatile private var pairedLists = 0

    private fun heard(message: HubMessage) {
        val before = _state.value.source?.index
        when (message) {
            is HubMessage.Filter -> arriving.merge(message.curve, mapOf(message.index to message.filter)) { a, b -> a + b }
            is HubMessage.Paired -> pairing = pairing + message.speaker
            is HubMessage.Setting -> answered += message.setting to message.id
            else -> Unit
        }
        _state.update { s ->
            when (message) {
                is HubMessage.Filter, is HubMessage.Paired -> s
                is HubMessage.PairedEnd -> s.copy(paired = pairing.distinctBy { it.number })
                is HubMessage.Versions -> s.copy(versions = message.parts)
                is HubMessage.Remote -> s.copy(remote = message)
                is HubMessage.Curves -> s.copy(curves = message.list)
                is HubMessage.Sources -> s.copy(sources = message.list)
                is HubMessage.Power -> s.copy(on = message.on)
                is HubMessage.Mode -> s.copy(mode = HubMode.of(message.code))
                is HubMessage.Format -> s.copy(format = message.text)
                is HubMessage.Volume -> s.copy(volumes = s.volumes + (message.source to message))
                is HubMessage.Setting -> s.copy(settings = s.settings + ((message.setting to message.id) to message.value))
            }.copy(link = HubLink.CONNECTED)
        }
        if (message is HubMessage.PairedEnd) pairedLists++
        synchronized(line) { if (socket != null) connected = true }
        val now = _state.value.source?.index
        if (now != null && now != before) scope.launch { runCatching { send(HubProtocol.askVolume(now)) } }
    }

    /** Reads what the Hub does not announce by itself (its power) and the rest, gently. */
    suspend fun readAll() {
        for (ask in listOf(HubProtocol.askPower(), HubProtocol.askSources(), HubProtocol.askMode(), HubProtocol.askFormat())) {
            send(ask)
            delay(80)
        }
        _state.value.source?.let { send(HubProtocol.askVolume(it.index)) }
    }

    /** The settings the Hub has answered since they were last asked for. */
    private val answered: MutableSet<Pair<HubSetting, Int>> = ConcurrentHashMap.newKeySet()

    /**
     * Reads the advanced settings, those of the input in use among them; only their own screens ask. One question at a
     * time: the Hub loses some when many come together, so it is asked again for what did not come.
     */
    suspend fun readSettings() {
        val source = _state.value.source?.index
        val groups = listOf(HubGroup.FRONT, HubGroup.CENTER, HubGroup.SURROUND)
        val wanted = listOfNotNull(source?.let { HubSetting.DELAY to it }, source?.let { HubSetting.GAIN to it }) +
            HubSpeaker.entries.flatMap { listOf(HubSetting.DISTANCE to it.code, HubSetting.LEVEL to it.code) } +
            groups.flatMap { group -> listOf(HubSetting.HIGH_PASS, HubSetting.LOW_PASS, HubSetting.BASS, HubSetting.ROOM).map { it to group.code } } +
            listOf(HubSetting.BASS to HubGroup.EFFECTS.code, HubSetting.CROSSOVER_FREE to 0, HubSetting.MAX_VOLUME to 0, HubSetting.BAR to 0)
        answered.removeAll(wanted.toSet())
        repeat(3) {
            for (one in wanted.filter { it !in answered }) {
                send(HubProtocol.ask(one.first, one.second))
                for (wait in 1..15) { delay(20); if (one in answered) break }
            }
        }
        pairing = emptyList()
        for (ask in listOf(HubProtocol.askPaired(), HubProtocol.askVersions(), HubProtocol.askRemote())) {
            send(ask)
            delay(200)
        }
    }

    private suspend fun send(bytes: ByteArray) = withContext(Dispatchers.IO) {
        writing.withLock {
            val s = socket ?: throw java.io.IOException("not connected")
            s.getOutputStream().write(bytes)
        }
    }

    // --- Orders: what the screen shows is always the Hub's own answer, which comes at once ---

    /** False if the order could not be sent or the Hub did not do it. */
    private suspend fun order(bytes: ByteArray, done: (HubState) -> Boolean): Boolean {
        if (runCatching { send(bytes) }.onFailure { AppLog.e("Hub", "order failed", it) }.isFailure) return false
        repeat(20) {
            if (done(_state.value)) return true
            delay(100)
        }
        AppLog.i("Hub", "the Hub did not confirm an order")
        return false
    }

    suspend fun choose(source: HubSource): Boolean =
        source in _state.value.sources && order(HubProtocol.setSource(source.index)) { it.source?.index == source.index }

    /** Switched on, the Hub takes some seconds to answer again: then everything is read once more. */
    suspend fun setPower(on: Boolean): Boolean {
        val done = order(HubProtocol.setPower(on)) { it.on == on }
        if (done && on) scope.launch { delay(10_000); runCatching { readAll() } }
        return done
    }

    suspend fun setMode(mode: HubMode): Boolean = order(HubProtocol.setMode(mode)) { it.mode == mode }

    suspend fun set(setting: HubSetting, id: Int, value: Int): Boolean {
        val v = value.coerceIn(setting.range)
        return order(HubProtocol.set(setting, id, v)) { it.setting(setting, id) == v }
    }

    private val moving = Mutex()

    /**
     * Two speakers change places. The Hub does not confirm the moves and goes quiet for some 5 s while it
     * does them, so the list is asked for until it is right. If it is not, or the connection broke, the same two moves are
     * sent again: no place is left empty. The
     * distance, the level and the curve belong to the place and stay there.
     */
    suspend fun swap(one: HubSpeaker, other: HubSpeaker): Boolean = moving.withLock {
        fun at(place: HubSpeaker) = _state.value.paired.orEmpty().filter { it.channel == place.code }
        val first = at(one).singleOrNull()?.number ?: return@withLock false
        val second = at(other).singleOrNull()?.number ?: return@withLock false
        tone?.cancelAndJoin()
        fun swapped() = at(other).map { it.number } == listOf(first) && at(one).map { it.number } == listOf(second)
        // Long enough for the Wi‑Fi to come back.
        val done = withTimeoutOrNull(40_000) {
            while (!runCatching {
                send(HubProtocol.place(first, other))
                delay(300)
                send(HubProtocol.place(second, one))
                delay(300)
                (1..6).any { readPaired() && swapped() }
            }.onFailure { if (it is CancellationException) throw it }.getOrDefault(false)) delay(2_000)
            true
        } == true
        if (!done) AppLog.i("Hub", "two speakers could not change places")
        done
    }

    private suspend fun readPaired(): Boolean {
        val before = pairedLists
        pairing = emptyList()
        send(HubProtocol.askPaired())
        for (wait in 1..20) { delay(100); if (pairedLists != before) return true }
        return false
    }

    // --- The equalizer: one change at a time, and then the curve is read again ---

    private val equalizing = Mutex()

    /** Reads every curve with its filters. */
    suspend fun readEqualizer() = equalizing.withLock {
        send(HubProtocol.askCurves())
        for (wait in 1..20) { if (_state.value.curves.isNotEmpty()) break; delay(100) }
        readFilters(_state.value.curves.map { it.id })
    }

    private suspend fun readFilters(curves: List<Int>) {
        curves.forEach { arriving.remove(it) }
        // An empty curve does not answer, and neither does a question the Hub loses: asked twice, and after a moment
        // what has not come is not there.
        repeat(2) {
            for (curve in curves) {
                send(HubProtocol.askFilters(curve))
                delay(150)
            }
        }
        delay(300)
        _state.update { s -> s.copy(filters = s.filters + curves.associateWith { arriving[it].orEmpty() }) }
    }

    /** Puts [filter] in its place of the curve (a new one in the first free place) and switches the curve on. */
    suspend fun setFilter(curve: Int, index: Int?, filter: HubFilter): Boolean = changeCurve(curve) {
        val place = index ?: (0 until MAX_FILTERS).firstOrNull { it !in _state.value.filters[curve].orEmpty() } ?: return@changeCurve false
        send(HubProtocol.setFilter(curve, place, filter))
        delay(200)
        readFilters(listOf(curve))
        val done = _state.value.filters[curve]?.get(place) == filter
        if (done) send(HubProtocol.setCurve(curve, true))
        done
    }

    /** Removes one filter; a curve without any is switched off. */
    suspend fun deleteFilter(curve: Int, index: Int): Boolean = changeCurve(curve) {
        send(HubProtocol.deleteFilter(curve, index))
        delay(200)
        readFilters(listOf(curve))
        val left = _state.value.filters[curve].orEmpty()
        if (left.isEmpty()) send(HubProtocol.setCurve(curve, false))
        index !in left
    }

    suspend fun setCurve(curve: Int, on: Boolean): Boolean =
        order(HubProtocol.setCurve(curve, on)) { s -> s.curves.any { it.id == curve && it.active == on } }

    private suspend fun changeCurve(curve: Int, change: suspend () -> Boolean): Boolean = equalizing.withLock {
        runCatching {
            val done = change()
            send(HubProtocol.setHeadroom(curve, HubFilter.headroom(_state.value.filters[curve].orEmpty().values.filterNotNull())))
            done
        }.onFailure { AppLog.e("Hub", "equalizer", it) }.getOrDefault(false)
    }

    private var tone: Job? = null

    /** The test tone in one speaker, and silence again by itself; asked again while it sounds, it stops. */
    fun testTone(speaker: HubSpeaker) {
        val before = tone
        val again = _state.value.testing == speaker
        tone = scope.launch {
            before?.cancelAndJoin()
            if (again) return@launch
            try {
                send(HubProtocol.testTone(speaker, true))
                _state.update { it.copy(testing = speaker) }
                delay(TONE_MILLIS)
            } catch (e: java.io.IOException) {
                AppLog.i("Hub", "test tone: ${e.message}")
            } finally {
                withContext(NonCancellable) {
                    // Never left sounding: if the connection broke, again when it is back.
                    for (attempt in 1..10) {
                        if (runCatching { send(HubProtocol.testTone(speaker, false)) }.isSuccess) break
                        delay(1_000)
                    }
                    _state.update { it.copy(testing = null) }
                }
            }
        }
    }

    fun stopTone() { tone?.cancel() }

    /** Sets the volume of the input in use, never above the limit; an input locked in Platin's app is left alone. */
    suspend fun setVolume(volume: Int): Boolean {
        val now = _state.value
        val source = now.source?.index ?: return false
        if (now.volumes[source]?.locked != false) return false
        val value = volume.coerceIn(0, now.limit)
        return order(HubProtocol.setVolume(source, value)) { it.volumes[source]?.value == value }
    }

    /** Frees an input locked to a volume in Platin's app, at the volume it had (or the limit, if lower). */
    suspend fun unlock(): Boolean {
        val volume = _state.value.volume ?: return false
        return order(HubProtocol.setVolume(volume.source, volume.value.coerceAtMost(_state.value.limit))) { it.volumes[volume.source]?.locked == false }
    }

    /** Silence is volume 0, and back to the volume there was. */
    suspend fun toggleSilence(): Boolean {
        val volume = _state.value.volume ?: return false
        if (volume.value > 0) {
            beforeSilence[volume.source] = volume.value
            return setVolume(0)
        }
        return setVolume(beforeSilence[volume.source] ?: return false)
    }

    /** Whether silence can be undone (Cehome knows the volume there was). */
    fun canUnsilence(): Boolean = _state.value.source?.let { it.index in beforeSilence } == true

    companion object {
        /** As many filters per curve as were tried on the Hub. */
        const val MAX_FILTERS = 6
        private const val TONE_MILLIS = 4_000L
        private const val KEY_IP = "ip"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_NAME = "name"
        private const val KEY_SOURCE = "source_"
        private const val KEY_LIMIT = "limit"
    }
}
