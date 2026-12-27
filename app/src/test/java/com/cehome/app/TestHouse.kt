package com.cehome.app

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.activity.ComponentActivity
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.cehome.app.google.GoogleHouse
import com.cehome.app.home.Light
import com.cehome.app.home.LightColor
import com.cehome.app.home.Media
import com.cehome.app.home.Room
import com.cehome.app.home.Source
import com.google.home.PermissionsState
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.json.JSONObject
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowNetworkCapabilities
import java.util.concurrent.CopyOnWriteArrayList

/** Cehome with a Google Home of its own and without what it starts by itself (alarms, the circle around home, widgets). */
class TestApp : CehomeApp() {
    val googleHome = FakeGoogle()
    var freshStarts = 0
    override fun googleHouse(): GoogleHouse = googleHome
    override fun onCreate() {
        com.ce.kit.CeKit.init(this, com.ce.kit.CeAppConfig("Cehome", "test", 1, "CactusRitter/Cehome"))
        com.cehome.app.routines.RoutineRunner.playPatience = 100
        WorkManagerTestInitHelper.initializeTestWorkManager(this, Configuration.Builder().setExecutor(SynchronousExecutor()).build())
    }
}

fun testApp(): TestApp = ApplicationProvider.getApplicationContext<TestApp>().also { com.cehome.app.routines.RoutineRunner.rereadPause = 10; com.cehome.app.routines.RoutineRunner.arrivePatience = 100L..3_000L; com.cehome.app.routines.RoutineRunner.startAfresh = { app -> (app.applicationContext as TestApp).freshStarts++ } }

/** A Google Home that notes its orders ("on l1", "level l1 0.5"…) and fails those of [broken]. */
class FakeGoogle : GoogleHouse {
    var rooms = emptyList<Room>()
    var speakers = emptyList<Media>()
    val broken = mutableSetOf<String>()
    var unreachable = false

    /** So many readings fail before it answers, as when Cehome has just woken up. */
    var slowReadings = 0

    /** How long it takes to answer, and how many times it was asked. */
    var delay = 0L
    @Volatile var readings = 0
    val orders = CopyOnWriteArrayList<String>()

    override fun attach(activity: ComponentActivity) = Unit
    override val permission = MutableStateFlow(PermissionsState.GRANTED)
    override suspend fun requestAccess() = true
    override suspend fun load(): Pair<List<Room>, List<Media>> { readings++; kotlinx.coroutines.delay(delay); check(!unreachable && slowReadings-- <= 0) { "no network" }; return rooms to speakers }
    override suspend fun media() = load().second
    private fun order(id: String, text: String) { check(!unreachable && id !in broken) { "$id does not answer" }; orders += text }
    override suspend fun setOn(id: String, on: Boolean) = order(id, (if (on) "on " else "off ") + id)
    override suspend fun setLevel(id: String, level: Float) = order(id, "level $id $level")
    override suspend fun setColor(id: String, color: LightColor) = order(id, "color $id $color")
    override suspend fun setVolume(id: String, volume: Float) = order(id, "volume $id $volume")
}

/**
 * A Hue Bridge on this computer, with its HTTPS and its own certificate: a living room (two lamps), a bedroom (one) and a
 * study with a lamp and a plug that must never be switched along with the rest.
 */
class FakeBridge {
    data class Order(val path: String, val body: JSONObject)

    val orders = CopyOnWriteArrayList<Order>()
    /** What the next orders to a path answer, instead of 200. */
    val answers = HashMap<String, ArrayDeque<Int>>()
    var house = HOUSE
    /** What its event stream says before closing, and its older API: the timers it has and the orders it got. */
    var events = ""
    var schedules = "{}"
    val old = CopyOnWriteArrayList<Pair<String, JSONObject>>()
    /** How many times it is asked for a key before its button is pressed. */
    var presses = 0
    /** False: nobody answers (another Wi‑Fi). */
    var alive = true

