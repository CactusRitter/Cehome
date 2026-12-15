package com.cehome.app.shortcuts

import android.content.Context
import com.ce.kit.log.AppLog
import com.cehome.app.CehomeApp
import com.cehome.app.spotify.MusicState
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject

/** What the music widget and tiles show: a small copy of what plays, saved at every change (they draw with Cehome closed). */
data class MusicSnapshot(val signedIn: Boolean, val playing: Boolean, val title: String, val artist: String, val artUrl: String?, val device: String)

object MusicShortcuts {
    const val TOGGLE = "toggle"
    const val NEXT = "next"
    const val PREVIOUS = "previous"
    const val VOLUME_UP = "volume_up"
    const val VOLUME_DOWN = "volume_down"

    /** Bumped at every change: the music widget on screen redraws with it. */
    val changes = MutableStateFlow(0)
    val busy = MutableStateFlow(false)
    val failed = MutableStateFlow(false)

    private fun prefs(context: Context) = context.getSharedPreferences("music", Context.MODE_PRIVATE)

    fun snapshot(context: Context): MusicSnapshot = runCatching {
        val o = JSONObject(prefs(context).getString("now", null) ?: return@runCatching EMPTY)
        MusicSnapshot(o.getBoolean("in"), o.getBoolean("playing"), o.optString("title"), o.optString("artist"), o.optString("art").takeIf { it.isNotEmpty() }, o.optString("device"))
    }.getOrDefault(EMPTY)

    private val EMPTY = MusicSnapshot(false, false, "", "", null, "")

    suspend fun publish(context: Context, state: MusicState) {
        val now = state.now
        val json = JSONObject().put("in", state.signedIn).put("playing", now?.playing == true).put("title", now?.title.orEmpty())
            .put("artist", now?.artist.orEmpty()).put("art", now?.artUrl.orEmpty()).put("device", now?.device?.name.orEmpty()).toString()
        if (prefs(context).getString("now", null) == json) return
        prefs(context).edit().putString("now", json).apply()
        redraw(context)
    }

    suspend fun redraw(context: Context) {
        changes.value++
        updateMusicWidgets(context)
    }

    /** A tap on the widget or a tile: reads what plays now, gives the order and saves the new state. */
    suspend fun act(context: Context, action: String) {
        val app = context.applicationContext as CehomeApp
        if (busy.value) return
        busy.value = true
        failed.value = false
        redraw(context)
        val ok = runCatching {
            val spotify = app.spotify
            spotify.refresh(false)
            val state = spotify.state.value
            val now = state.now
            when (action) {
                TOGGLE -> if (now?.playing == true) spotify.pause() else spotify.play(now?.device?.id ?: state.devices.firstOrNull()?.id)
                NEXT -> spotify.next()
                PREVIOUS -> spotify.previous()
                VOLUME_UP, VOLUME_DOWN -> now?.device?.volume?.let {
                    spotify.volume(it + if (action == VOLUME_UP) 10 else -10)
                    spotify.refresh(false)
                }
            }
        }.onFailure { AppLog.e("Music", "$action failed", it) }.isSuccess
        busy.value = false
        failed.value = !ok
        publish(context, app.spotify.state.value)
        redraw(context)
    }
}
