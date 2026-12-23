package com.cehome.app.routines

import android.content.Context
import com.cehome.app.R
import com.cehome.app.hub.HubMode
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

/** The words for routines (a title and a line under it), usable from screens and from notifications alike. */
object RoutineText {
    private fun Context.s(id: Int, vararg args: Any): String = getString(id, *args)
    private fun locale(context: Context): Locale = context.resources.configuration.locales[0]

    fun clock(minutes: Int): String = "%02d:%02d".format(minutes / 60, minutes % 60)

    fun duration(seconds: Int): String = when {
        seconds < 60 -> "$seconds s"
        seconds < 3600 && seconds % 60 != 0 -> "${seconds / 60} min ${seconds % 60} s"
        seconds < 3600 || seconds % 3600 != 0 -> "${seconds / 60} min"
        else -> "${seconds / 3600} h"
    }

    /** "At sunset", "30 min before sunrise", "At 07:15" — the start of a sentence. */
    fun at(context: Context, time: TimeOfDay): String = when (time) {
        is TimeOfDay.Clock -> context.s(R.string.at_clock, clock(time.minutes))
        is TimeOfDay.Sun -> sun(context, time, R.string.at_sunrise, R.string.at_sunset)
    }

    /** "sunset", "30 min before sunrise", "07:15" — inside a sentence ("between … and …"). */
    fun point(context: Context, time: TimeOfDay): String = when (time) {
        is TimeOfDay.Clock -> context.s(R.string.point_clock, clock(time.minutes))
        is TimeOfDay.Sun -> sun(context, time, R.string.point_sunrise, R.string.point_sunset)
    }

    private fun sun(context: Context, time: TimeOfDay.Sun, rise: Int, set: Int): String {
        val base = context.s(if (time.rise) rise else set)
        val noun = context.s(if (time.rise) R.string.noun_sunrise else R.string.noun_sunset)
        return when {
            time.offset < 0 -> context.s(R.string.sun_before, "${-time.offset} min", noun)
            time.offset > 0 -> context.s(R.string.sun_after, "${time.offset} min", noun)
            else -> base
        }
    }

    fun days(context: Context, days: Set<Int>): String = when (days) {
        ALL_DAYS -> context.s(R.string.days_all)
        (1..5).toSet() -> context.s(R.string.days_weekdays)
        setOf(6, 7) -> context.s(R.string.days_weekend)
        else -> days.sorted().joinToString(", ") { DayOfWeek.of(it).getDisplayName(TextStyle.SHORT, locale(context)) }
    }

    fun dayLetter(context: Context, day: Int): String = DayOfWeek.of(day).getDisplayName(TextStyle.NARROW, locale(context))

    fun dayName(context: Context, day: Int): String = DayOfWeek.of(day).getDisplayName(TextStyle.SHORT, locale(context))

    /** A day of the year written as MMdd, as "24 Dec". */
    fun dayOfYear(context: Context, mmdd: Int): String =
        LocalDate.of(2000, mmdd / 100, mmdd % 100).format(DateTimeFormatter.ofPattern("d MMM", locale(context)))

