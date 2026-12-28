package com.cehome.app.hue

import com.cehome.app.home.Light
import com.cehome.app.home.LightColor
import com.cehome.app.home.Room
import com.cehome.app.home.Scene
import com.cehome.app.home.SceneRecipe
import com.cehome.app.home.SceneStep
import com.cehome.app.home.Source
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.json.JSONArray
import org.json.JSONObject

/**
 * The bridge's resources (CLIP v2: rooms, devices, lights, grouped lights, scenes) kept as raw JSON by id, turned into
 * [Room]s on demand and patched by the bridge's event stream.
 */
class HueSource(private val bridge: HueBridge) {
    private val resources = LinkedHashMap<String, JSONObject>()

    /** Where the house was last read from: the orders go the same way. */
    @Volatile private var link: HueLink = bridge

    /** Reads every resource of the bridge in one call, through [from]. */
    suspend fun load(from: HueLink = bridge) {
        val data = from.get("/clip/v2/resource").getJSONArray("data")
        synchronized(resources) {
            link = from
            resources.clear()
            for (i in 0 until data.length()) data.getJSONObject(i).let { resources[it.getString("id")] = it }
        }
    }

    fun rooms(): List<Room> = synchronized(resources) {
        val all = resources.values
        val lightsByDevice = all.filter { it.optString("type") == "light" }.groupBy { it.optJSONObject("owner")?.optString("rid") }
        val scenesByGroup = all.filter { it.optString("type") == "scene" }.groupBy { it.optJSONObject("group")?.optString("rid") }
        val connectivity = all.filter { it.optString("type") == "zigbee_connectivity" }
            .associate { it.optJSONObject("owner")?.optString("rid") to (it.optString("status") == "connected") }
        all.filter { it.optString("type") == "room" }.map { room ->
            val roomId = room.getString("id")
            val lights = room.optJSONArray("children").objects()
                .filter { it.optString("rtype") == "device" }
                .flatMap { child -> lightsByDevice[child.optString("rid")].orEmpty() }
                .map { light ->
                    val device = light.optJSONObject("owner")?.optString("rid")
                    Light(
                        id = light.getString("id"),
                        name = light.optJSONObject("metadata")?.optString("name").orEmpty(),
                        on = light.optJSONObject("on")?.optBoolean("on") == true,
                        level = light.optJSONObject("dimming")?.optDouble("brightness")?.let { (it / 100).toFloat() },
                        plug = isPlug(light),
                        reachable = connectivity[device] != false,
                        source = Source.HUE,
                        kind = light.optJSONObject("metadata")?.optString("archetype").orEmpty(),
                        whites = light.optJSONObject("color_temperature") != null,
                        colors = light.optJSONObject("color") != null,
                        color = colorOf(light),
                    )
                }
                .sortedBy { it.name.lowercase() }
            Room(
                id = roomId,
                name = room.optJSONObject("metadata")?.optString("name").orEmpty(),
                lights = lights,
                scenes = scenesByGroup[roomId].orEmpty().map {
                    Scene(it.getString("id"), it.optJSONObject("metadata")?.optString("name").orEmpty(), it.optJSONObject("status")?.optString("active").let { a -> a != null && a != "inactive" })
                }.sortedBy { it.name.lowercase() },
                groupId = room.optJSONArray("services").objects().firstOrNull { it.optString("rtype") == "grouped_light" }?.optString("rid"),
                source = Source.HUE,
                sensors = parseSensors(all, room.optJSONArray("children").objects().filter { it.optString("rtype") == "device" }.map { it.optString("rid") }.toSet()),
            )
        }.filter { it.lights.isNotEmpty() }.sortedBy { it.name.lowercase() }
    }

    /** What each scene of each room does, light by light (kept to replay them away from home, see [SceneCache]). */
    fun sceneRecipes(): Map<String, List<SceneRecipe>> = synchronized(resources) {
        val names = resources.values.filter { it.optString("type") == "light" }
            .associate { it.getString("id") to it.optJSONObject("metadata")?.optString("name").orEmpty() }
        val rooms = resources.values.filter { it.optString("type") == "room" }
            .associate { it.getString("id") to it.optJSONObject("metadata")?.optString("name").orEmpty() }
        resources.values.filter { it.optString("type") == "scene" }.mapNotNull { scene ->
            val room = rooms[scene.optJSONObject("group")?.optString("rid")] ?: return@mapNotNull null
            val steps = scene.optJSONArray("actions").objects().mapNotNull step@{ entry ->
                val light = names[entry.optJSONObject("target")?.optString("rid")] ?: return@step null
                // A copy: what is added below to read its colour must not go to the bridge when the scene is recalled.
                val action = JSONObject((entry.optJSONObject("action") ?: return@step null).toString())
                SceneStep(
                    light,
                    on = action.optJSONObject("on")?.optBoolean("on") != false,
                    level = action.optJSONObject("dimming")?.optDouble("brightness")?.let { (it / 100).toFloat() },
                    color = colorOf(action.apply { optJSONObject("color_temperature")?.let { if (!it.isNull("mirek")) it.put("mirek_valid", true) } }),
                )
            }
            room to SceneRecipe(scene.optJSONObject("metadata")?.optString("name").orEmpty(), steps)
        }.groupBy({ it.first }, { it.second })
    }

