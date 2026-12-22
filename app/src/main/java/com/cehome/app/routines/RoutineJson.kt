package com.cehome.app.routines

import com.cehome.app.home.LightColor
import com.cehome.app.hub.HubMode
import org.json.JSONArray
import org.json.JSONObject

/** Routines to and from JSON; also reads the routines of Cehome 1.0 (fixed "arriving" and "leaving home"). */
internal object RoutineJson {
    fun toJson(r: Routine): JSONObject = JSONObject()
        .put("id", r.id)
        .put("name", r.name)
        .put("starters", JSONArray(r.starters.map(::starter)))
        .put("conditions", JSONArray(r.conditions.map(::condition)))
        .put("any", r.anyCondition)
        .put("steps", JSONArray(r.steps.map(::step)))
        .put("enabled", r.enabled)
        .put("notify", r.notify)
        .put("quiet", r.quiet)

    fun fromJson(o: JSONObject, arriveName: String, leaveName: String): Routine {
        if (o.has("trigger")) return old(o, arriveName, leaveName)
        // Without a condition or a step that cannot be read the routine would do something else: it stays, switched off.
        var whole = true
        fun <T> list(key: String, read: (JSONObject) -> T): List<T> =
            o.optJSONArray(key).objects().mapNotNull { runCatching { read(it) }.onFailure { whole = false }.getOrNull() }
        val starters = list("starters", ::starter)
        val conditions = list("conditions", ::condition)
        val steps = list("steps", ::step)
        return Routine(
            id = o.getString("id"),
            name = o.optString("name"),
            starters = starters,
            conditions = conditions,
            anyCondition = o.optBoolean("any"),
            steps = steps,
            enabled = whole && o.optBoolean("enabled", true),
            notify = o.optBoolean("notify"),
            quiet = o.optInt("quiet"),
        )
    }

    /** A routine of Cehome 1.0: a trigger and a list of actions. */
    private fun old(o: JSONObject, arriveName: String, leaveName: String): Routine {
        val trigger = o.getString("trigger")
        val steps = o.optJSONArray("actions").objects().mapNotNull { a ->
            when (a.optString("type")) {
                "all_off" -> Step.AllOff
                "room_on" -> a.str("scene")?.let { Step.Scene(a.getString("room"), it) } ?: Step.Lights(listOf(DeviceRef(a.getString("room"))))
                "room_off" -> Step.Lights(listOf(DeviceRef(a.getString("room"))), LightMode.OFF)
                "music" -> Step.Music(a.getString("uri"), a.optString("title"), a.optString("device"))
                "music_pause" -> Step.MusicPause
                else -> null
            }
        }
        return when (trigger) {
            "ARRIVE" -> Routine("ARRIVE", arriveName, listOf(Starter.Arrive), steps = steps, enabled = o.optBoolean("enabled"))
            "LEAVE" -> Routine("LEAVE", leaveName, listOf(Starter.Leave), steps = steps, enabled = o.optBoolean("enabled"))
            else -> Routine(o.getString("id"), o.optString("name"), steps = steps)
        }
    }

    private fun JSONObject.str(key: String): String? = optString(key).takeIf { it.isNotEmpty() && it != "null" && has(key) && !isNull(key) }
    private fun JSONObject.intOrNull(key: String): Int? = if (has(key) && !isNull(key)) getInt(key) else null
    private fun JSONObject.boolOrNull(key: String): Boolean? = if (has(key) && !isNull(key)) getBoolean(key) else null

    private fun time(t: TimeOfDay): JSONObject = when (t) {
        is TimeOfDay.Clock -> JSONObject().put("clock", t.minutes)
        is TimeOfDay.Sun -> JSONObject().put("sun", if (t.rise) "rise" else "set").put("offset", t.offset)
    }

    private fun time(o: JSONObject): TimeOfDay =
        if (o.has("clock")) TimeOfDay.Clock(o.getInt("clock")) else TimeOfDay.Sun(o.getString("sun") == "rise", o.optInt("offset"))

    private fun days(days: Set<Int>) = JSONArray(days.sorted())
    private fun days(a: JSONArray?): Set<Int> = if (a == null) ALL_DAYS else (0 until a.length()).map { a.getInt(it) }.toSet()

    private fun device(d: DeviceRef) = JSONObject().put("room", d.room).put("name", d.name)
    private fun device(o: JSONObject) = DeviceRef(o.getString("room"), o.str("name"))

    private fun starter(s: Starter): JSONObject = when (s) {
        is Starter.At -> JSONObject().put("type", "at").put("time", time(s.time)).put("days", days(s.days)).put("date", s.date)
        Starter.Arrive -> JSONObject().put("type", "arrive")
        Starter.Leave -> JSONObject().put("type", "leave")
        is Starter.Changes -> JSONObject().put("type", "changes").put("device", device(s.device)).put("on", s.on)
    }

