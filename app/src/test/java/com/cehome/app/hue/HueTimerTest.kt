package com.cehome.app.hue

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HueTimerTest {
    @Test fun durationAsTheBridgeWritesIt() {
        assertEquals("PT00:15:00", HueTimer.duration(15))
        assertEquals("PT02:00:00", HueTimer.duration(120))
    }

    @Test fun endIsStartPlusDurationInUtc() {
        assertEquals(1_000_000_000L + 900_000L, HueTimer.endsAt("1970-01-12T13:46:40", "PT00:15:00"))
    }

    @Test fun otherSchedulesAreNotTimers() {
        assertNull(HueTimer.endsAt("2026-12-14T10:00:00", "W127/T07:00:00"))
    }
}
