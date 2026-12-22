package com.cehome.app.hue

import android.content.Context
import com.cehome.app.FakeBridge
import com.cehome.app.TestApp
import com.cehome.app.pairWith
import com.cehome.app.testApp
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Getting to know the bridge: its key, and its certificate, which from then on is the only one that will do. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestApp::class)
class PairingTest {
    private val app = testApp()
    private val ours = FakeBridge()
    private val other = FakeBridge()
    private val bridge = HueBridge(app)
    private fun answers() = runBlocking { runCatching { bridge.get("/clip/v2/resource") }.isSuccess }

    @After fun close() { ours.close(); other.close() }

    @Test fun pressingTheButtonPairsAndRemembersTheCertificate() {
        ours.presses = 1
        bridge.port = ours.server.port
        assertFalse(bridge.paired)
        assertTrue(runBlocking { bridge.pair(ours.server.hostName, "Phone", seconds = 6) })
        assertTrue(bridge.paired && bridge.pinned)
        assertTrue(answers())
        bridge.port = other.server.port
        assertFalse(answers())
    }

    @Test fun withoutTheButtonThereIsNoKey() {
        ours.presses = 100
        bridge.port = ours.server.port
        assertFalse(runBlocking { bridge.pair(ours.server.hostName, "Phone", seconds = 2) })
        assertFalse(bridge.paired)
    }

    /** Paired before 3.3.3, with its certificate forgotten: the first answer to our key brings it back. */
    @Test fun aForgottenCertificateIsLearntAgain() {
        app.pairWith(ours)
        bridge.port = ours.server.port
        assertFalse(bridge.pinned)
        assertTrue(answers())
        assertTrue(HueBridge(app).pinned)
        bridge.port = other.server.port
        assertFalse(answers())
        // The phone's Hue bridge can be paired again, with another one: that one is the good one then.
        assertTrue(runBlocking { bridge.pair(other.server.hostName, "Phone", seconds = 2) })
        assertTrue(answers())
        // Asked anew: a connection opened before would still do.
        val fresh = HueBridge(app).apply { port = ours.server.port }
        assertTrue(runBlocking { runCatching { fresh.get("/clip/v2/resource") }.isFailure })
        assertEquals(3, app.getSharedPreferences("hue_bridge", Context.MODE_PRIVATE).all.size)
    }
}