    private fun starter(o: JSONObject): Starter = when (o.getString("type")) {
        "at" -> Starter.At(time(o.getJSONObject("time")), days(o.optJSONArray("days")), o.str("date"))
        "arrive" -> Starter.Arrive
        "leave" -> Starter.Leave
        "changes" -> Starter.Changes(device(o.getJSONObject("device")), o.getBoolean("on"))
        else -> error("unknown starter")
    }

    private fun condition(c: Condition): JSONObject = when (c) {
        is Condition.Between -> JSONObject().put("type", "between").put("from", time(c.from)).put("to", time(c.to))
        is Condition.Daylight -> JSONObject().put("type", "daylight").put("day", c.day)
        is Condition.Days -> JSONObject().put("type", "days").put("days", days(c.days))
        is Condition.Dates -> JSONObject().put("type", "dates").put("from", c.from).put("to", c.to)
        is Condition.Presence -> JSONObject().put("type", "presence").put("home", c.home)
        is Condition.DeviceIs -> JSONObject().put("type", "device").put("device", device(c.device)).put("state", c.state.name).put("level", c.level)
    }

    private fun condition(o: JSONObject): Condition = when (o.getString("type")) {
        "between" -> Condition.Between(time(o.getJSONObject("from")), time(o.getJSONObject("to")))
        "daylight" -> Condition.Daylight(o.getBoolean("day"))
        "days" -> Condition.Days(days(o.optJSONArray("days")))
        "dates" -> Condition.Dates(o.getInt("from"), o.getInt("to"))
        "presence" -> Condition.Presence(o.getBoolean("home"))
        "device" -> Condition.DeviceIs(device(o.getJSONObject("device")), DeviceState.valueOf(o.getString("state")), o.optInt("level", 50))
        else -> error("unknown condition")
    }

    private fun color(c: LightColor?): JSONObject? = when (c) {
        null -> null
        is LightColor.White -> JSONObject().put("mirek", c.mirek)
        is LightColor.Xy -> JSONObject().put("x", c.x.toDouble()).put("y", c.y.toDouble())
    }

    private fun color(o: JSONObject?): LightColor? = when {
        o == null -> null
        o.has("mirek") -> LightColor.White(o.getInt("mirek"))
        else -> LightColor.Xy(o.getDouble("x").toFloat(), o.getDouble("y").toFloat())
    }

    private fun step(s: Step): JSONObject = when (s) {
        is Step.Lights -> JSONObject().put("type", "lights").put("targets", JSONArray(s.targets.map(::device))).put("mode", s.mode.name)
            .put("level", s.level).put("color", color(s.color)).put("fade", s.fade).put("offAfter", s.offAfter)
        is Step.Scene -> JSONObject().put("type", "scene").put("room", s.room).put("scene", s.scene)
        Step.AllOff -> JSONObject().put("type", "all_off")
        is Step.Plug -> JSONObject().put("type", "plug").put("device", device(s.device)).put("on", s.on)
        is Step.Wait -> JSONObject().put("type", "wait").put("seconds", s.seconds)
        is Step.Music -> JSONObject().put("type", "music").put("uri", s.uri).put("title", s.title).put("device", s.device)
        Step.MusicPause -> JSONObject().put("type", "music_pause")
        is Step.MusicVolume -> JSONObject().put("type", "music_volume").put("percent", s.percent)
        is Step.Media -> JSONObject().put("type", "media").put("name", s.name).put("on", s.on).put("volume", s.volume)
        is Step.Hub -> JSONObject().put("type", "hub").put("on", s.on).put("source", s.source).put("sourceName", s.sourceName).put("mode", s.mode?.name).put("volume", s.volume)
        is Step.Notify -> JSONObject().put("type", "notify").put("text", s.text)
        is Step.Run -> JSONObject().put("type", "run").put("id", s.id).put("name", s.name)
    }

    private fun step(o: JSONObject): Step = when (o.getString("type")) {
        "lights" -> Step.Lights(
            o.getJSONArray("targets").objects().map(::device),
            LightMode.valueOf(o.optString("mode", "ON")),
            o.intOrNull("level"),
            color(o.optJSONObject("color")),
            o.optInt("fade"),
            o.intOrNull("offAfter"),
        )
        "scene" -> Step.Scene(o.getString("room"), o.getString("scene"))
        "all_off" -> Step.AllOff
        "plug" -> Step.Plug(device(o.getJSONObject("device")), o.getBoolean("on"))
        "wait" -> Step.Wait(o.getInt("seconds"))
        "music" -> Step.Music(o.getString("uri"), o.optString("title"), o.optString("device"))
        "music_pause" -> Step.MusicPause
        "music_volume" -> Step.MusicVolume(o.getInt("percent"))
        "media" -> Step.Media(o.getString("name"), o.boolOrNull("on"), o.intOrNull("volume"))
        "hub" -> Step.Hub(o.boolOrNull("on"), o.intOrNull("source"), o.optString("sourceName"), o.str("mode")?.let { HubMode.valueOf(it) }, o.intOrNull("volume"))
        "notify" -> Step.Notify(o.getString("text"))
        "run" -> Step.Run(o.getString("id"), o.optString("name"))
        else -> error("unknown step")
    }
}