    private val certificate = HeldCertificate.Builder().commonName("ecb5fafffe000000").build()
    val server = MockWebServer().apply {
        useHttps(HandshakeCertificates.Builder().heldCertificate(certificate).build().sslSocketFactory(), false)
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (!alive) return MockResponse().setResponseCode(500)
                val path = request.path!!
                if (path == "/eventstream/clip/v2") return MockResponse().setHeader("Content-Type", "text/event-stream").setBody(events)
                // Asked for a key: only once its button has been pressed.
                if (path == "/api") return MockResponse().setBody(if (presses-- > 0) """[{"error":{"type":101,"description":"link button not pressed"}}]""" else """[{"success":{"username":"key","clientkey":"x"}}]""")
                if (path.startsWith("/api/key/")) {
                    if (request.method == "GET") return MockResponse().setBody(schedules)
                    old += (request.method + " " + path.removePrefix("/api/key")) to JSONObject(request.body.readUtf8().ifEmpty { "{}" })
                    return MockResponse().setBody("[{\"success\":{}}]")
                }
                if (request.method == "GET") return if (path == "/clip/v2/resource") MockResponse().setBody(house) else MockResponse().setResponseCode(404)
                val code = answers[path]?.removeFirstOrNull() ?: 200
                if (code == 200) orders += Order(path.substringAfter("/clip/v2/resource/"), JSONObject(request.body.readUtf8().ifEmpty { "{}" }))
                return MockResponse().setResponseCode(code).setBody("{}")
            }
        }
        start()
    }

    fun on(id: String): Boolean? = orders.lastOrNull { it.path == "light/$id" }?.body?.optJSONObject("on")?.getBoolean("on")
    fun touched(id: String) = orders.any { it.path == "light/$id" }
    fun close() = server.shutdown()

    companion object {
        private fun light(id: String, device: String, name: String, on: Boolean, brightness: Double?, archetype: String = "sultan_bulb", extra: String = "") =
            """{"id":"$id","type":"light","id_v1":"/lights/$id","owner":{"rid":"$device","rtype":"device"},"metadata":{"name":"$name","archetype":"$archetype"},"on":{"on":$on}""" +
                (brightness?.let { ""","dimming":{"brightness":$it}""" } ?: "") + extra + "}"
        private fun room(id: String, name: String, vararg devices: String) =
            """{"id":"$id","type":"room","metadata":{"name":"$name"},"children":[${devices.joinToString { """{"rid":"$it","rtype":"device"}""" }}],"services":[{"rid":"g$id","rtype":"grouped_light"}]}"""
        private const val COLOUR = ""","color_temperature":{"mirek":370,"mirek_valid":true},"color":{"xy":{"x":0.4,"y":0.4}}"""
        val HOUSE = """{"errors":[],"data":[
            ${room("r1", "Salón", "d1", "d2")},${room("r2", "Dormitorio", "d3")},${room("r3", "Despacho", "d4", "d5")},
            ${light("l1", "d1", "Techo", true, 80.0, extra = COLOUR)},${light("l2", "d2", "Luz de pie", true, 50.0)},
            ${light("l3", "d3", "Mesa", true, 30.0, extra = ""","color_temperature":{"mirek":400,"mirek_valid":true}""")},
            ${light("l4", "d4", "Flexo", true, 60.0, extra = COLOUR)},${light("p1", "d5", "Ordenador", true, null, "plug")},
            {"id":"s1","type":"scene","metadata":{"name":"Leer"},"group":{"rid":"r1","rtype":"room"},"status":{"active":"inactive"},"actions":[
                {"target":{"rid":"l1","rtype":"light"},"action":{"on":{"on":true},"dimming":{"brightness":70},"color_temperature":{"mirek":370}}},
                {"target":{"rid":"l2","rtype":"light"},"action":{"on":{"on":false}}}]},
            {"id":"s2","type":"scene","metadata":{"name":"Trabajo"},"group":{"rid":"r3","rtype":"room"},"status":{"active":"static"},"actions":[
                {"target":{"rid":"l4","rtype":"light"},"action":{"on":{"on":true},"dimming":{"brightness":100},"color_temperature":{"mirek":250}}},
                {"target":{"rid":"p1","rtype":"light"},"action":{"on":{"on":true}}}]}]}"""
    }
}

/** Pairs Cehome with [bridge], as if its button had been pressed long ago. */
fun CehomeApp.pairWith(bridge: FakeBridge) {
    getSharedPreferences("hue_bridge", Context.MODE_PRIVATE).edit().putString("ip", bridge.server.hostName).putString("app_key", "key").apply()
    home.bridge.port = bridge.server.port
    onWifi(true)
}

/** Whether the phone is on a Wi‑Fi (true) or on mobile data. */
fun CehomeApp.onWifi(wifi: Boolean) {
    val manager = getSystemService(ConnectivityManager::class.java)
    val caps = ShadowNetworkCapabilities.newInstance()
    shadowOf(caps).addTransportType(if (wifi) NetworkCapabilities.TRANSPORT_WIFI else NetworkCapabilities.TRANSPORT_CELLULAR)
    shadowOf(manager).setNetworkCapabilities(manager.activeNetwork, caps)
}

fun googleLight(id: String, name: String, on: Boolean = true, level: Float? = 0.5f, plug: Boolean = false, reachable: Boolean = true) =
    Light(id, name, on, level, plug, reachable, Source.GOOGLE)
