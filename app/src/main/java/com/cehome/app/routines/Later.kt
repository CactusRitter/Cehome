package com.cehome.app.routines

import org.json.JSONArray
import org.json.JSONObject

/**
 * Something to do at [at]: go on with routine [id] after a long wait ("resume", from step [value]), turn off the lights
 * of its step [value] ("off"), look again whether the phone left home ("leave-check", its try number [value]), or try once more a departure whose house
 * did not answer ("again", with [value] from RoutineRunner.again).
 */
data class Later(val mode: String, val id: String, val value: Int, val at: Long) {
    /** One of each: a new one takes the place of the old one. */
    val key: String get() = "$mode:$id" + if (mode == "off") ":$value" else ""
}

/**
 * What is waiting for its time. Each one has an exact alarm (WorkManager's own delays wait for hours while the phone
 * sleeps), and the phone forgets its alarms when it restarts: they are kept here to set them again.
 */
class LaterStore(private val load: () -> String?, private val store: (String) -> Unit) {
    @Synchronized
    fun all(): List<Later> = read(load())

    fun find(key: String): Later? = all().firstOrNull { it.key == key }

    @Synchronized
    fun put(later: Later) = store(write(read(load()).filterNot { it.key == later.key } + later))

    /** Forgets [later], unless another one has taken its place meanwhile. */
    @Synchronized
    fun remove(later: Later) {
        val all = read(load())
        if (later in all) store(write(all - later))
    }

    companion object {
        fun write(list: List<Later>): String =
            JSONArray(list.map { JSONObject().put("mode", it.mode).put("id", it.id).put("value", it.value).put("at", it.at) }).toString()

        fun read(text: String?): List<Later> = runCatching {
            JSONArray(text ?: "[]").objects().map { Later(it.getString("mode"), it.getString("id"), it.getInt("value"), it.getLong("at")) }
        }.getOrDefault(emptyList())
    }
}
