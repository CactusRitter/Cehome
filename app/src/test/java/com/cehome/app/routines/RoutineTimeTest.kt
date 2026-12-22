package com.cehome.app.routines

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.random.Random

class RoutineTimeTest {
    private val zone = ZoneId.of("Europe/Vienna")
    private val vienna = HomePlace(48.21, 16.37)
    private fun at(day: LocalDate, minute: Int) = day.atTime(minute / 60, minute % 60).atZone(zone)
    private fun clock(h: Int, m: Int = 0) = TimeOfDay.Clock(h * 60 + m)

    /** Thousands of routines at any time of any day (the ones the clocks change too), against looking day by day. */
    @Test fun theNextTimeIsTheFirstThatFits() {
        val random = Random(20261222)
        repeat(4_000) { turn ->
            val now = at(LocalDate.of(2026, 1, 1).plusDays(random.nextLong(0, 900)), random.nextInt(1440)).plusSeconds(random.nextLong(60))
            val days = ALL_DAYS.filter { random.nextBoolean() }.toSet().ifEmpty { setOf(3) }
            val time = if (random.nextBoolean()) TimeOfDay.Clock(random.nextInt(1440)) else TimeOfDay.Sun(random.nextBoolean(), random.nextInt(-120, 121))
            val next = RoutineTime.next(Starter.At(time, days), now, vienna)!!
            val expected = (0L..8L).map { now.toLocalDate().plusDays(it) }.filter { it.dayOfWeek.value in days }
                .map { at(it, RoutineTime.minuteOf(time, it, vienna, zone)!!) }.first { it.isAfter(now) }
            assertEquals("turn $turn: $time on $days after $now", expected, next)
        }
    }

    @Test fun aDayWithoutSunHasNoSunrise() {
        val north = HomePlace(78.2, 15.6)
        assertNull(RoutineTime.sun(LocalDate.of(2026, 12, 21), north.latitude, north.longitude, 60))
        assertNull(RoutineTime.sun(LocalDate.of(2026, 6, 21), north.latitude, north.longitude, 120))
        assertNull(RoutineTime.holds(Condition.Daylight(true), at(LocalDate.of(2026, 12, 21), 720), north))
    }

    @Test fun sunsetPlusALotStaysInTheDay() {
        val day = LocalDate.of(2026, 6, 21)
        assertEquals(1439, RoutineTime.minuteOf(TimeOfDay.Sun(false, 600), day, vienna, zone))
        assertEquals(0, RoutineTime.minuteOf(TimeOfDay.Sun(true, -600), day, vienna, zone))
    }

    @Test fun betweenTwoTimes() {
        val day = LocalDate.of(2026, 12, 22)
        fun holds(from: TimeOfDay, to: TimeOfDay, h: Int, m: Int = 0) = RoutineTime.holds(Condition.Between(from, to), at(day, h * 60 + m), vienna)!!
        assertTrue(holds(clock(8), clock(12), 8))
        assertTrue(holds(clock(8), clock(12), 11, 59))
        assertFalse(holds(clock(8), clock(12), 12))
        // Over midnight.
        for ((h, inside) in listOf(21 to false, 22 to true, 23 to true, 0 to true, 6 to true, 7 to false, 12 to false)) assertEquals("$h", inside, holds(clock(22), clock(7), h))
        // From eight to eight is the whole day, not a moment that never comes.
        for (h in listOf(0, 8, 20)) assertTrue("$h", holds(clock(8), clock(8), h))
        assertNull(RoutineTime.holds(Condition.Between(TimeOfDay.Sun(false), clock(23)), at(day, 1200), null))
    }

    @Test fun daysAndDates() {
        fun holds(c: Condition, date: LocalDate) = RoutineTime.holds(c, at(date, 600), null)!!
        val christmas = Condition.Dates(1224, 106)
        for ((date, inside) in listOf(LocalDate.of(2026, 12, 23) to false, LocalDate.of(2026, 12, 24) to true, LocalDate.of(2027, 1, 6) to true, LocalDate.of(2027, 1, 7) to false))
            assertEquals("$date", inside, holds(christmas, date))
        assertTrue(holds(Condition.Dates(601, 831), LocalDate.of(2026, 6, 1)))
        assertFalse(holds(Condition.Dates(601, 831), LocalDate.of(2026, 9, 1)))
        assertTrue(holds(Condition.Dates(229, 229), LocalDate.of(2028, 2, 29)))
        assertFalse(holds(Condition.Days(setOf(7)), LocalDate.of(2026, 12, 22)))
    }

    @Test fun aRoutineForOneDayRunsThatDayOnly() {
        val once = Starter.At(clock(9), days = emptySet(), date = "2026-12-24")
        val eve = at(LocalDate.of(2026, 12, 22), 600)
        assertEquals(ZonedDateTime.of(2026, 12, 24, 9, 0, 0, 0, zone), RoutineTime.next(once, eve, null))
        assertNull(RoutineTime.next(once, at(LocalDate.of(2026, 12, 24), 540), null))
        assertNull(RoutineTime.next(once.copy(date = "nonsense"), eve, null))
        assertNull(RoutineTime.next(Starter.At(clock(9), days = emptySet()), eve, null))
    }
}
