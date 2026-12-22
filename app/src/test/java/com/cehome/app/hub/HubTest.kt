package com.cehome.app.hub

import android.content.Context
import com.cehome.app.TestApp
import com.cehome.app.onWifi
import com.cehome.app.routines.Cause
import com.cehome.app.routines.Routine
import com.cehome.app.routines.RoutineRunner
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
import java.io.DataInputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/** A Surround Hub on this computer: it answers the frames of the real one (Ce/docs/SURROUND_HUB.md). */
private class FakeHub {
    var on = false
    var source = 0
    var mode = HubMode.STEREO.code
    val volumes = hashMapOf(0 to 12, 3 to 25)
    /** Hears the orders and does nothing. */
    var deaf = false
    val orders = CopyOnWriteArrayList<String>()
    private val server = ServerSocket(0, 5, InetAddress.getLoopbackAddress())
    val port get() = server.localPort
    @Volatile private var line: Socket? = null
    val busy get() = line?.isClosed == false

    init {
        thread(isDaemon = true) { runCatching { while (true) { val s = server.accept(); line = s; thread(isDaemon = true) { runCatching { talk(s) }; s.close() } } } }
    }

    private fun talk(s: Socket) {
        val input = DataInputStream(s.getInputStream())
        while (true) {
            val body = ByteArray(input.readUnsignedShort()).also(input::readFully)
            answer(s, body.drop(1).map { it.toInt() and 0xff })
        }
    }

    private fun say(s: Socket, vararg payload: Int, text: String = "") {
        val all = payload.map { it.toByte() }.toByteArray() + text.toByteArray()
        val size = all.size + 1
        s.getOutputStream().write(byteArrayOf((size shr 8).toByte(), size.toByte(), all.sum().toByte()) + all)
    }

    private fun answer(s: Socket, m: List<Int>) {
        val asks = m.size == 2 || m[1] == 0x7d
        if (!asks) { orders += m.joinToString(" ") { "%02x".format(it) }; if (deaf) return }
        when (m[1]) {
            0x01, 0x03 -> { if (m[1] == 3) source = m[2]; say(s, 2, 2, text = """{"src":[{"ix":0,"name":"HDMI1","sts":${if (source == 0) 1 else 0}},{"ix":3,"name":"eARC","sts":${if (source == 3) 1 else 0}}]}""") }
            0x0d, 0x0f -> { if (m[1] == 0x0f) on = m[2] == 1; say(s, 2, 0x0e, if (on) 1 else 0) }
            0x91, 0x92 -> { if (m[1] == 0x91) mode = m[2]; say(s, 2, 0x92, mode) }
            0x7d -> say(s, 2, 0x7f, 2, 0x3a, 3, m[5], 1, volumes[m[5]] ?: 0)
            0x7f -> { volumes[m[5]] = m[7]; say(s, 2, 0x7f, 2, 0x3a, 3, m[5], 1, m[7]) }
        }
    }

    fun hangUp() = line?.close()
    fun close() { server.close(); hangUp() }
}

@RunWith(RobolectricTestRunner::class)
@Config(application = TestApp::class)
class HubTest {
    private lateinit var app: TestApp
    private val fake = FakeHub()
    private val hub get() = app.hub

    @Before fun start() {
        app = testApp()
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("ip", "127.0.0.1").putString("name", "Surround Hub X").putBoolean("enabled", true).commit()
        app.onWifi(true)
        hub.port = fake.port
    }

    @After fun close() { hub.stop(); fake.close() }

    private fun until(what: String, ok: () -> Boolean) {
        val end = System.currentTimeMillis() + 8_000
        while (!ok() && System.currentTimeMillis() < end) Thread.sleep(50)
        assertTrue(what, ok())
    }

    private fun routine(vararg steps: Step) = Routine("r", "Cine", steps = steps.toList()).also(app.routines::save)
    private fun run() = runBlocking { RoutineRunner.work(app, "r", "hand", 0, System.currentTimeMillis(), Cause.HAND, "w", 0) }

    @Test fun itSaysHowItIs() {
        assertTrue(runBlocking { hub.connect() })
        until("volume") { hub.state.value.volume?.value == 12 }
        val state = hub.state.value
        assertEquals(HubLink.CONNECTED, state.link)
        assertEquals(false, state.on)
        assertEquals("HDMI1", state.source!!.name)
        assertEquals(HubMode.STEREO, state.mode)
        assertTrue("it only asked", fake.orders.isEmpty())
    }

    @Test fun anOrderIsDoneWhenTheHubSaysSo() {
        runBlocking {
            assertTrue(hub.connect())
            assertTrue(hub.setPower(true))
            assertTrue(hub.choose(hub.state.value.sources.first { it.index == 3 }))
            assertTrue(hub.setMode(HubMode.DIRECT))
        }
        // Another input has its own volume, asked for by itself.
        until("volume of the input") { hub.state.value.volume?.value == 25 }
        assertEquals(listOf("02 0f 01", "02 03 03", "02 91 00"), fake.orders.toList())
        fake.deaf = true
        assertFalse(runBlocking { hub.setMode(HubMode.NIGHT) })
        assertEquals(HubMode.DIRECT, hub.state.value.mode)
    }

    @Test fun aConnectionThatFallsComesBack() {
        assertTrue(runBlocking { hub.connect() })
        fake.mode = HubMode.DTS.code
        fake.hangUp()
        until("back") { hub.connected && hub.state.value.mode == HubMode.DTS }
    }

    @Test fun aRoutineConnectsDoesItsStepAndHangsUp() {
        routine(Step.Hub(on = true, source = 3, sourceName = "eARC", mode = HubMode.DOLBY_MOVIE, volume = 90))
        assertTrue(run())
        // Never above the limit chosen in Cehome, whatever the routine says.
        assertEquals(HubState.DEFAULT_LIMIT, fake.volumes[3])
        assertTrue(fake.on)
        assertEquals(HubMode.DOLBY_MOVIE.code, fake.mode)
        assertFalse(hub.connected)
        until("line free") { !fake.busy }
    }

    @Test fun aRoutineThatSwitchesItOffDoesNothingElse() {
        fake.on = true
        routine(Step.Hub(on = false, source = 3, volume = 10))
        assertTrue(run())
        assertEquals(listOf("02 0f 00"), fake.orders.toList())
    }

    @Test fun anInputThatIsNotThereOrAHubSwitchedOffInSettingsFails() {
        routine(Step.Hub(source = 7))
        assertFalse(run())
        assertTrue(fake.orders.isEmpty())
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("enabled", false).commit()
        routine(Step.Hub(on = true))
        assertFalse(run())
        assertTrue(fake.orders.isEmpty())
    }
}
private const val PREFS = "surround_hub"
