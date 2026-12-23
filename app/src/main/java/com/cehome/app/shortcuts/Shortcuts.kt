package com.cehome.app.shortcuts

import android.content.Context
import com.ce.kit.log.AppLog
import com.cehome.app.CehomeApp
import com.cehome.app.home.HomeState
import com.cehome.app.routines.RoutineRunner
import com.cehome.app.ui.devices
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject

/** Something the widget or a Quick Settings tile can switch: [key] is a device's stable key. */
data class Shortcut(val key: String, val name: String, val on: Boolean, val plug: Boolean = false)

/**
 * What the widget and the tiles show and do. They draw from a small copy of the house saved at every change (they are
 * drawn with Cehome closed, when the house has not been read), and a tap reads the house and gives the order.
 */
object Shortcuts {
    private const val KEY = "devices"

    /** Bumped at every change: the widget on screen redraws with it. */
    val changes = MutableStateFlow(0)

    /** The keys being switched right now, and the ones whose last order failed. */
    val busy = MutableStateFlow(emptySet<String>())
    val failed = MutableStateFlow(emptySet<String>())

    const val ALL_OFF = "all_off"
    const val ROUTINE = "rt:"

    private fun prefs(context: Context) = context.getSharedPreferences("shortcuts", Context.MODE_PRIVATE)

    private fun all(context: Context): List<Shortcut> = runCatching {
        val list = JSONArray(prefs(context).getString(KEY, "[]"))
        (0 until list.length()).map { i -> list.getJSONObject(i).let { Shortcut(it.getString("key"), it.getString("name"), it.getBoolean("on"), it.optBoolean("plug")) } }
    }.getOrDefault(emptyList())

    /** The favourites in their order; while there are none (or none answers), the rooms. */
    fun items(context: Context): List<Shortcut> {
        val saved = all(context)
        val favorites = (context.applicationContext as CehomeApp).settings.state.value.favorites
        return favorites.mapNotNull { key -> saved.firstOrNull { it.key == key } }.ifEmpty { saved.filter { it.key.startsWith("r:") } }
    }

    fun favorite(context: Context, index: Int): Shortcut? {
        val saved = all(context)
        val favorites = (context.applicationContext as CehomeApp).settings.state.value.favorites
        return favorites.mapNotNull { key -> saved.firstOrNull { it.key == key } }.getOrNull(index)
    }

    /** How many lights are on, and how many there are (plugs apart). */
    fun lights(context: Context): Pair<Int, Int> = all(context).filter { it.key.startsWith("l:") && !it.plug }.let { list -> list.count { it.on } to list.size }

    fun anyLightOn(context: Context): Boolean = all(context).any { it.key.startsWith("r:") && it.on }

    /** Saves what the house looks like and redraws the widgets. */
    suspend fun publish(context: Context, state: HomeState) {
        if (state.loading || state.rooms.isEmpty()) return
        // Away from home or without Google Home some speakers are missing: keep the ones already known.
        val kept = if (state.media.isEmpty()) all(context).filter { it.key.startsWith("m:") } else emptyList()
        val list = state.devices().map { Shortcut(it.stable, it.name, it.on, it.plug) } + kept
        val json = JSONArray(list.map { JSONObject().put("key", it.key).put("name", it.name).put("on", it.on).put("plug", it.plug) }).toString()
        prefs(context).edit().putString(KEY, json).apply()
        redraw(context)
    }

    suspend fun redraw(context: Context) {
        changes.value++
        updateWidgets(context)
    }

    /** A tap: switches a device, turns every light off or runs a manual routine. */
    suspend fun tap(context: Context, key: String) {
        val app = context.applicationContext as CehomeApp
        if (key in busy.value) return
        busy.value += key
        failed.value -= key
        redraw(context)
        val ok = runCatching {
            when {
                key == ALL_OFF -> {
                    val house = app.home.loadLights()
                    check(house.lightsFrom != null) { "house unreachable" }
                    app.home.allOffNow(house.rooms.filter { it.anyOn })
                }
                key.startsWith(ROUTINE) -> check(RoutineRunner.byHand(context, key.removePrefix(ROUTINE)))
                else -> {
                    val state = if (key.startsWith("m:")) app.home.loadNow() else app.home.loadLights()
                    val device = state.devices().firstOrNull { it.stable == key } ?: error("not found: $key")
                    val id = device.key.drop(2)
                    when (device.key.first()) {
                        'r' -> app.home.switchRoomNow(state.rooms.first { it.id == id }, !device.on)
                        'l' -> app.home.switchLightNow(state.rooms.flatMap { it.lights }.first { it.id == id }, !device.on)
                        else -> app.home.switchMediaNow(state.media.first { it.id == id }, !device.on)
                    }
                }
            }
        }.onFailure { AppLog.e("Shortcuts", "$key failed", it) }.isSuccess
        busy.value -= key
        if (!ok) failed.value += key
        publish(context, app.home.state.value)
        redraw(context)
    }

    /** The manual routines, offered in the widget. */
    fun routines(context: Context): List<Shortcut> = (context.applicationContext as CehomeApp).routines.routines.value
        .filter { it.manual && it.steps.isNotEmpty() }
        .map { Shortcut(ROUTINE + it.id, it.name, false) }
}
