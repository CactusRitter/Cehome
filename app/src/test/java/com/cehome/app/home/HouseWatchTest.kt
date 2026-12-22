package com.cehome.app.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HouseWatchTest {
    private fun house(on: Boolean, session: Int, from: Source? = Source.HUE, loading: Boolean = false) = HomeState(
        rooms = listOf(Room("1", "Pasillo", listOf(Light("l", "Techo", on, 0.5f, false, true, Source.HUE)), source = Source.HUE)),
        lightsFrom = from, loading = loading, session = session,
    )

    @Test fun aChangeSeenWhileLookingCounts() {
        val watch = HouseWatch()
        assertNull(watch.before(house(on = false, session = 1)))
        assertEquals(house(on = false, session = 1).rooms, watch.before(house(on = true, session = 1)))
    }

    @Test fun whatChangedWhileCehomeWasClosedDoesNot() {
        val watch = HouseWatch()
        watch.before(house(on = false, session = 1))
        // Opened hours later: first the old house, being read again, and then how it is now.
        assertNull(watch.before(house(on = false, session = 2, loading = true)))
        assertNull(watch.before(house(on = true, session = 2)))
        // From here on, changes count again.
        assertEquals(house(on = true, session = 2).rooms, watch.before(house(on = false, session = 2)))
    }

    @Test fun theBridgeAndGoogleAreNotCompared() {
        val watch = HouseWatch()
        watch.before(house(on = false, session = 1))
        assertNull(watch.before(house(on = true, session = 1, from = Source.GOOGLE)))
        assertNull(watch.before(house(on = true, session = 1, from = null)))
    }
}