    fun date(context: Context, iso: String): String = runCatching {
        LocalDate.parse(iso).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale(context)))
    }.getOrDefault(iso)

    fun device(context: Context, d: DeviceRef): String = d.name ?: context.s(R.string.room_all, d.room)

    /** "A, B and C". */
    fun list(context: Context, items: List<String>): String = when (items.size) {
        0 -> ""
        1 -> items[0]
        else -> context.s(R.string.list_and, items.dropLast(1).joinToString(", "), items.last())
    }

    fun starter(context: Context, s: Starter): Pair<String, String> = when (s) {
        is Starter.At -> at(context, s.time) to (s.date?.let { context.s(R.string.only_on, date(context, it)) } ?: days(context, s.days))
        Starter.Arrive -> context.s(R.string.starter_arrive) to ""
        Starter.Leave -> context.s(R.string.starter_leave) to ""
        is Starter.Changes -> context.s(if (s.on) R.string.starter_turns_on else R.string.starter_turns_off, device(context, s.device)) to
            context.s(R.string.starter_changes_note)
    }

    fun condition(context: Context, c: Condition): Pair<String, String> = when (c) {
        is Condition.Between -> context.s(R.string.cond_between, point(context, c.from), point(context, c.to)) to ""
        is Condition.Daylight -> context.s(if (c.day) R.string.cond_day else R.string.cond_night) to context.s(R.string.cond_sun_note)
        is Condition.Days -> days(context, c.days) to ""
        is Condition.Dates -> context.s(R.string.cond_dates, dayOfYear(context, c.from), dayOfYear(context, c.to)) to ""
        is Condition.Presence -> context.s(if (c.home) R.string.cond_home else R.string.cond_away) to ""
        is Condition.DeviceIs -> when (c.state) {
            DeviceState.ON -> context.s(R.string.cond_device_on, device(context, c.device))
            DeviceState.OFF -> context.s(R.string.cond_device_off, device(context, c.device))
            DeviceState.ABOVE -> context.s(R.string.cond_device_above, device(context, c.device), c.level)
            DeviceState.BELOW -> context.s(R.string.cond_device_below, device(context, c.device), c.level)
        } to (if (c.device.name != null) c.device.room else "")
    }

    fun mode(context: Context, mode: HubMode): String = when (mode) {
        HubMode.DIRECT -> context.s(R.string.hub_direct)
        HubMode.AUTO -> context.s(R.string.hub_auto)
        HubMode.STEREO -> context.s(R.string.hub_stereo)
        HubMode.DOLBY_MUSIC -> "Dolby Music"
        HubMode.DOLBY_MOVIE -> "Dolby Movie"
        HubMode.DTS -> "DTS Neural:X"
        HubMode.NIGHT -> context.s(R.string.hub_night)
    }

    fun step(context: Context, s: Step): Pair<String, String> = when (s) {
        is Step.Lights -> {
            val names = list(context, s.targets.map { device(context, it) })
            val title = context.s(when (s.mode) { LightMode.ON -> R.string.step_lights_on; LightMode.OFF -> R.string.step_lights_off; LightMode.ADJUST -> R.string.step_lights_adjust }, names)
            val parts = buildList {
                if (s.mode != LightMode.OFF) add(s.level?.let { "$it %" } ?: context.s(R.string.as_it_was))
                if (s.mode != LightMode.OFF && s.color != null) add(context.s(R.string.with_color))
                if (s.fade > 0) add(context.s(R.string.fade_in, duration(s.fade)))
                if (s.offAfter != null) add(context.s(R.string.off_after_short, duration(s.offAfter * 60)))
            }
            title to parts.joinToString(" · ")
        }
        is Step.Scene -> context.s(R.string.step_scene, s.scene) to s.room
        Step.AllOff -> context.s(R.string.action_all_off) to context.s(R.string.all_off_note)
        is Step.Plug -> context.s(if (s.on) R.string.step_plug_on else R.string.step_plug_off, s.device.name.orEmpty()) to s.device.room
        is Step.Wait -> context.s(R.string.step_wait, duration(s.seconds)) to ""
        is Step.Music -> context.s(R.string.step_music, s.title) to s.device
        Step.MusicPause -> context.s(R.string.action_music_pause) to ""
        is Step.MusicVolume -> context.s(R.string.step_music_volume, s.percent) to ""
        is Step.Media -> s.name to listOfNotNull(
            s.on?.let { context.s(if (it) R.string.turn_on else R.string.turn_off) },
            s.volume?.let { context.s(R.string.volume_at, it) },
        ).joinToString(" · ")
        is Step.Hub -> "Surround Hub X" to listOfNotNull(
            s.on?.let { context.s(if (it) R.string.turn_on else R.string.turn_off) },
            s.sourceName.takeIf { s.source != null && it.isNotEmpty() },
            s.mode?.let { mode(context, it) },
            s.volume?.let { context.s(R.string.volume_at_plain, it) },
        ).joinToString(" · ")
        is Step.Notify -> context.s(R.string.step_notify) to "«${s.text}»"
        is Step.Run -> context.s(R.string.step_run, s.name) to ""
    }

    /** The line under a routine's card: what starts it, or its steps for one run by hand. */
    fun summary(context: Context, r: Routine): String = when {
        r.steps.isEmpty() -> context.s(R.string.routine_no_steps)
        r.manual -> context.resources.getQuantityString(R.plurals.steps_count, r.steps.size, r.steps.size)
        else -> r.starters.first().let { s ->
            when (s) {
                is Starter.At -> at(context, s.time) + (if (s.date == null && s.days != ALL_DAYS) " · " + days(context, s.days) else "")
                else -> starter(context, s).first
            }
        } + if (r.conditions.isNotEmpty()) " · " + context.s(R.string.with_conditions) else ""
    }
}
