package com.cehome.app.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HubProtocolTest {
    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
    private fun bytes(s: String) = s.replace(" ", "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    /** Byte by byte the frames captured from Platin's app or already tried from the PC. */
    @Test fun ordersAreTheOnesSeenOnTheWire() {
        assertEquals("0003030201", hex(HubProtocol.askSources()))
        assertEquals("00030f020d", hex(HubProtocol.askPower()))
        assertEquals("0003940292", hex(HubProtocol.askMode()))
        assertEquals("0003920290", hex(HubProtocol.askFormat()))
        assertEquals("0007bd027d003a0103", hex(HubProtocol.askVolume(3)))
        assertEquals("000496029103", hex(HubProtocol.setMode(HubMode.DOLBY_MUSIC)))
        assertEquals("000412020f01", hex(HubProtocol.setPower(true)))
        assertEquals("000493029100", hex(HubProtocol.setMode(HubMode.DIRECT)))
        assertEquals("0009cc027f013a03030109", hex(HubProtocol.setVolume(3, 9)))
    }

    @Test fun volumeNeverLeavesItsRange() {
        assertEquals(100, HubProtocol.setVolume(3, 300).last().toInt())
        assertEquals(0, HubProtocol.setVolume(3, -5).last().toInt())
    }

    @Test fun answersAreUnderstood() {
        assertEquals(HubMessage.Power(true), HubProtocol.parse(bytes("00 02 0e 01")))
        assertEquals(HubMessage.Mode(3), HubProtocol.parse(bytes("00 02 92 03")))
        assertEquals(HubMessage.Volume(3, false, 4), HubProtocol.parse(bytes("00 02 7f 02 3a 03 03 01 04")))
        assertEquals(HubMessage.Volume(0, true, 20), HubProtocol.parse(bytes("00 02 7f 02 3a 03 00 00 14")))
        val json = """{"src":[{"ix":0,"name":"HDMI1","sts":0},{"ix":3,"name":"eARC","sts":1}]}"""
        assertEquals(
            HubMessage.Sources(listOf(HubSource(0, "HDMI1", false), HubSource(3, "eARC", true))),
            HubProtocol.parse(bytes("00 02 02") + json.toByteArray()),
        )
        assertNull(HubProtocol.parse(bytes("00 02 7f 02 37 01 0b")))
        assertNull(HubProtocol.parse(bytes("00 02 02 7b")))
        assertNull(HubProtocol.parse(bytes("00 08 08 7b 7d")))
    }

    @Test fun signalIsWhatComesInBrackets() {
        assertEquals("PCM 2.0", HubProtocol.signal("Dolby Music (PCM 2.0)"))
        assertEquals("PCM 2.0", HubProtocol.signal("PCM 2.0"))
        assertEquals("Dolby Digital", HubProtocol.signal("Dolby Digital"))
        assertEquals("DTS", HubProtocol.signal("Dolby Movie Night (DTS)"))
        assertNull(HubProtocol.signal("Stereo"))
        assertTrue(HubProtocol.noSignal("Dolby Music (No Signal)"))
        assertTrue(HubProtocol.noSignal("No Signal"))
    }

    @Test fun framesAreCutHoweverTheyArrive() {
        val splitter = HubProtocol.Splitter()
        assertEquals(0, splitter.add(bytes("00 04 00 02")).size)
        assertEquals(listOf("00020e01", "00029203"), splitter.add(bytes("0e 01 00 04 00 02 92 03 00")).map { hex(it) })
        assertEquals(listOf("00020e00"), splitter.add(bytes("04 00 02 0e 00")).map { hex(it) })
    }

    @Test fun onlyThePlatinHubIsTheHub() {
        val hub = "<friendlyName>Surround Hub X</friendlyName><manufacturer>Platin</manufacturer><modelName>Surround Hub</modelName>"
        assertEquals("Surround Hub X", HubFinder.hubName(hub))
        assertNull(HubFinder.hubName("<friendlyName>Player</friendlyName><manufacturer>Panasonic</manufacturer><modelName>Blu-ray Disc Player</modelName>"))
        assertEquals("192.168.0.238", HubFinder.location("HTTP/1.1 200 OK\r\nLOCATION: http://192.168.0.238:49494/description.xml\r\n")?.host)
    }
}
