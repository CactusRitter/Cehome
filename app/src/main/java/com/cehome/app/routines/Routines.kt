package com.cehome.app.routines

import android.content.Context
import com.cehome.app.R
import com.cehome.app.home.LightColor
import com.cehome.app.hub.HubMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/** Monday (1) to Sunday (7), as java.time's DayOfWeek. */
val ALL_DAYS: Set<Int> = (1..7).toSet()

/** A time of the day: on the clock ([Clock.minutes] since midnight) or sunrise/sunset moved by [Sun.offset] minutes. */
sealed interface TimeOfDay {
    data class Clock(val minutes: Int) : TimeOfDay
    data class Sun(val rise: Boolean, val offset: Int = 0) : TimeOfDay
}

/**
 * A light, a plug or a whole room, kept by name (the same in the Hue Bridge and in Google Home). [name] null is the
 * room: its lamps, never its plugs.
 */
data class DeviceRef(val room: String, val name: String? = null)

/** What starts a routine by itself. A routine without any runs only by hand. */
sealed interface Starter {
    /** At a time on some days of the week, or once on [date] (yyyy-MM-dd). */
    data class At(val time: TimeOfDay, val days: Set<Int> = ALL_DAYS, val date: String? = null) : Starter
    data object Arrive : Starter
    data object Leave : Starter
    /** A light or a plug is switched on or off (seen while Cehome runs). */
    data class Changes(val device: DeviceRef, val on: Boolean) : Starter
}

enum class DeviceState { ON, OFF, ABOVE, BELOW }

/** What must be true for a started routine to go on. */
sealed interface Condition {
    data class Between(val from: TimeOfDay, val to: TimeOfDay) : Condition
    data class Daylight(val day: Boolean) : Condition
    data class Days(val days: Set<Int>) : Condition
    /** From one day of the year to another, as MMdd (1224 → 0106 crosses the new year). */
    data class Dates(val from: Int, val to: Int) : Condition
    data class Presence(val home: Boolean) : Condition
    /** [level] is a percentage, for [DeviceState.ABOVE] and [DeviceState.BELOW]. */
    data class DeviceIs(val device: DeviceRef, val state: DeviceState, val level: Int = 50) : Condition
}

enum class LightMode { ON, OFF, ADJUST }

/** One step of a routine. */
sealed interface Step {
    /**
     * Lights and rooms. [level] (1..100) and [color] null leave them as they were; [ADJUST][LightMode.ADJUST] changes only
     * the ones already on. [fade] seconds (through the bridge) and [offAfter] minutes. Plugs are never reached from here.
     */
    data class Lights(
        val targets: List<DeviceRef>,
        val mode: LightMode = LightMode.ON,
        val level: Int? = null,
        val color: LightColor? = null,
        val fade: Int = 0,
        val offAfter: Int? = null,
    ) : Step
    data class Scene(val room: String, val scene: String) : Step
    /** Every light of the house, never a plug. */
    data object AllOff : Step
    /** A plug, only ever switched by a step of its own. */
    data class Plug(val device: DeviceRef, val on: Boolean) : Step
    data class Wait(val seconds: Int) : Step
    data class Music(val uri: String, val title: String, val device: String) : Step
    data object MusicPause : Step
    data class MusicVolume(val percent: Int) : Step
    /** A speaker, a TV or a projector of Google Home: on or off, volume (0..100); null leaves it. */
    data class Media(val name: String, val on: Boolean? = null, val volume: Int? = null) : Step
    /** The Surround Hub X at home. [source] is the input's number, [sourceName] how it was called then. */
    data class Hub(val on: Boolean? = null, val source: Int? = null, val sourceName: String = "", val mode: HubMode? = null, val volume: Int? = null) : Step
    data class Notify(val text: String) : Step
    data class Run(val id: String, val name: String) : Step
}

data class Routine(
    val id: String,
    val name: String,
    val starters: List<Starter> = emptyList(),
    val conditions: List<Condition> = emptyList(),
    /** True: one condition is enough; false: all of them. */
    val anyCondition: Boolean = false,
    val steps: List<Step> = emptyList(),
    val enabled: Boolean = true,
    /** A notification each time it runs (there is always one when it fails while starting by itself). */
    val notify: Boolean = false,
    /** Minutes after a run in which it does not start by itself again. */
    val quiet: Int = 0,
) {
    val manual: Boolean get() = starters.isEmpty()
}

/** One run, for the routine's history. [failed] says which step stopped it. */
data class RunRecord(val at: Long, val ok: Boolean, val failed: String? = null)

/** A start that did not go ahead, for the activity list: [reason] is one of the SKIP_ codes, [detail] the condition that was not met. */
data class SkipRecord(val id: String, val at: Long, val reason: String, val detail: String? = null)

const val SKIP_CONDITION = "cond"
const val SKIP_RESTING = "rest"
const val SKIP_OFF = "off"
const val SKIP_LATE = "late"

