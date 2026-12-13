package com.cehome.app.routines

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

enum class Trigger { ARRIVE, LEAVE }

/** One step of a routine. Rooms and scenes are kept by name: the same in the Hue Bridge and in Google Home. */
sealed interface Action {
    data object AllOff : Action
    data class RoomOn(val room: String, val scene: String? = null) : Action
    data class RoomOff(val room: String) : Action
    /** Play a Spotify playlist (or album) on a speaker. */
    data class Music(val uri: String, val title: String, val device: String) : Action
    data object MusicPause : Action
}

data class Routine(val trigger: Trigger, val enabled: Boolean = false, val actions: List<Action> = emptyList())

/** Where home is (the centre of the circle the phone enters and leaves) and how big the circle is, in metres. */
data class HomePlace(val latitude: Double, val longitude: Double, val radius: Float = 150f)

/** The two routines (arriving home, leaving home) and the place of home, kept in SharedPreferences as JSON. */
class RoutineStore(context: Context) {
    private val prefs = context.getSharedPreferences("routines", Context.MODE_PRIVATE)

    private val _routines = MutableStateFlow(readRoutines())
    val routines: StateFlow<List<Routine>> = _routines.asStateFlow()

    private val _place = MutableStateFlow(readPlace())
    val place: StateFlow<HomePlace?> = _place.asStateFlow()

    fun routine(trigger: Trigger): Routine = _routines.value.first { it.trigger == trigger }

    fun save(routine: Routine) {
        val list = _routines.value.map { if (it.trigger == routine.trigger) routine else it }
        prefs.edit().putString(KEY_ROUTINES, JSONArray(list.map(::toJson)).toString()).apply()
        _routines.value = list
    }

    fun setPlace(place: HomePlace?) {
        prefs.edit().apply {
            if (place == null) remove(KEY_PLACE)
            else putString(KEY_PLACE, JSONObject().put("lat", place.latitude).put("lng", place.longitude).put("r", place.radius.toDouble()).toString())
        }.apply()
        _place.value = place
    }

    private fun readPlace(): HomePlace? = prefs.getString(KEY_PLACE, null)?.let {
        runCatching { JSONObject(it).let { o -> HomePlace(o.getDouble("lat"), o.getDouble("lng"), o.optDouble("r", 150.0).toFloat()) } }.getOrNull()
    }

    private fun readRoutines(): List<Routine> {
        val saved = runCatching { JSONArray(prefs.getString(KEY_ROUTINES, "[]")) }.getOrDefault(JSONArray())
        val parsed = (0 until saved.length()).mapNotNull { i -> runCatching { fromJson(saved.getJSONObject(i)) }.getOrNull() }
        return Trigger.entries.map { t -> parsed.firstOrNull { it.trigger == t } ?: Routine(t) }
    }

    private fun toJson(r: Routine) = JSONObject()
        .put("trigger", r.trigger.name)
        .put("enabled", r.enabled)
        .put("actions", JSONArray(r.actions.map { a ->
            when (a) {
                Action.AllOff -> JSONObject().put("type", "all_off")
                is Action.RoomOn -> JSONObject().put("type", "room_on").put("room", a.room).put("scene", a.scene)
                is Action.RoomOff -> JSONObject().put("type", "room_off").put("room", a.room)
                is Action.Music -> JSONObject().put("type", "music").put("uri", a.uri).put("title", a.title).put("device", a.device)
                Action.MusicPause -> JSONObject().put("type", "music_pause")
            }
        }))

    private fun fromJson(o: JSONObject): Routine {
        val list = o.optJSONArray("actions") ?: JSONArray()
        val actions = (0 until list.length()).mapNotNull { i ->
            val a = list.getJSONObject(i)
            when (a.optString("type")) {
                "all_off" -> Action.AllOff
                "room_on" -> Action.RoomOn(a.getString("room"), a.optString("scene").takeIf { it.isNotEmpty() && it != "null" })
                "room_off" -> Action.RoomOff(a.getString("room"))
                "music" -> Action.Music(a.getString("uri"), a.optString("title"), a.optString("device"))
                "music_pause" -> Action.MusicPause
                else -> null
            }
        }
        return Routine(Trigger.valueOf(o.getString("trigger")), o.optBoolean("enabled"), actions)
    }

    companion object {
        private const val KEY_ROUTINES = "routines"
        private const val KEY_PLACE = "home_place"
    }
}
