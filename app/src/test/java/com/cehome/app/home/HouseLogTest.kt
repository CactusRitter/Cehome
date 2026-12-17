package com.cehome.app.home

import org.junit.Assert.assertEquals
import org.junit.Test

class HouseLogTest {
    @Test fun onlyChangesAreWritten() {
        val lines = mutableListOf<String>()
        val log = HouseLog { tag, text -> lines += "$tag $text" }
        log.note("Google Home", "TV", "on")
        log.note("Google Home", "TV", "on")
        log.note("Google Home", "Hub", "on")
        log.note("Google Home", "TV", "off")
        log.note("Google Home", "TV", "on")
        log.note("Home", "", "away")
        assertEquals(listOf("Google Home TV: on", "Google Home Hub: on", "Google Home TV: off", "Google Home TV: on", "Home away"), lines)
    }
}
