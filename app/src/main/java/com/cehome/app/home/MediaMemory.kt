package com.cehome.app.home

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * The speakers and screens last seen. Google Home is slow to answer right after start and sometimes fails or leaves one
 * out: what was known stays, so a favourite never disappears from Home for a moment. One that really is gone goes after
 * [PATIENCE] whole readings without it.
 */
class MediaMemory(private val load: () -> String?, private val store: (String) -> Unit) {
    constructor(context: Context) : this(
        { context.getSharedPreferences("media", Context.MODE_PRIVATE).getString("list", null) },
        { context.getSharedPreferences("media", Context.MODE_PRIVATE).edit().putString("list", it).apply() },
    )

    private val missed = HashMap<String, Int>()
    private var saved: String? = null

    /** As they were the last time, with Cehome just opened. */
    fun last(): List<Media> = read(load())

    /** What to show after a reading: [now] plus the ones of [before] that it left out. */
    @Synchronized
    fun settle(before: List<Media>, now: List<Media>): List<Media> {
        if (now.isEmpty()) return before
        now.forEach { missed.remove(it.id) }
        val kept = before.filter { old -> now.none { it.id == old.id } }.filter { old ->
            val times = (missed[old.id] ?: 0) + 1
            missed[old.id] = times
            times < PATIENCE
        }
        val all = (now + kept).sortedBy { it.name.lowercase() }
        val text = write(all)
        if (text != saved) { store(text); saved = text }
        return all
    }

    companion object {
        const val PATIENCE = 12

        fun write(list: List<Media>): String = JSONArray(list.map { m ->
            JSONObject().put("id", m.id).put("name", m.name).put("online", m.online).put("screen", m.screen).apply {
                m.room?.let { put("room", it) }
                m.on?.let { put("on", it) }
                m.volume?.let { put("volume", it.toDouble()) }
            }
        }).toString()

        fun read(text: String?): List<Media> = runCatching {
            val list = JSONArray(text ?: return emptyList())
            (0 until list.length()).map { list.getJSONObject(it) }.map { o ->
                Media(
                    id = o.getString("id"),
                    name = o.getString("name"),
                    room = if (o.has("room")) o.getString("room") else null,
                    online = o.getBoolean("online"),
                    on = if (o.has("on")) o.getBoolean("on") else null,
                    volume = if (o.has("volume")) o.getDouble("volume").toFloat() else null,
                    playing = null,
                    screen = o.optBoolean("screen"),
                )
            }
        }.getOrDefault(emptyList())
    }
}
