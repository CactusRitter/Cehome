package com.cehome.app.home

import com.cehome.app.FakeBridge
import com.cehome.app.TestApp
import com.cehome.app.googleLight
import com.cehome.app.onWifi
import com.cehome.app.pairWith
import com.cehome.app.testApp
import com.google.home.PermissionsState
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

/** Where the house is read from and given orders, at home and away. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestApp::class)
class HouseTest {
    private lateinit var app: TestApp
    private val bridge = FakeBridge()
    private val home get() = app.home
    private val google get() = app.googleHome
    private fun load() = runBlocking { home.loadNow() }
    private fun HomeState.room(name: String) = rooms.first { it.name == name }

    @Before fun start() {
        app = testApp()
        app.pairWith(bridge)
        google.rooms = listOf(Room("g1", "Salón", listOf(googleLight("a", "Techo").copy(colors = true, whites = true), googleLight("b", "Luz de pie")), source = Source.GOOGLE))
        google.speakers = listOf(Media("m1", "Nest", "Salón", true, true, 0.3f, null))
    }

    @After fun close() = bridge.close()

    @Test fun atHomeTheLightsAreTheBridgesAndTheSpeakersGoogles() {
        val state = load()
        assertEquals(Source.HUE, state.lightsFrom)
        assertEquals(listOf("Despacho", "Dormitorio", "Salón"), state.rooms.map { it.name })
        assertEquals(listOf("Nest"), state.media.map { it.name })
        assertEquals(listOf("Leer"), state.room("Salón").scenes.map { it.name })
        assertEquals(listOf("Flexo"), state.room("Despacho").lamps.map { it.name })
        assertTrue(state.room("Despacho").hasPlug)
        assertNull(state.problem)
    }

    @Test fun awayTheScenesAreReplayedLightByLight() {
        load()
        app.onWifi(false)
        val state = load()
        assertEquals(Source.GOOGLE, state.lightsFrom)
        val scene = state.room("Salón").scenes.single()
        assertEquals("Leer", scene.name)
        runBlocking { home.recallScene(scene) }
        assertEquals(setOf("level a 0.7", "color a ${LightColor.White(370)}", "off b"), google.orders.toSet())
        assertTrue(bridge.orders.isEmpty())
    }

    @Test fun onAnotherWifiItIsGoogleHome() {
        load()
        bridge.alive = false
        assertEquals(Source.GOOGLE, load().lightsFrom)
    }

    /** Somebody else's bridge at the same address gets no orders: it does not have our certificate. */
    @Test fun anotherBridgeIsNotOurs() {
        load()
        assertTrue(home.bridge.pinned)
        val other = FakeBridge()
        home.bridge.port = other.server.port
        assertFalse(runBlocking { home.bridgeAnswers() })
        assertEquals(Source.GOOGLE, load().lightsFrom)
        assertTrue(runCatching { runBlocking { home.bridge.put("/clip/v2/resource/light/l1", org.json.JSONObject()) } }.isFailure)
        assertTrue(other.orders.isEmpty())
        other.close()
    }

    @Test fun whatIsWrongIsSaid() {
        google.unreachable = true
        bridge.alive = false
        val nothing = load()
        assertEquals(Problem.UNREACHABLE, nothing.problem)
        assertNull(nothing.lightsFrom)
        home.bridge.forget()
        google.permission.value = PermissionsState.NOT_GRANTED
        assertEquals(Problem.NOT_SET_UP, load().problem)
    }

    @Test fun speakersStayWhileGoogleFails() {
        load()
        google.unreachable = true
        assertEquals(listOf("Nest"), load().media.map { it.name })
        // Also with Cehome just opened.
        assertEquals(listOf("Nest"), MediaMemory(app).last().map { it.name })
    }

    @Test fun aPlugChosenAsALightGoesWithTheRoom() {
        home.plugsAsLights = setOf("Despacho/Ordenador")
        val state = load()
        assertEquals(setOf("Flexo", "Ordenador"), state.room("Despacho").lamps.map { it.name }.toSet())
        runBlocking { home.switchRoom(state.room("Despacho"), false) }
        assertEquals(false, bridge.on("p1"))
    }

    @Test fun roomsFollowTheOrderChosen() {
        home.roomOrder = listOf("salón", "Cocina", "Dormitorio")
        assertEquals(listOf("Salón", "Dormitorio", "Despacho"), load().rooms.map { it.name })
    }

    @Test fun theBrightnessOfARoomNeverReachesItsPlug() {
        val state = load()
        home.setRoomLevel(state.room("Despacho"), 0.25f)
        val end = System.currentTimeMillis() + 5_000
        while (!bridge.touched("l4") && System.currentTimeMillis() < end) Thread.sleep(50)
        assertEquals(25.0, bridge.orders.single().body.getJSONObject("dimming").getDouble("brightness"), 0.01)
        assertEquals(0.25f, home.state.value.room("Despacho").lamps.single().level)
    }

    @Test fun anOrderTheHouseRefusesIsUndoneOnScreen() {
        val lamp = load().room("Dormitorio").lamps.single()
        bridge.answers["/clip/v2/resource/light/l3"] = ArrayDeque(listOf(500))
        home.setLight(lamp, false)
        assertFalse(home.state.value.room("Dormitorio").lamps.single().on)
        val end = System.currentTimeMillis() + 5_000
        while (!home.state.value.room("Dormitorio").lamps.single().on && System.currentTimeMillis() < end) Thread.sleep(50)
        assertTrue(home.state.value.room("Dormitorio").lamps.single().on)
    }

    @Test fun scenesSurviveBeingKept() {
        val recipes = mapOf("Salón" to listOf(SceneRecipe("Leer", listOf(SceneStep("Techo", true, 0.7f, LightColor.White(370)), SceneStep("Tira", true, null, LightColor.Xy(0.3f, 0.4f)), SceneStep("Mesa", false, null, null)))))
        assertEquals(recipes, SceneCache.read(SceneCache.write(recipes)))
        assertEquals(emptyMap<String, Any>(), SceneCache.read("nope"))
    }
}
