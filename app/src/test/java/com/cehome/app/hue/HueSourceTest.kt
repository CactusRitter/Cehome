package com.cehome.app.hue

import com.cehome.app.FakeBridge
import com.cehome.app.TestApp
import com.cehome.app.home.LightColor
import com.cehome.app.pairWith
import com.cehome.app.testApp
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** What the bridge tells by itself (its event stream) and its timers. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestApp::class)
class HueSourceTest {
    private val bridge = FakeBridge()
    private lateinit var hue: HueSource

    @Before fun start() {
        val app = testApp()
        app.pairWith(bridge)
        hue = HueSource(app.home.bridge)
        runBlocking { hue.load() }
    }

    @After fun close() = bridge.close()

    private fun lamp(name: String) = hue.rooms().flatMap { it.lights }.first { it.name == name }

    /** Listens to a stream with [events]; whether each change asked for reading the house again. */
    private fun hear(vararg events: String): List<Boolean> {
        bridge.events = events.joinToString("") { "id: 1\ndata: $it\n\n" }
        val changes = mutableListOf<Boolean>()
        val end = CountDownLatch(1)
        hue.listen({ changes += it }, { end.countDown() })
        assertTrue(end.await(10, TimeUnit.SECONDS))
        return changes
    }

    @Test fun aChangeTouchesOnlyWhatItSays() {
        val heard = hear("""[{"type":"update","data":[{"id":"l1","type":"light","on":{"on":false}},{"id":"l3","type":"light","dimming":{"brightness":12.5}},{"id":"unknown","on":{"on":true}}]}]""")
        assertEquals(listOf(false), heard)
        assertFalse(lamp("Techo").on)
        assertEquals(0.8f, lamp("Techo").level!!, 0.001f)
        assertEquals(LightColor.White(370), lamp("Techo").color)
        assertEquals(0.125f, lamp("Mesa").level!!, 0.001f)
        assertTrue(lamp("Mesa").on)
    }

    @Test fun aWhiteThatBecomesAColour() {
        hear("""[{"type":"update","data":[{"id":"l1","color_temperature":{"mirek":null,"mirek_valid":false},"color":{"xy":{"x":0.2,"y":0.3}}}]}]""")
        assertEquals(LightColor.Xy(0.2f, 0.3f), lamp("Techo").color)
    }

    @Test fun somethingNewMeansReadingTheHouseAgain() {
        assertEquals(listOf(true), hear("""[{"type":"add","data":[{"id":"new","type":"light"}]}]"""))
        assertEquals(emptyList<Boolean>(), hear("not json", "[]", """[{"type":"update","data":[{"id":"unknown","on":{"on":true}}]}]"""))
    }

    @Test fun aLightWithoutPowerCannotBeReached() {
        bridge.house = FakeBridge.HOUSE.replace("\"data\":[", """"data":[{"id":"z1","type":"zigbee_connectivity","owner":{"rid":"d3","rtype":"device"},"status":"connectivity_issue"},""")
        runBlocking { hue.load() }
        assertFalse(lamp("Mesa").reachable)
        assertTrue(lamp("Techo").reachable)
        assertFalse(hue.rooms().first { it.name == "Dormitorio" }.anyOn)
    }

    @Test fun aTimerIsFoundReplacedAndCancelled() {
        bridge.schedules = """{"3":{"name":"Cehome /lights/l1","starttime":"2026-12-22T20:00:00","localtime":"PT00:15:00"},"4":{"name":"Otra","starttime":"2026-12-22T20:00:00","localtime":"PT01:00:00"}}"""
        assertEquals("3", runBlocking { hue.timer("l1") }!!.id)
        assertNull(runBlocking { hue.timer("l3") })
        runBlocking { hue.setTimer("l1", 90) }
        assertEquals(listOf("DELETE /schedules/3", "POST /schedules"), bridge.old.map { it.first })
        val new = bridge.old.last().second
        assertEquals("PT01:30:00", new.getString("localtime"))
        assertEquals("/api/key/lights/l1/state", new.getJSONObject("command").getString("address"))
        bridge.old.clear()
        runBlocking { hue.setTimer("l1", null) }
        assertEquals(listOf("DELETE /schedules/3"), bridge.old.map { it.first })
    }
}