    private fun colorOf(light: JSONObject): LightColor? {
        val white = light.optJSONObject("color_temperature")
        if (white != null && white.optBoolean("mirek_valid")) return LightColor.White(white.optInt("mirek"))
        val xy = light.optJSONObject("color")?.optJSONObject("xy") ?: return null
        return LightColor.Xy(xy.optDouble("x").toFloat(), xy.optDouble("y").toFloat())
    }

    /** Applies one event of the stream; returns true if something shown changed (or a full reload is needed: null). */
    private fun apply(event: JSONObject): Boolean? {
        val type = event.optString("type")
        if (type == "add" || type == "delete") return null
        var changed = false
        synchronized(resources) {
            for (item in event.optJSONArray("data").objects()) {
                val current = resources[item.optString("id")] ?: continue
                for (key in item.keys()) {
                    if (key == "id" || key == "type" || key == "owner" || key == "id_v1") continue
                    val value = item.get(key)
                    val old = current.opt(key)
                    if (value is JSONObject && old is JSONObject) value.keys().forEach { old.put(it, value.get(it)) } else current.put(key, value)
                    changed = true
                }
            }
        }
        return changed
    }

    /**
     * Opens the bridge's event stream: [onChange] after updates (null = something was added or removed: reload),
     * [onClosed] when the stream ends or fails.
     */
    fun listen(onChange: (reload: Boolean) -> Unit, onClosed: (Throwable?) -> Unit): EventSource {
        val request = bridge.request("/eventstream/clip/v2").header("Accept", "text/event-stream").build()
        return EventSources.createFactory(bridge.streamHttp).newEventSource(request, object : EventSourceListener() {
            override fun onEvent(eventSource: EventSource, id: String?, type: String?, data: String) {
                val events = runCatching { JSONArray(data) }.getOrNull() ?: return
                var reload = false
                var changed = false
                for (e in events.objects()) when (apply(e)) {
                    null -> reload = true
                    true -> changed = true
                    false -> {}
                }
                if (reload || changed) onChange(reload)
            }
            override fun onClosed(eventSource: EventSource) = onClosed(null)
            override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) = onClosed(t ?: HueException(response?.code ?: 0))
        })
    }

    // --- Commands (the bridge answers at once; the event stream then confirms the new state) ---

    suspend fun setLight(id: String, on: Boolean) = link.put("/clip/v2/resource/light/$id", JSONObject().put("on", JSONObject().put("on", on)))

    suspend fun setLightLevel(id: String, level: Float) = link.put("/clip/v2/resource/light/$id", levelBody(level))

    /**
     * Recalls a scene, but never its plugs: a scene made in the Hue app can hold them (the room's default ones do). With a
     * plug inside, each light gets its part of the scene at once and the plugs are left as they are.
     */
    suspend fun recallLightsOnly(sceneId: String, plugsAsLights: Set<String> = emptySet()) {
        val steps = synchronized(resources) { lightSteps(resources[sceneId] ?: return@synchronized null, resources, plugsAsLights) }
        if (steps == null || steps.skipped == 0) recall(sceneId)
        else coroutineScope { steps.lights.map { (id, action) -> async { runCatching { link.put("/clip/v2/resource/light/$id", action) }.exceptionOrNull() } }.awaitAll() }
            .filterNotNull().firstOrNull()?.let { throw it }
        markActive(sceneId)
    }

    /**
     * Marks [sceneId] as the room's scene and the others of its room as not. The bridge does not always say so: it never
     * does when the scene went light by light (a plug inside), and the scene chosen before used to stay marked.
     */
    internal fun markActive(sceneId: String) = synchronized(resources) { markActive(resources, sceneId) }

    private suspend fun recall(sceneId: String) = link.put("/clip/v2/resource/scene/$sceneId", JSONObject().put("recall", JSONObject().put("action", "active")))

    suspend fun setColor(id: String, color: LightColor) = link.put("/clip/v2/resource/light/$id", colorBody(color))

    /**
     * A routine's light step in one order: on or off, with brightness and colour (null leaves them), reached over [fadeMs]
     * milliseconds. [on] null changes a light that is on without switching it.
     */
    suspend fun apply(id: String, on: Boolean?, level: Float?, color: LightColor?, fadeMs: Int) {
        val body = JSONObject()
        if (on != null) body.put("on", JSONObject().put("on", on))
        if (on != false && level != null) body.put("dimming", JSONObject().put("brightness", (level * 100).coerceIn(1f, 100f).toDouble()))
        if (on != false) when (color) {
            is LightColor.White -> body.put("color_temperature", JSONObject().put("mirek", color.mirek))
            is LightColor.Xy -> body.put("color", JSONObject().put("xy", JSONObject().put("x", color.x.toDouble()).put("y", color.y.toDouble())))
            null -> Unit
        }
        if (fadeMs > 0) body.put("dynamics", JSONObject().put("duration", fadeMs))
        link.put("/clip/v2/resource/light/$id", body)
    }

    // --- "Turn off in…": a schedule of the bridge, named after what it turns off ---

    /** The v1 path of a light or grouped_light ("/lights/4", "/groups/1"), needed by the bridge's schedules. */
    private fun oldPath(id: String): String? = synchronized(resources) { resources[id]?.optString("id_v1")?.takeIf { it.isNotEmpty() } }

    private fun timerName(path: String) = "Cehome $path"

    /** The timer running for [id], if any. */
    suspend fun timer(id: String): HueTimer? {
        val name = timerName(oldPath(id) ?: return null)
        val all = JSONObject(bridge.v1("GET", "/schedules"))
        return all.keys().asSequence().mapNotNull { key ->
            val s = all.getJSONObject(key)
            if (s.optString("name") != name) return@mapNotNull null
            HueTimer.endsAt(s.optString("starttime"), s.optString("localtime"))?.let { HueTimer(key, it) }
        }.firstOrNull()
    }

    /** Turns [id] off in [minutes] (fading out over half a minute), replacing its timer; null just cancels it. */
    suspend fun setTimer(id: String, minutes: Int?) {
        val path = oldPath(id) ?: throw HueException(404)
        timer(id)?.let { bridge.v1("DELETE", "/schedules/${it.id}") }
        if (minutes == null) return
        val command = JSONObject()
            .put("address", bridge.v1Address(path + if (path.startsWith("/groups/")) "/action" else "/state"))
            .put("method", "PUT")
            .put("body", JSONObject().put("on", false).put("transitiontime", 300))
        bridge.v1("POST", "/schedules", JSONObject().put("name", timerName(path)).put("command", command).put("localtime", HueTimer.duration(minutes)).put("autodelete", true))
    }

    /** Choosing a colour also turns the light on; the bridge fits it into what each bulb can show. */
    private fun colorBody(color: LightColor): JSONObject {
        val body = JSONObject().put("on", JSONObject().put("on", true))
        return when (color) {
            is LightColor.White -> body.put("color_temperature", JSONObject().put("mirek", color.mirek))
            is LightColor.Xy -> body.put("color", JSONObject().put("xy", JSONObject().put("x", color.x.toDouble()).put("y", color.y.toDouble())))
        }
    }

    /** Brightness 0 turns the light off; anything else turns it on at that brightness (Hue's minimum is about 1 %). */
    private fun levelBody(level: Float): JSONObject =
        if (level <= 0.005f) JSONObject().put("on", JSONObject().put("on", false))
        else JSONObject().put("on", JSONObject().put("on", true)).put("dimming", JSONObject().put("brightness", (level * 100).coerceIn(1f, 100f).toDouble()))
}