/** Where home is (the centre of the circle the phone enters and leaves) and how big the circle is, in metres. */
data class HomePlace(val latitude: Double, val longitude: Double, val radius: Float = 150f, val address: String = "")

/** The routines, their history and the place of home, kept in SharedPreferences as JSON. */
class RoutineStore(context: Context) {
    private val prefs = context.getSharedPreferences("routines", Context.MODE_PRIVATE)
    private val arriveName = context.getString(R.string.routine_arrive)
    private val leaveName = context.getString(R.string.routine_leave)

    private val _routines = MutableStateFlow(readRoutines())
    val routines: StateFlow<List<Routine>> = _routines.asStateFlow()

    private val _history = MutableStateFlow(readHistory())
    val history: StateFlow<Map<String, List<RunRecord>>> = _history.asStateFlow()

    private val _skips = MutableStateFlow(readSkips())
    /** The latest starts that did not go ahead (all routines together, newest first). */
    val skips: StateFlow<List<SkipRecord>> = _skips.asStateFlow()

    private val _place = MutableStateFlow(readPlace())
    val place: StateFlow<HomePlace?> = _place.asStateFlow()

    fun routine(id: String): Routine? = _routines.value.firstOrNull { it.id == id }

    /** Changes a routine, or adds it at the end if it is new. */
    @Synchronized
    fun save(routine: Routine) {
        val old = _routines.value
        write(if (old.any { it.id == routine.id }) old.map { if (it.id == routine.id) routine else it } else old + routine)
    }

    @Synchronized
    fun delete(id: String) {
        write(_routines.value.filterNot { it.id == id })
        writeHistory(_history.value - id)
        writeSkips(_skips.value.filterNot { it.id == id })
    }

    private fun write(list: List<Routine>) {
        prefs.edit().putString(KEY_ROUTINES, JSONArray(list.map(RoutineJson::toJson)).toString()).apply()
        _routines.value = list
    }

    @Synchronized
    fun record(id: String, run: RunRecord) = writeHistory(_history.value + (id to (listOf(run) + _history.value[id].orEmpty()).take(HISTORY)))

    /**
     * Notes that a start did not go ahead. The log stays short: [SKIPS] in all, and the same reason for the same routine
     * within [SKIP_REPEAT] minutes is noted once.
     */
    @Synchronized
    fun skip(id: String, reason: String, detail: String? = null, at: Long = System.currentTimeMillis()) {
        val last = _skips.value.firstOrNull { it.id == id }
        if (last != null && last.reason == reason && last.detail == detail && at - last.at < SKIP_REPEAT * 60_000L) return
        writeSkips((listOf(SkipRecord(id, at, reason, detail)) + _skips.value).take(SKIPS))
    }

    private fun writeSkips(list: List<SkipRecord>) {
        prefs.edit().putString(KEY_SKIPS, JSONArray(list.map { JSONObject().put("id", it.id).put("at", it.at).put("reason", it.reason).put("detail", it.detail) }).toString()).apply()
        _skips.value = list
    }

    private fun readSkips(): List<SkipRecord> = runCatching {
        JSONArray(prefs.getString(KEY_SKIPS, "[]")).objects().map {
            SkipRecord(it.getString("id"), it.getLong("at"), it.getString("reason"), it.optString("detail").takeIf { s -> s.isNotEmpty() && s != "null" })
        }
    }.getOrDefault(emptyList())

    fun lastRun(id: String): Long? = _history.value[id]?.firstOrNull()?.at

    private fun writeHistory(map: Map<String, List<RunRecord>>) {
        val o = JSONObject()
        map.forEach { (id, runs) -> o.put(id, JSONArray(runs.map { JSONObject().put("at", it.at).put("ok", it.ok).put("failed", it.failed) })) }
        prefs.edit().putString(KEY_HISTORY, o.toString()).apply()
        _history.value = map
    }

    private fun readHistory(): Map<String, List<RunRecord>> = runCatching {
        val o = JSONObject(prefs.getString(KEY_HISTORY, "{}")!!)
        o.keys().asSequence().toList().associateWith { id ->
            o.getJSONArray(id).objects().map { RunRecord(it.getLong("at"), it.getBoolean("ok"), it.optString("failed").takeIf { s -> s.isNotEmpty() && s != "null" }) }
        }
    }.getOrDefault(emptyMap())

    fun setPlace(place: HomePlace?) {
        // Another home: whether the phone is there is not known until the circle around it says so.
        val old = _place.value
        if (old?.latitude != place?.latitude || old?.longitude != place?.longitude) forgetPresence()
        prefs.edit().apply {
            if (place == null) remove(KEY_PLACE)
            else putString(KEY_PLACE, JSONObject().put("lat", place.latitude).put("lng", place.longitude).put("r", place.radius.toDouble()).put("addr", place.address).toString())
        }.apply()
        _place.value = place
    }

