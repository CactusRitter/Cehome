package com.cehome.app.spotify

import android.content.Context
import com.cehome.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

data class SpotifyDevice(val id: String, val name: String, val type: String, val active: Boolean, val volume: Int?)

data class NowPlaying(
    val playing: Boolean,
    val title: String,
    val artist: String,
    val artUrl: String?,
    val device: SpotifyDevice?,
    /** Where the song was when it was read, its length and the moment of the reading (to move the bar between readings). */
    val progressMs: Long = 0,
    val durationMs: Long = 0,
    val readAt: Long = 0,
    /** The playlist or album it plays from, when Spotify says. */
    val contextUri: String? = null,
)

data class Playlist(val uri: String, val name: String, val imageUrl: String?)

/** A song waiting in the queue. */
data class QueueTrack(val title: String, val artist: String, val artUrl: String?)

data class MusicState(
    val configured: Boolean = false,
    val signedIn: Boolean = false,
    val now: NowPlaying? = null,
    val devices: List<SpotifyDevice> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    /** What comes next, what was played last (playlists and albums) and the saved albums; empty when Spotify gives nothing. */
    val queue: List<QueueTrack> = emptyList(),
    val recent: List<Playlist> = emptyList(),
    val albums: List<Playlist> = emptyList(),
    val loading: Boolean = false,
)

/**
 * Spotify's Web API: what is playing and where, the speakers Spotify can play on (Spotify Connect, the Nest Audio
 * included), and the playlists. Playing needs Spotify Premium (César has it).
 */
class Spotify(context: Context, val auth: SpotifyAuth = SpotifyAuth(context, BuildConfig.SPOTIFY_CLIENT_ID), private val api: String = "https://api.spotify.com/v1") {
    private val http = OkHttpClient()
    /** Recent songs and saved albums are read once (and again with the playlists), not at every reading. */
    private var extrasRead = false

    private val _state = MutableStateFlow(MusicState(configured = auth.isConfigured, signedIn = auth.signedIn))
    val state: StateFlow<MusicState> = _state.asStateFlow()

    private suspend fun call(method: String, path: String, body: JSONObject? = null): JSONObject? = withContext(Dispatchers.IO) {
        val token = auth.accessToken() ?: run {
            _state.value = _state.value.copy(signedIn = false)
            // An order that nobody can take has failed: a routine must not count it as done.
            if (method != "GET") throw SpotifyException(401)
            return@withContext null
        }
        val request = Request.Builder().url(api + path).header("Authorization", "Bearer $token")
            .method(method, if (method == "GET") null else (body?.toString() ?: "").toRequestBody(JSON))
            .build()
        http.newCall(request).execute().use { r ->
            if (r.code == 204) return@withContext null
            if (!r.isSuccessful) throw SpotifyException(r.code)
            // A command on a Google Cast speaker answers 200 with a bare id (not JSON): the command worked, there is nothing to read.
            r.body.string().takeIf { it.isNotBlank() }?.let { text -> if (method == "GET") JSONObject(text) else runCatching { JSONObject(text) }.getOrNull() }
        }
    }

    /** When Spotify last said what plays. A reading that fails keeps what was known for [MEMORY]: a moment without network is not silence. */
    private var heardAt = 0L