/** The lights of a scene with what each must do, and how many plugs were left out. */
internal class SceneLights(val lights: List<Pair<String, JSONObject>>, val skipped: Int)

/** A plug, or a light that cannot be dimmed: Cehome leaves it out of anything that acts on many lights at once. */
internal fun isPlug(light: JSONObject): Boolean =
    light.optJSONObject("metadata")?.optString("archetype") == "plug" || light.optJSONObject("dimming") == null

internal fun markActive(resources: Map<String, JSONObject>, sceneId: String) {
    val group = resources[sceneId]?.optJSONObject("group")?.optString("rid") ?: return
    resources.values.filter { it.optString("type") == "scene" && it.optJSONObject("group")?.optString("rid") == group }.forEach { scene ->
        val status = scene.optJSONObject("status") ?: JSONObject().also { scene.put("status", it) }
        status.put("active", if (scene.optString("id") == sceneId) "static" else "inactive")
    }
}

internal fun lightSteps(scene: JSONObject, resources: Map<String, JSONObject>, plugsAsLights: Set<String> = emptySet()): SceneLights {
    var skipped = 0
    val lights = scene.optJSONArray("actions").objects().mapNotNull { entry ->
        val id = entry.optJSONObject("target")?.optString("rid") ?: return@mapNotNull null
        val light = resources[id]?.takeIf { it.optString("type") == "light" } ?: return@mapNotNull null
        val action = entry.optJSONObject("action") ?: return@mapNotNull null
        if (isPlug(light) && id !in plugsAsLights) { skipped++; return@mapNotNull null }
        id to JSONObject(action.toString())
    }
    return SceneLights(lights, skipped)
}

internal fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
