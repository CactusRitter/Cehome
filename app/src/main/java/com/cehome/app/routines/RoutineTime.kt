package com.cehome.app.routines

import java.time.LocalDate
import java.time.ZonedDateTime
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

/** Times of the routines: sunrise and sunset at home, the next time a routine starts, and the time conditions. */
object RoutineTime {
    private fun rad(d: Double) = Math.toRadians(d)
    private fun deg(r: Double) = Math.toDegrees(r)

    /**
     * Sunrise and sunset on [date] at [latitude]/[longitude], in minutes since local midnight for a zone [offsetMinutes]
     * from UTC (the usual approximation, within a minute or two). Null where the sun does not rise or set that day.
     */
    fun sun(date: LocalDate, latitude: Double, longitude: Double, offsetMinutes: Int): Pair<Int, Int>? {
        val n = date.dayOfYear
        val gamma = 2 * Math.PI / 365 * (n - 1)
        val eqTime = 229.18 * (0.000075 + 0.001868 * cos(gamma) - 0.032077 * sin(gamma) - 0.014615 * cos(2 * gamma) - 0.040849 * sin(2 * gamma))
        val decl = 0.006918 - 0.399912 * cos(gamma) + 0.070257 * sin(gamma) - 0.006758 * cos(2 * gamma) + 0.000907 * sin(2 * gamma) -
            0.002697 * cos(3 * gamma) + 0.00148 * sin(3 * gamma)
        val lat = rad(latitude)
        val cosHa = cos(rad(90.833)) / (cos(lat) * cos(decl)) - tan(lat) * tan(decl)
        if (cosHa < -1 || cosHa > 1) return null
        val ha = deg(acos(cosHa))
        val noon = 720 - 4 * longitude - eqTime
        fun local(utc: Double) = ((utc + offsetMinutes).roundToInt() % 1440 + 1440) % 1440
        return local(noon - 4 * ha) to local(noon + 4 * ha)
    }

    /** The minute of the day [time] falls on at [date] (null for the sun without a place). */
    fun minuteOf(time: TimeOfDay, date: LocalDate, place: HomePlace?, zone: java.time.ZoneId): Int? = when (time) {
        is TimeOfDay.Clock -> time.minutes
        is TimeOfDay.Sun -> place?.let {
            val offset = zone.rules.getOffset(date.atStartOfDay(zone).toInstant().plusSeconds(12 * 3600)).totalSeconds / 60
            sun(date, it.latitude, it.longitude, offset)?.let { (rise, set) -> ((if (time.rise) rise else set) + time.offset).coerceIn(0, 1439) }
        }
    }

    /** When [starter] next starts after [after], or null (never again, or the sun without a place). */
    fun next(starter: Starter.At, after: ZonedDateTime, place: HomePlace?): ZonedDateTime? {
        val zone = after.zone
        val once = starter.date?.let { runCatching { LocalDate.parse(it) }.getOrNull() ?: return null }
        for (d in 0..370) {
            val date = after.toLocalDate().plusDays(d.toLong())
            if (once != null && date != once) { if (date.isAfter(once)) return null else continue }
            if (once == null && date.dayOfWeek.value !in starter.days) continue
            val minute = minuteOf(starter.time, date, place, zone) ?: return null
            // The time on the clock, not so many minutes after midnight: the day the clocks change those are an hour apart.
            val at = date.atTime(minute / 60, minute % 60).atZone(zone)
            if (at.isAfter(after)) return at
        }
        return null
    }

    /** Whether a time condition holds at [now]; null when it cannot be known (the sun without a place). */
    fun holds(condition: Condition, now: ZonedDateTime, place: HomePlace?): Boolean? {
        val date = now.toLocalDate()
        val minute = now.hour * 60 + now.minute
        return when (condition) {
            is Condition.Between -> {
                val from = minuteOf(condition.from, date, place, now.zone) ?: return null
                val to = minuteOf(condition.to, date, place, now.zone) ?: return null
                // From a time to the same time is the whole day.
                if (from < to) minute in from until to else minute >= from || minute < to
            }
            is Condition.Daylight -> {
                val p = place ?: return null
                val offset = now.offset.totalSeconds / 60
                val (rise, set) = sun(date, p.latitude, p.longitude, offset) ?: return null
                (minute in rise until set) == condition.day
            }
            is Condition.Days -> now.dayOfWeek.value in condition.days
            is Condition.Dates -> {
                val today = now.monthValue * 100 + now.dayOfMonth
                if (condition.from <= condition.to) today in condition.from..condition.to else today >= condition.from || today <= condition.to
            }
            else -> null
        }
    }

}
