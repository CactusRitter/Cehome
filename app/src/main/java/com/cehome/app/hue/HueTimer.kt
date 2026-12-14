package com.cehome.app.hue

import java.time.LocalDateTime
import java.time.ZoneOffset

/**
 * "Turn off in…": a timer of the bridge itself (the older v1 API, v2 has none), so it fires with Cehome closed and the
 * phone away. [id] is the bridge's schedule, [endsAt] the moment it turns off (epoch milliseconds).
 */
data class HueTimer(val id: String, val endsAt: Long) {
    companion object {
        /** From the bridge's "starttime" (UTC) and "PT00:15:00"; null if it is not a timer. */
        fun endsAt(starttime: String, localtime: String): Long? = runCatching {
            val (h, m, s) = Regex("^PT(\\d\\d):(\\d\\d):(\\d\\d)$").find(localtime)!!.destructured
            val start = LocalDateTime.parse(starttime).toInstant(ZoneOffset.UTC).toEpochMilli()
            start + (h.toLong() * 3600 + m.toLong() * 60 + s.toLong()) * 1000
        }.getOrNull()

        fun duration(minutes: Int): String = "PT%02d:%02d:00".format(java.util.Locale.ROOT, minutes / 60, minutes % 60)
    }
}
