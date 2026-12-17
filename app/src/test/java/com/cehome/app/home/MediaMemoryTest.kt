package com.cehome.app.home

import org.junit.Assert.assertEquals
import org.junit.Test

class MediaMemoryTest {
    private var disk: String? = null
    private val memory = MediaMemory({ disk }, { disk = it })
    private fun media(id: String, on: Boolean? = true, room: String? = "Salón") = Media(id, id, room, online = true, on = on, volume = 0.6f, playing = null, screen = id == "tv")

    @Test fun whatWasSeenIsThereOnTheNextStart() {
        val list = listOf(media("hub", room = null), media("tv", on = null))
        memory.settle(emptyList(), list)
        assertEquals(list, memory.last())
    }

    @Test fun oneLeftOutOfAReadingStays() {
        val both = listOf(media("hub"), media("tv"))
        assertEquals(both, memory.settle(both, listOf(media("tv"))))
        assertEquals(both, memory.settle(both, emptyList()))
    }

    @Test fun oneThatIsGoneGoesInTheEnd() {
        var shown = listOf(media("hub"), media("tv"))
        repeat(MediaMemory.PATIENCE) { shown = memory.settle(shown, listOf(media("tv"))) }
        assertEquals(listOf(media("tv")), shown)
        assertEquals(shown, memory.last())
    }

    @Test fun aNewReadingReplacesTheOldState() {
        assertEquals(listOf(media("tv", on = false)), memory.settle(listOf(media("tv")), listOf(media("tv", on = false))))
    }
}