    /** Reads what is playing, the speakers and (the first time) the playlists. */
    suspend fun refresh(withPlaylists: Boolean = _state.value.playlists.isEmpty()) {
        if (!auth.signedIn) { _state.value = MusicState(configured = auth.isConfigured, signedIn = false); return }
        _state.value = _state.value.copy(loading = true, signedIn = true)
        val known = _state.value
        val answer = runCatching { call("GET", "/me/player") }
        val player = answer.getOrNull()
        val clock = System.currentTimeMillis()
        if (answer.isSuccess) heardAt = clock
        val remember = clock - heardAt < MEMORY
        val devices = runCatching { call("GET", "/me/player/devices") }.map { it?.optJSONArray("devices").objects().map(::device) }
            .getOrElse { if (remember) known.devices else emptyList() }
        val playlists = if (withPlaylists) runCatching { call("GET", "/me/playlists?limit=50") }.map { answer ->
            answer?.optJSONArray("items").objects().map { Playlist(it.getString("uri"), it.optString("name"), it.optJSONArray("images").objects().firstOrNull()?.optString("url")) }
        }.getOrElse { known.playlists } else known.playlists
        val queue = if (answer.isFailure && remember) known.queue else if (player != null) runCatching { call("GET", "/me/player/queue") }.getOrNull()?.optJSONArray("queue").objects().take(30).map { t ->
            QueueTrack(t.optString("name"), t.optJSONArray("artists").objects().joinToString(", ") { it.optString("name") }, t.optJSONObject("album")?.optJSONArray("images").objects().lastOrNull()?.optString("url"))
        } else emptyList()
        // Needs a permission older sign-ins do not have: then Spotify answers 403 and the section is left out.
        val recent = if (withPlaylists || !extrasRead) runCatching { call("GET", "/me/player/recently-played?limit=40") }.getOrNull()?.optJSONArray("items").objects().mapNotNull { r ->
            val ctx = r.optJSONObject("context")?.optString("uri")?.takeIf { it.isNotEmpty() }
            val album = r.optJSONObject("track")?.optJSONObject("album")
            val list = playlists.firstOrNull { it.uri == ctx }
            when {
                list != null -> list
                album != null && (ctx == null || ctx.contains(":album:")) -> Playlist(album.optString("uri"), album.optString("name"), album.optJSONArray("images").objects().firstOrNull()?.optString("url"))
                else -> null
            }
        }.distinctBy { it.uri }.take(10) else _state.value.recent
        val albums = if (withPlaylists || !extrasRead) runCatching { call("GET", "/me/albums?limit=50") }.getOrNull()?.optJSONArray("items").objects().mapNotNull { it.optJSONObject("album") }.map {
            Playlist(it.optString("uri"), it.optString("name"), it.optJSONArray("images").objects().firstOrNull()?.optString("url"))
        } else _state.value.albums
        _state.value = _state.value.copy(
            now = if (answer.isFailure && remember) known.now else player?.let { p ->
                val item = p.optJSONObject("item")
                NowPlaying(
                    playing = p.optBoolean("is_playing"),
                    title = item?.optString("name").orEmpty(),
                    artist = item?.optJSONArray("artists").objects().joinToString(", ") { it.optString("name") }
                        .ifEmpty { item?.optJSONObject("show")?.optString("name").orEmpty() },
                    artUrl = (item?.optJSONObject("album") ?: item)?.optJSONArray("images").objects().firstOrNull()?.optString("url"),
                    device = p.optJSONObject("device")?.let(::device),
                    progressMs = p.optLong("progress_ms"),
                    durationMs = item?.optLong("duration_ms") ?: 0,
                    readAt = System.currentTimeMillis(),
                    contextUri = p.optJSONObject("context")?.optString("uri")?.takeIf { it.isNotEmpty() },
                )
            },
            devices = devices,
            playlists = playlists,
            queue = queue,
            recent = recent,
            albums = albums,
            loading = false,
        )
        extrasRead = true
    }

    private fun device(o: JSONObject) = SpotifyDevice(
        id = o.optString("id"),
        name = o.optString("name"),
        type = o.optString("type"),
        active = o.optBoolean("is_active"),
        volume = if (o.isNull("volume_percent")) null else o.optInt("volume_percent"),
    )

    private fun q(deviceId: String?) = deviceId?.let { "?device_id=" + URLEncoder.encode(it, "UTF-8") }.orEmpty()

    suspend fun play(deviceId: String? = null) { call("PUT", "/me/player/play" + q(deviceId)); refresh(false) }
    suspend fun pause() { call("PUT", "/me/player/pause"); refresh(false) }
    suspend fun next() { call("POST", "/me/player/next"); refresh(false) }
    suspend fun previous() { call("POST", "/me/player/previous"); refresh(false) }

    suspend fun seek(positionMs: Long) { call("PUT", "/me/player/seek?position_ms=${positionMs.coerceAtLeast(0)}"); refresh(false) }

    suspend fun volume(percent: Int) { call("PUT", "/me/player/volume?volume_percent=${percent.coerceIn(0, 100)}") }

    /** Moves the music to another speaker (and keeps it playing). */
    suspend fun transfer(deviceId: String) { call("PUT", "/me/player", JSONObject().put("device_ids", JSONArray().put(deviceId)).put("play", true)); refresh(false) }

    /** Plays a playlist (or album) on a speaker found by name (routines) or id. */
    suspend fun playContext(uri: String, deviceId: String?) {
        call("PUT", "/me/player/play" + q(deviceId), JSONObject().put("context_uri", uri))
        refresh(false)
    }

    /** The id of the speaker called [name] right now (Spotify gives speakers new ids now and then). */
    suspend fun deviceNamed(name: String): String? {
        refresh(false)
        return _state.value.devices.firstOrNull { it.name.equals(name, ignoreCase = true) }?.id
    }

    fun signedOut() { auth.signOut(); _state.value = MusicState(configured = auth.isConfigured, signedIn = false) }
    fun signedIn() { _state.value = _state.value.copy(signedIn = true) }

    companion object {
        private val JSON = "application/json".toMediaType()
        private const val MEMORY = 60_000L
    }
}

class SpotifyException(val code: Int) : Exception("Spotify answered $code")

internal fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
