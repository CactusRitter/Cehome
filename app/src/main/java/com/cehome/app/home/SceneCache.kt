package com.cehome.app.home

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** What one scene does to one light (by name: Google Home knows the same names as the bridge). */
data class SceneStep(val light: String, val on: Boolean, val level: Float?, val color: LightColor?)

data class SceneRecipe(val name: String, val steps: List<SceneStep>)

/**
 * The bridge's scenes as last seen at home, by room name: Google Home does not offer Hue's scenes, so away from home
 * Cehome replays them light by light.
 */
class SceneCache(context: Context) {
    private val prefs = context.getSharedPreferences("scenes", Context.MODE_PRIVATE)

    fun save(rooms: Map<String, List<SceneRecipe>>) = prefs.edit().putString(KEY, write(rooms)).apply()

    fun of(room: String): List<SceneRecipe> =
        read(prefs.getString(KEY, null)).entries.firstOrNull { it.key.equals(room, true) }?.value.orEmpty().sortedBy { it.name.lowercase() }

    companion object {
        private const val KEY = "rooms"

        fun write(rooms: Map<String, List<SceneRecipe>>): String = JSONObject().apply {
            rooms.forEach { (room, scenes) ->
                put(room, JSONArray(scenes.map { scene ->
                    JSONObject().put("name", scene.name).put("steps", JSONArray(scene.steps.map { s ->
                        JSONObject().put("light", s.light).put("on", s.on).apply {
                            s.level?.let { put("level", it.toDouble()) }
                            when (val c = s.color) {
                                is LightColor.White -> put("mirek", c.mirek)
                                is LightColor.Xy -> put("x", c.x.toDouble()).put("y", c.y.toDouble())
                                null -> {}
                            }
                        }
                    }))
                }))
            }
        }.toString()

        fun read(text: String?): Map<String, List<SceneRecipe>> = runCatching {
            val all = JSONObject(text ?: return emptyMap())
            all.keys().asSequence().associateWith { room ->
                val scenes = all.getJSONArray(room)
                (0 until scenes.length()).map { i ->
                    val scene = scenes.getJSONObject(i)
                    val steps = scene.getJSONArray("steps")
                    SceneRecipe(scene.getString("name"), (0 until steps.length()).map { j ->
                        val s = steps.getJSONObject(j)
                        val color = when {
                            s.has("mirek") -> LightColor.White(s.getInt("mirek"))
                            s.has("x") -> LightColor.Xy(s.getDouble("x").toFloat(), s.getDouble("y").toFloat())
                            else -> null
                        }
                        SceneStep(s.getString("light"), s.getBoolean("on"), if (s.has("level")) s.getDouble("level").toFloat() else null, color)
                    })
                }
            }
        }.getOrDefault(emptyMap())
    }
}