    /** Whether the phone was last seen inside the circle around home (null: never seen). */
    var presence: Boolean?
        get() = if (prefs.contains(KEY_PRESENCE)) prefs.getBoolean(KEY_PRESENCE, false) else null
        set(value) { prefs.edit().apply { if (value == null) remove(KEY_PRESENCE) else putBoolean(KEY_PRESENCE, value) }.apply() }

    /** The phone was reported out of the circle, but it is not sure yet that it left home. */
    var leaving: Boolean
        get() = prefs.getBoolean(KEY_LEAVING, false)
        set(value) { prefs.edit().apply { if (value) putBoolean(KEY_LEAVING, true) else remove(KEY_LEAVING) }.apply() }

    /** The phone is inside the circle: a departure being checked was none. Returns where it was before. */
    @Synchronized
    fun arrived(): Boolean? = presence.also { leaving = false; presence = true }

    /** The departure is sure; false if the phone came back in the meantime. */
    @Synchronized
    fun left(): Boolean = leaving.also { if (it) presence = false }

    @Synchronized
    fun forgetPresence() { leaving = false; presence = null }

    /** What waits for its time. Written at once (commit): its alarm must never find it missing. */
    val laters = LaterStore({ prefs.getString(KEY_LATER, null) }, { prefs.edit().putString(KEY_LATER, it).commit() })

    /** How far the work called [name] has got ("work id:step", see [RoutineRunner.reached]); null once it ends. */
    fun progress(name: String): String? = prefs.getString("$KEY_PROGRESS$name", null)

    fun setProgress(name: String, value: String?) =
        prefs.edit().apply { if (value == null) remove("$KEY_PROGRESS$name") else putString("$KEY_PROGRESS$name", value) }.apply()

    /** For a backup: the routines and the place of home (not the history nor where the phone was last seen). */
    fun exportJson(): JSONObject = JSONObject()
        .put("routines", JSONArray(_routines.value.map(RoutineJson::toJson)))
        .put("place", prefs.getString(KEY_PLACE, null)?.let { runCatching { JSONObject(it) }.getOrNull() })

    /**
     * Brings back the routines (and home) of a backup, replacing the ones here. Routines that cannot be read are left
     * out; returns how many came back. Without a list of routines it is not a backup of them, and nothing changes. The caller then
     * runs RoutineRunner.sync so alarms and the fence follow.
     */
    @Synchronized
    fun restore(json: JSONObject): Int {
        val list = json.getJSONArray("routines").objects().mapNotNull { o -> runCatching { RoutineJson.fromJson(o, arriveName, leaveName) }.getOrNull() }
        write(list)
        // The history of routines that are no longer here goes too.
        writeHistory(_history.value.filterKeys { id -> list.any { it.id == id } })
        writeSkips(_skips.value.filter { s -> list.any { it.id == s.id } })
        val place = json.optJSONObject("place")
        setPlace(place?.let { runCatching { HomePlace(it.getDouble("lat"), it.getDouble("lng"), it.optDouble("r", 150.0).toFloat(), it.optString("addr", "")) }.getOrNull() })
        return list.size
    }

    private fun readPlace(): HomePlace? = prefs.getString(KEY_PLACE, null)?.let {
        runCatching { JSONObject(it).let { o -> HomePlace(o.getDouble("lat"), o.getDouble("lng"), o.optDouble("r", 150.0).toFloat(), o.optString("addr", "")) } }.getOrNull()
    }

    private fun readRoutines(): List<Routine> {
        val saved = runCatching { JSONArray(prefs.getString(KEY_ROUTINES, "[]")) }.getOrDefault(JSONArray())
        val list = saved.objects().mapNotNull { o -> runCatching { RoutineJson.fromJson(o, arriveName, leaveName) }.getOrNull() }
        // Before 1.1 "arriving home" and "leaving home" always existed, even empty: the empty ones are not carried over.
        if (saved.objects().any { it.has("trigger") }) {
            val kept = list.filterNot { it.steps.isEmpty() && !it.manual }
            prefs.edit().putString(KEY_ROUTINES_OLD, saved.toString()).putString(KEY_ROUTINES, JSONArray(kept.map(RoutineJson::toJson)).toString()).apply()
            return kept
        }
        return list
    }

    companion object {
        private const val KEY_ROUTINES = "routines"
        /** The routines as they were before 1.1, kept once in case the conversion lost something. */
        private const val KEY_ROUTINES_OLD = "routines_v1"
        private const val KEY_HISTORY = "history"
        private const val KEY_SKIPS = "skips"
        const val SKIPS = 40
        const val SKIP_REPEAT = 30
        private const val KEY_PLACE = "home_place"
        private const val KEY_PRESENCE = "presence"
        private const val KEY_LEAVING = "leaving"
        private const val KEY_LATER = "later"
        private const val KEY_PROGRESS = "progress:"
        const val HISTORY = 10
    }
}

internal fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
