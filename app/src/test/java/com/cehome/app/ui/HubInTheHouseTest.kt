package com.cehome.app.ui

import com.cehome.app.home.HomeState
import com.cehome.app.home.Media
import com.cehome.app.hub.HubLink
import com.cehome.app.hub.HubState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Hub among the speakers: at home it speaks for itself, with Google Home or without it. */
class HubInTheHouseTest {
    private val hub = HubState(enabled = true, link = HubLink.CONNECTED, name = "Hub", on = false)
    private val nest = Media("m1", "Nest", "Salón", online = true, on = true, volume = 0.3f, playing = null)
    private val fromGoogle = Media("g7", "Hub", "Salón", online = true, on = true, volume = 0.9f, playing = null)

    @Test fun whatTheHubSaysCountsMoreThanGoogle() {
        val seen = HomeState(media = listOf(nest, fromGoogle)).withHub(hub).media
        assertEquals(listOf("m1", "g7"), seen.map { it.id })
        assertFalse(seen[1].on!!)
        assertEquals("Salón", seen[1].room)
        assertEquals(nest, seen[0])
    }

    @Test fun withoutGoogleTheHubIsStillThere() {
        val seen = HomeState(media = listOf(nest)).withHub(hub.copy(on = true)).media
        assertEquals(listOf("m1", HUB_MEDIA), seen.map { it.id })
        assertTrue(seen[1].on!!)
        assertTrue(seen[1].online)
        assertEquals("m:" + HUB_MEDIA, device(seen[1]).stable)
    }

    @Test fun awayFromHomeNothingIsAdded() {
        val house = HomeState(media = listOf(nest))
        for (link in HubLink.entries - HubLink.CONNECTED) assertEquals(house, house.withHub(hub.copy(link = link)))
        assertEquals(house, house.withHub(HubState()))
        assertEquals(house, house.withHub(hub.copy(on = null)))
    }
}
