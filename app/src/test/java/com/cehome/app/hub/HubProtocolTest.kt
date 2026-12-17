package com.cehome.app.hub

import org.junit.Assert.assertArrayEquals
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

    @Test fun advancedOrdersAreTheOnesSeenOnTheWire() {
        assertEquals("000790027d000d0103", hex(HubProtocol.ask(HubSetting.DELAY, 3)))
        assertEquals("0007bb027d00380103", hex(HubProtocol.ask(HubSetting.GAIN, 3)))
        assertEquals("0007ad027d002c0101", hex(HubProtocol.ask(HubSetting.LEVEL, 1)))
        assertEquals("0007ab027f00280101", hex(HubProtocol.ask(HubSetting.DISTANCE, 1)))
        assertEquals("00038d028b", hex(HubProtocol.ask(HubSetting.MAX_VOLUME)))
        assertEquals("0003980296", hex(HubProtocol.ask(HubSetting.BAR)))
        assertEquals("000895027f010d020301", hex(HubProtocol.set(HubSetting.DELAY, 3, 1)))
        assertEquals("0008cd027f013802030e", hex(HubProtocol.set(HubSetting.GAIN, 3, 14)))
        assertEquals("0008ce027f012c02011d", hex(HubProtocol.set(HubSetting.LEVEL, 1, 29)))
        assertEquals("00068c0285010301", hex(HubProtocol.testTone(HubSpeaker.SUBWOOFER, true)))
        assertEquals("0006910285010900", hex(HubProtocol.testTone(HubSpeaker.FRONT_RIGHT, false)))
        assertEquals("0009c8027f01280301001a", hex(HubProtocol.set(HubSetting.DISTANCE, 1, 26)))
        assertEquals("0004ed028c5f", hex(HubProtocol.set(HubSetting.MAX_VOLUME, 0, 95)))
        assertEquals("0004990295" + "02", hex(HubProtocol.set(HubSetting.BAR, 0, HubBar.OFF.code)))
        assertEquals(20, HubProtocol.set(HubSetting.DELAY, 3, 99).last().toInt())
    }

    @Test fun advancedAnswersAreUnderstood() {
        assertEquals(HubMessage.Setting(HubSetting.DELAY, 3, 1), HubProtocol.parse(bytes("00 02 7f 02 0d 02 03 01")))
        assertEquals(HubMessage.Setting(HubSetting.GAIN, 1, 12), HubProtocol.parse(bytes("00 02 7f 02 38 02 01 0c")))
        assertEquals(HubMessage.Setting(HubSetting.LEVEL, 5, 30), HubProtocol.parse(bytes("00 02 7f 02 2c 02 05 1e")))
        assertEquals(HubMessage.Setting(HubSetting.DISTANCE, 9, 25), HubProtocol.parse(bytes("00 02 7f 02 28 03 09 00 19")))
        assertEquals(HubMessage.Setting(HubSetting.MAX_VOLUME, 0, 100), HubProtocol.parse(bytes("00 02 8b 64")))
        assertEquals(HubMessage.Setting(HubSetting.BAR, 0, 1), HubProtocol.parse(bytes("00 02 96 01")))
        assertEquals(HubMessage.Setting(HubSetting.HIGH_PASS, 1, 100), HubProtocol.parse(bytes("00 02 7f 02 2a 02 01 64")))
        assertEquals(HubMessage.Setting(HubSetting.LOW_PASS, 5, 100), HubProtocol.parse(bytes("00 02 7f 02 3b 02 05 64")))
        assertEquals(HubMessage.Setting(HubSetting.CROSSOVER_FREE, 0, 1), HubProtocol.parse(bytes("00 02 7f 02 3e 01 01")))
        assertEquals(HubMessage.Setting(HubSetting.ROOM, 5, 0), HubProtocol.parse(bytes("00 07 03 05 00 00")))
    }

    @Test fun crossoverOrdersAreTheOnesSeenOnTheWire() {
        assertEquals("0007ab027d002a0101", hex(HubProtocol.ask(HubSetting.HIGH_PASS, 1)))
        assertEquals("0007bc027d003b0101", hex(HubProtocol.ask(HubSetting.LOW_PASS, 1)))
        assertEquals("0005bd027d003e", hex(HubProtocol.ask(HubSetting.CROSSOVER_FREE)))
        assertEquals("0008ff027f012a020150", hex(HubProtocol.set(HubSetting.HIGH_PASS, 1, 80)))
        assertEquals("000806027f013b020146", hex(HubProtocol.set(HubSetting.LOW_PASS, 1, 70)))
        assertEquals("0007c1027f013e0100", hex(HubProtocol.set(HubSetting.CROSSOVER_FREE, 0, 0)))
        assertEquals("00040a070201", hex(HubProtocol.ask(HubSetting.ROOM, 1)))
        assertEquals("00050a07010101", hex(HubProtocol.set(HubSetting.ROOM, 1, 1)))
    }

    @Test fun equalizerOrdersAreTheOnesSeenOnTheWire() {
        assertEquals("0003100808", hex(HubProtocol.askCurves()))
        assertEquals("00060d0804000100", hex(HubProtocol.askFilters(1)))
        assertEquals("00050a03040201", hex(HubProtocol.setCurve(2, true)))
        assertEquals("00081508060102020200", hex(HubProtocol.deleteFilter(2, 2)))
        assertEquals("000518070d0103", hex(HubProtocol.setHeadroom(1, 3)))
    }

    /** Every kind of filter as Platin's app sent it; the coefficients may differ in the last bits of the rounding. */
    @Test fun filtersAreTheOnesSeenOnTheWire() {
        val seen = listOf(
            Triple(1, 0, HubFilter(FilterType.PEAK, 1000, 100, 3)) to "08010101001d00ef7629fe0ec6fc0102d3faff0db5dd01f1390407010a000100030002",
            Triple(2, 2, HubFilter(FilterType.HIGH_PASS, 1000, 70)) to "08010102021d00f45000fe17600000f45000ff16d9f101e819f202010a000046ffff02",
            Triple(2, 3, HubFilter(FilterType.HIGH_PASS_SOFT, 1000)) to "08010102031d00000000ff081d6b00f7e2950000000000efc52a01010a00ffffffff02",
            Triple(2, 4, HubFilter(FilterType.LOW_PASS, 1000, 70)) to "08010102041d000043070000860e00004307ff16d9f101e819f204010a000046ffff02",
            Triple(2, 5, HubFilter(FilterType.LOW_PASS_SOFT, 1000)) to "08010102051d0000000000081d6b00081d6b0000000000efc52a03010a00ffffffff02",
            Triple(1, 0, HubFilter(FilterType.LOW_SHELF, 1011, 100, -4)) to "08010101001d00e8fc7efe1a9b4400fd40adff19838a01e5257006010a0b0100fc0002",
            Triple(1, 1, HubFilter(FilterType.HIGH_SHELF, 1000, 100, 2)) to "08010101011d0125bf86fd9ada100140928eff17e84001e6eb9e05010a000100020002",
            Triple(1, 2, HubFilter(FilterType.PEAK, 1000, 275, 6)) to "08010101021d00f99942fe055c8401022084ff04463901faa37c07010a00024b060002",
        )
        fun words(b: ByteArray) = (0 until 5).map { i -> (0 until 4).fold(0) { word, j -> (word shl 8) or (b[6 + i * 4 + j].toInt() and 0xff) } }
        seen.forEach { (what, frame) ->
            val sent = HubProtocol.setFilter(what.first, what.second, what.third).drop(3).toByteArray()
            val expected = bytes(frame)
            assertEquals(hex(expected.copyOfRange(0, 6)), hex(sent.copyOfRange(0, 6)))
            assertEquals(hex(expected.copyOfRange(26, expected.size)), hex(sent.copyOfRange(26, sent.size)))
            words(expected).zip(words(sent)).forEach { (a, b) -> assertTrue("$what: $a $b", kotlin.math.abs(a - b) <= 2) }
        }
    }

    @Test fun theCurveAnswersAreUnderstood() {
        assertEquals(HubMessage.Filter(1, 0, HubFilter(FilterType.LOW_SHELF, 1011, 100, -4)), HubProtocol.parse(bytes("00 08 04 02 01 00 09 06 01 0a 0b 01 00 fc 00 02")))
        assertEquals(HubMessage.Filter(1, 2, HubFilter(FilterType.PEAK, 1000, 275, 6)), HubProtocol.parse(bytes("00 08 04 02 01 02 09 07 01 0a 00 02 4b 06 00 02")))
        assertEquals(HubMessage.Filter(2, 3, HubFilter(FilterType.HIGH_PASS_SOFT, 1000)), HubProtocol.parse(bytes("00 08 04 02 02 03 09 01 01 0a 00 ff ff ff ff 02")))
        assertEquals(HubMessage.Filter(2, 3, null), HubProtocol.parse(bytes("00 08 04 02 02 03 09 09 01 0a 00 ff ff ff ff 02")))
        val json = """{"data":[{"groupId":"2","groupName":"EQ2","channels":["9"],"status":1}]}"""
        assertEquals(HubMessage.Curves(listOf(HubCurve(2, listOf(9), true))), HubProtocol.parse(bytes("00 08 08") + json.toByteArray()))
    }

    @Test fun theCurveIsWorkedOut() {
        val peak = HubFilter(FilterType.PEAK, 1000, 100, 3)
        assertEquals(3.0, HubFilter.response(listOf(peak), listOf(1000.0)).first(), 0.01)
        assertEquals(0.0, HubFilter.response(listOf(peak), listOf(20.0)).first(), 0.05)
        assertEquals(-4.0, HubFilter.response(listOf(HubFilter(FilterType.LOW_SHELF, 1011, 100, -4)), listOf(20.0)).first(), 0.05)
        assertEquals(0, HubFilter.headroom(emptyList()))
        assertEquals(3, HubFilter.headroom(listOf(peak)))
        assertEquals(0, HubFilter.headroom(listOf(HubFilter(FilterType.LOW_PASS, 1000, 70))))
        // As Platin's app worked it out for the same three filters.
        assertEquals(5, HubFilter.headroom(listOf(HubFilter(FilterType.LOW_SHELF, 1011, 100, -4), HubFilter(FilterType.HIGH_SHELF, 1000, 100, 2), HubFilter(FilterType.PEAK, 1000, 275, 6))))
    }

    @Test fun movingASpeakerIsTheCapturedFrame() {
        assertArrayEquals(bytes("00 08 b0 02 7f 01 20 02 04 08"), HubProtocol.place(4, HubSpeaker.SURROUND_RIGHT))
        assertArrayEquals(bytes("00 08 ad 02 7f 01 20 02 04 05"), HubProtocol.place(4, HubSpeaker.SURROUND_LEFT))
    }

    @Test fun pairedSpeakersAndVersionsAreUnderstood() {
        assertEquals(HubMessage.Paired(HubPaired(0, 1, "Platin MW20", "208.3")), HubProtocol.parse(bytes("00 02 7e 02 17 16 00 01 02 00 00 00 00 01 03 d0 0b 50 6c 61 74 69 6e 20 4d 57 32 30")))
        assertEquals(HubMessage.PairedEnd, HubProtocol.parse(bytes("00 02 7e 02 00 00")))
        assertEquals(HubMessage.Remote(true, "55"), HubProtocol.parse(bytes("00 03 07") + """{"connect":"1","version":"55","battery":"0"}""".toByteArray()))
        assertEquals(HubMessage.Versions(mapOf("mcu" to "6.55")), HubProtocol.parse(bytes("00 02 89") + """{"mcu":"6.55"}""".toByteArray()))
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
