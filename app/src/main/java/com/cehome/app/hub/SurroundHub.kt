package com.cehome.app.hub

import android.content.Context
import com.ce.kit.log.AppLog
import java.net.InetSocketAddress
import java.net.Socket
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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

enum class HubLink { NOT_SET_UP, CONNECTING, CONNECTED, UNREACHABLE }

data class HubState(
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

    private val _state = MutableStateFlow(
        HubState(
            link = if (ip == null) HubLink.NOT_SET_UP else HubLink.CONNECTING,
            name = prefs.getString(KEY_NAME, "").orEmpty(),
            names = prefs.all.filterKeys { it.startsWith(KEY_SOURCE) }.mapNotNull { (k, v) -> k.removePrefix(KEY_SOURCE).toIntOrNull()?.let { it to v.toString() } }.toMap(),
            limit = prefs.getInt(KEY_LIMIT, HubState.DEFAULT_LIMIT),
        ),
    )
    val state: StateFlow<HubState> = _state.asStateFlow()

    val ip: String? get() = prefs.getString(KEY_IP, null)

    private var job: Job? = null
    @Volatile private var socket: Socket? = null
    private val writing = Mutex()

    /** The volume to go back to after silence, by input. */
    private val beforeSilence = HashMap<Int, Int>()

    fun start() {
        if (ip == null || job?.isActive == true) return
        job = scope.launch(Dispatchers.IO) { stayConnected() }
    }

    fun stop() {
        val listening = job
        job = null
        val sounding = tone?.takeIf { it.isActive }
        if (sounding == null) {
            listening?.cancel()
            close()
            return
        }
        // The tone is silenced before hanging up.
        val s = socket
        scope.launch {
            withTimeoutOrNull(1_000) { sounding.cancelAndJoin() }
            listening?.cancel()
            runCatching { s?.close() }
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

    fun forget() {
        stop()
        prefs.edit().clear().apply()
        _state.value = HubState()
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
            s.connect(InetSocketAddress(address, HubProtocol.PORT), 3_000)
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
            if (socket === s) socket = null
        }
        return talked
    }

    private fun close() {
        runCatching { socket?.close() }
        socket = null
    }

    private fun heard(message: HubMessage) {
        val before = _state.value.source?.index
        _state.update { s ->
            when (message) {
                is HubMessage.Sources -> s.copy(sources = message.list)
                is HubMessage.Power -> s.copy(on = message.on)
                is HubMessage.Mode -> s.copy(mode = HubMode.of(message.code))
                is HubMessage.Format -> s.copy(format = message.text)
                is HubMessage.Volume -> s.copy(volumes = s.volumes + (message.source to message))
                is HubMessage.Setting -> s.copy(settings = s.settings + ((message.setting to message.id) to message.value))
            }.copy(link = HubLink.CONNECTED)
        }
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

    /** Reads the advanced settings, those of the input in use among them; only their own screen asks. */
    suspend fun readSettings() {
        val source = _state.value.source?.index
        val asks = listOfNotNull(source?.let { HubProtocol.ask(HubSetting.DELAY, it) }, source?.let { HubProtocol.ask(HubSetting.GAIN, it) }) +
            HubSpeaker.entries.flatMap { listOf(HubProtocol.ask(HubSetting.DISTANCE, it.code), HubProtocol.ask(HubSetting.LEVEL, it.code)) } +
            listOf(HubProtocol.ask(HubSetting.MAX_VOLUME), HubProtocol.ask(HubSetting.BAR))
        for (ask in asks) {
            send(ask)
            delay(80)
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

    private companion object {
        const val TONE_MILLIS = 4_000L
        const val KEY_IP = "ip"
        const val KEY_NAME = "name"
        const val KEY_SOURCE = "source_"
        const val KEY_LIMIT = "limit"
    }
}
