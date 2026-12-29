package com.cehome.app.hue

import com.cehome.app.FakeBridge
import com.cehome.app.TestApp
import com.cehome.app.googleLight
import com.cehome.app.home.Room
import com.cehome.app.home.Source
import com.cehome.app.onWifi
import com.cehome.app.pairWith
import com.cehome.app.routines.Cause
import com.cehome.app.routines.Routine
import com.cehome.app.routines.RoutineRunner
import com.cehome.app.routines.Starter
import com.cehome.app.routines.Step
import com.cehome.app.testApp
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList

/** Away from home: the bridge through the Philips Hue cloud, before Google Home. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestApp::class)
class HueCloudTest {
    private lateinit var app: TestApp
    private val bridge = FakeBridge()
    private val orders = CopyOnWriteArrayList<String>()
    private val strangers = CopyOnWriteArrayList<String>()
    private val refusals = ArrayDeque<Int>()
    private var alive = true
    private var session = true
    private var givesKey = true

    private val server = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path!!
                if (!alive) return MockResponse().setResponseCode(500)
                refusals.removeFirstOrNull()?.let { return MockResponse().setResponseCode(it) }
                if (request.getHeader("Authorization") != "Bearer token") { strangers += path; return MockResponse().setResponseCode(401) }
                if (path == "/api/0/config") { orders += "button"; return MockResponse().setBody("""[{"success":{}}]""") }
                if (path == "/api") return MockResponse().setBody(if (givesKey) """[{"success":{"username":"far"}}]""" else """[{"error":{"type":101}}]""")
                if (request.getHeader("hue-application-key") != "far") { strangers += path; return MockResponse().setResponseCode(403) }
                if (request.method == "GET") return MockResponse().setBody(FakeBridge.HOUSE)
                orders += path.substringAfter("/resource/") + " " + request.body.readUtf8()
                return MockResponse().setBody("{}")
            }
        }
        start()
    }

    private inner class Auth : HueAuth(app, "client", "https://localhost") {
        override val signedIn get() = session
        override var bridgeKey: String? = "far"
        override suspend fun accessToken() = if (session) "token" else null
        override suspend fun keepFresh() = Unit
        override val goodUntil get() = System.currentTimeMillis() + 49 * 3_600_000L
    }

    @Test fun `the report says how the cloud is without its keys`() {
        assertTrue(HueCloud(Auth(), server.url("").toString().trimEnd('/')).status.startsWith("connected, sign-in good for 4"))
        session = false
        assertEquals("not connected", HueCloud(Auth(), server.url("").toString().trimEnd('/')).status)
    }

    @Before fun away() {
        app = testApp()
        app.pairWith(bridge)
        app.onWifi(false)
        app.googleHome.rooms = listOf(Room("g1", "Salón", listOf(googleLight("a", "Techo")), source = Source.GOOGLE))
        app.home.cloud = HueCloud(Auth(), server.url("").toString().trimEnd('/'))
    }

    @After fun close() { bridge.close(); server.shutdown() }

    private fun routine() = app.routines.save(Routine("r", "Prueba", listOf(Starter.Arrive), steps = listOf(Step.AllOff)))
    private fun run(cause: Cause) = runBlocking { RoutineRunner.work(app, "r", "start", 0, System.currentTimeMillis(), cause, "w", 0) }
    private val off = setOf("l1", "l2", "l3", "l4").map { """light/$it {"on":{"on":false}}""" }.toSet()

    @Test fun leavingWithGoogleHomeMuteTheLightsGoOff() {
        app.googleHome.unreachable = true
        routine()
        assertTrue(run(Cause.LEAVE))
        assertEquals("every lamp and no plug", off, orders.toSet())
        assertEquals("Google Home is not even asked", 0, app.googleHome.readings)
        assertTrue(bridge.orders.isEmpty())
        assertTrue(strangers.isEmpty())
    }

    @Test fun arrivingTheWifiIsNotWaitedFor() {
        routine()
        val patience = RoutineRunner.arrivePatience
        RoutineRunner.arrivePatience = 20_000L..40_000L
        try {
            val start = System.currentTimeMillis()
            assertTrue(run(Cause.ARRIVE))
            assertTrue(System.currentTimeMillis() - start < 10_000)
        } finally { RoutineRunner.arrivePatience = patience }
        assertEquals(off, orders.toSet())
    }

    @Test fun awayTheScenesAreTheBridges() {
        val house = runBlocking { app.home.loadNow() }
        assertEquals(Source.CLOUD, house.lightsFrom)
        val scene = house.rooms.first { it.name == "Salón" }.scenes.single()
        runBlocking { app.home.recallScene(scene) }
        assertEquals(listOf("""scene/s1 {"recall":{"action":"active"}}"""), orders.toList())
    }

    @Test fun atHomeTheBridgeComesFirst() {
        app.onWifi(true)
        assertEquals(Source.HUE, runBlocking { app.home.loadLights() }.lightsFrom)
        runBlocking { app.home.allOff(app.home.state.value.rooms) }
        assertTrue(bridge.orders.isNotEmpty())
        assertTrue(orders.isEmpty())
    }

    @Test fun withoutTheCloudItIsGoogleHome() {
        alive = false
        assertEquals(Source.GOOGLE, runBlocking { app.home.loadLights() }.lightsFrom)
        alive = true; session = false
        assertEquals(Source.GOOGLE, runBlocking { app.home.loadLights() }.lightsFrom)
        assertTrue("signed out, nothing is asked", strangers.isEmpty())
    }

    @Test fun theNetworkOfTheWorkIsTriedFirstAndIfItFailsTheUsualOne() {
        var asked = 0
        app.home.cloud = HueCloud(Auth(), server.url("").toString().trimEnd('/')) { okhttp3.Dns { host -> asked++; throw java.net.UnknownHostException(host) } }
        app.home.cloud.network = org.robolectric.shadows.ShadowNetwork.newInstance(77)
        routine()
        assertTrue(run(Cause.LEAVE))
        assertEquals(off, orders.toSet())
        assertTrue(asked > 0)
    }

    @Test fun aBusyCloudIsAskedAgain() {
        refusals += listOf(429, 503)
        assertEquals(Source.CLOUD, runBlocking { app.home.loadLights() }.lightsFrom)
    }

    @Test fun connectingAsksTheBridgeForAKeyOfItsOwn() {
        app.home.cloud.auth.bridgeKey = null
        assertFalse(app.home.cloud.connected)
        assertTrue(runBlocking { app.home.cloud.connect() })
        assertEquals("far", app.home.cloud.auth.bridgeKey)
        assertEquals(listOf("button"), orders.toList())
        givesKey = false
        assertFalse(runBlocking { app.home.cloud.connect() })
        assertFalse(app.home.cloud.connected)
    }
}
