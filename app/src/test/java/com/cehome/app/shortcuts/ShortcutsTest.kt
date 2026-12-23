package com.cehome.app.shortcuts

import com.cehome.app.FakeBridge
import com.cehome.app.TestApp
import com.cehome.app.home.HomeState
import com.cehome.app.home.Media
import com.cehome.app.onWifi
import com.cehome.app.pairWith
import com.cehome.app.routines.Routine
import com.cehome.app.routines.Starter
import com.cehome.app.routines.Step
import com.cehome.app.testApp
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The widget and the tiles: what they show with Cehome closed, and what a tap does. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestApp::class)
class ShortcutsTest {
    private lateinit var app: TestApp
    private val bridge = FakeBridge()

    @Before fun start() {
        app = testApp()
        app.pairWith(bridge)
        app.googleHome.speakers = listOf(Media("m1", "Nest", "Salón", true, true, 0.3f, null))
        Shortcuts.busy.value = emptySet(); Shortcuts.failed.value = emptySet()
        runBlocking { Shortcuts.publish(app, app.home.loadNow()) }
    }

    @After fun close() = bridge.close()

    private fun tap(key: String) = runBlocking { Shortcuts.tap(app, key) }
    private fun failed(key: String) = key in Shortcuts.failed.value

    @Test fun favouritesInTheirOrderOrElseTheRooms() {
        assertEquals(listOf("Despacho", "Dormitorio", "Salón"), Shortcuts.items(app).map { it.name })
        val keys = listOf("m:m1", "l:Despacho/Ordenador", "gone", "r:Salón")
        keys.forEach(app.settings::toggleFavorite)
        assertEquals(listOf("Nest", "Ordenador", "Salón"), Shortcuts.items(app).map { it.name })
        // A plug asks for the phone's lock.
        assertTrue(Shortcuts.favorite(app, 1)!!.plug)
        assertEquals(null, Shortcuts.favorite(app, 3))
    }

    @Test fun favouritesNoneOfWhichIsHereGiveWayToTheRooms() {
        app.settings.toggleFavorite("l:Salón/Lámpara vieja")
        assertEquals(listOf("Despacho", "Dormitorio", "Salón"), Shortcuts.items(app).map { it.name })
    }

    @Test fun theWidgetCountsTheLightsAndNoPlug() {
        val (on, total) = Shortcuts.lights(app)
        assertTrue(on > 0)
        assertEquals(app.home.state.value.rooms.flatMap { it.lights }.count { !it.plug }, total)
        tap(Shortcuts.ALL_OFF)
        assertEquals(0 to total, Shortcuts.lights(app))
    }

    @Test fun aTapSwitchesARoomWithoutItsPlug() {
        tap("r:Despacho")
        assertEquals(listOf("light/l4"), bridge.orders.map { it.path })
        assertFalse(Shortcuts.items(app).first { it.name == "Despacho" }.on)
        assertFalse(failed("r:Despacho"))
        assertTrue(Shortcuts.busy.value.isEmpty())
    }

    @Test fun allOffIsEveryRoomAndNoPlug() {
        assertTrue(Shortcuts.anyLightOn(app))
        tap(Shortcuts.ALL_OFF)
        assertEquals(setOf("light/l1", "light/l2", "light/l3", "light/l4"), bridge.orders.map { it.path }.toSet())
        assertFalse(Shortcuts.anyLightOn(app))
    }

    @Test fun allOffSaysWhenTheHouseCannotBeReached() {
        app.onWifi(false)
        app.googleHome.unreachable = true
        tap(Shortcuts.ALL_OFF)
        assertTrue(failed(Shortcuts.ALL_OFF))
        // What the widget knew stays.
        assertEquals(3, Shortcuts.items(app).size)
    }

    @Test fun aDeviceThatIsGoneFails() {
        tap("l:Salón/Lámpara vieja")
        assertTrue(failed("l:Salón/Lámpara vieja"))
        assertTrue(bridge.orders.isEmpty())
    }

    @Test fun speakersStayWhileGoogleSaysNothing() {
        app.settings.toggleFavorite("m:m1")
        runBlocking { Shortcuts.publish(app, app.home.state.value.copy(media = emptyList())) }
        assertEquals(listOf("Nest"), Shortcuts.items(app).map { it.name })
        runBlocking { Shortcuts.publish(app, HomeState(loading = false)) }
        assertEquals(listOf("Nest"), Shortcuts.items(app).map { it.name })
    }

    @Test fun onlyRoutinesByHandAreOffered() {
        app.routines.save(Routine("a", "Cine", steps = listOf(Step.AllOff)))
        app.routines.save(Routine("b", "Vacía"))
        app.routines.save(Routine("c", "Al llegar", listOf(Starter.Arrive), steps = listOf(Step.AllOff)))
        assertEquals(listOf(Shortcuts.ROUTINE + "a"), Shortcuts.routines(app).map { it.key })
    }
}
