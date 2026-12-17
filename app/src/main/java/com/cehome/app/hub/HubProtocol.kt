package com.cehome.app.hub

import org.json.JSONObject

/** An input of the Hub as it lists it ("HDMI1", "eARC"…). */
data class HubSource(val index: Int, val name: String, val active: Boolean)

/** The sound modes of the Hub, with the number each one has on the wire. */
enum class HubMode(val code: Int) {
    DIRECT(0), AUTO(1), STEREO(2), DOLBY_MUSIC(3), DOLBY_MOVIE(4), DTS(5), NIGHT(6);

    companion object { fun of(code: Int) = entries.firstOrNull { it.code == code } }
}

/** The speakers of a 5.1 layout, with the number each one has on the wire. */
enum class HubSpeaker(val code: Int) { FRONT_LEFT(1), CENTER(2), FRONT_RIGHT(9), SURROUND_LEFT(5), SURROUND_RIGHT(8), SUBWOOFER(3) }

/** The Hub's own bar over the picture. */
enum class HubBar(val code: Int) { ON(0), AUTO(1), OFF(2) }

/**
 * The settings touched once and left alone. [range] is what Cehome offers, in the Hub's own units; every one was
 * changed and put back on the real Hub (Ce/docs/SURROUND_HUB.md).
 */
enum class HubSetting(val range: IntRange) {
    /** By input, in steps of 10 ms. */
    DELAY(0..20),
    /** By input, in dB: 15 is 0 dB. */
    GAIN(5..25),
    /** How loud each [HubSpeaker] sounds next to the others, in half dB: 30 is 0 dB. */
    LEVEL(10..50),
    /** By [HubSpeaker], in steps of 10 cm. */
    DISTANCE(1..100),
    /** The limit kept in the Hub itself (in steps of 5); whether the remote obeys it is untried. */
    MAX_VOLUME(50..100),
    /** [HubBar]. */
    BAR(0..2),
}

/** What the Hub said in one frame. */
sealed interface HubMessage {
    data class Sources(val list: List<HubSource>) : HubMessage
    data class Power(val on: Boolean) : HubMessage
    data class Mode(val code: Int) : HubMessage
    data class Format(val text: String) : HubMessage
    /** The volume kept for an input (the last one written, not always what sounds) and whether the input is locked to it. */
    data class Volume(val source: Int, val locked: Boolean, val value: Int) : HubMessage
    /** [id] is the input or the speaker; 0 for the settings of the whole Hub. */
    data class Setting(val setting: HubSetting, val id: Int, val value: Int) : HubMessage
}

/**
 * The open control port of the Platin Surround Hub X (TCP 50006, plain). A frame is: length (2 bytes, of what follows),
 * the sum of the bytes after it, class, operation and data. Only the frames seen in Platin's own app are built here
 * (Ce/docs/SURROUND_HUB.md): never add an invented one, some overwrite the Hub's settings.
 */
object HubProtocol {
    const val PORT = 50006
    const val MAX_VOLUME = 100

    private fun frame(vararg payload: Int): ByteArray {
        val size = payload.size + 1
        return byteArrayOf((size shr 8).toByte(), size.toByte(), payload.sum().toByte()) + ByteArray(payload.size) { payload[it].toByte() }
    }

    fun askSources() = frame(0x02, 0x01)
    fun askPower() = frame(0x02, 0x0d)
    fun askMode() = frame(0x02, 0x92)
    fun askFormat() = frame(0x02, 0x90)
    fun askVolume(source: Int) = frame(0x02, 0x7d, 0x00, 0x3a, 0x01, source)

    fun setPower(on: Boolean) = frame(0x02, 0x0f, if (on) 1 else 0)

    fun setSource(source: Int) = frame(0x02, 0x03, source)

    /** Always with its mode: the same order without data puts the Hub in Direct. */
    fun setMode(mode: HubMode) = frame(0x02, 0x91, mode.code)

    /** Leaves the input unlocked (the 1), so the Hub's own remote keeps working. */
    fun setVolume(source: Int, volume: Int) = frame(0x02, 0x7f, 0x01, 0x3a, 0x03, source, 0x01, volume.coerceIn(0, MAX_VOLUME))

    fun ask(setting: HubSetting, id: Int = 0) = when (setting) {
        HubSetting.DELAY -> frame(0x02, 0x7d, 0x00, 0x0d, 0x01, id)
        HubSetting.GAIN -> frame(0x02, 0x7d, 0x00, 0x38, 0x01, id)
        HubSetting.LEVEL -> frame(0x02, 0x7d, 0x00, 0x2c, 0x01, id)
        HubSetting.DISTANCE -> frame(0x02, 0x7f, 0x00, 0x28, 0x01, id)
        HubSetting.MAX_VOLUME -> frame(0x02, 0x8b)
        HubSetting.BAR -> frame(0x02, 0x96)
    }

    fun set(setting: HubSetting, id: Int, value: Int): ByteArray {
        val v = value.coerceIn(setting.range)
        return when (setting) {
            HubSetting.DELAY -> frame(0x02, 0x7f, 0x01, 0x0d, 0x02, id, v)
            HubSetting.GAIN -> frame(0x02, 0x7f, 0x01, 0x38, 0x02, id, v)
            HubSetting.LEVEL -> frame(0x02, 0x7f, 0x01, 0x2c, 0x02, id, v)
            HubSetting.DISTANCE -> frame(0x02, 0x7f, 0x01, 0x28, 0x03, id, 0x00, v)
            HubSetting.MAX_VOLUME -> frame(0x02, 0x8c, v)
            HubSetting.BAR -> frame(0x02, 0x95, v)
        }
    }

    /** The Hub's own test tone in one speaker, at the volume there is. It sounds until it is told to stop. */
    fun testTone(speaker: HubSpeaker, on: Boolean) = frame(0x02, 0x85, 0x01, speaker.code, if (on) 1 else 0)

    /** Understands a frame without its two length bytes; null for everything Cehome does not use. */
    fun parse(body: ByteArray): HubMessage? {
        if (body.size < 4) return null
        fun at(i: Int) = body[i].toInt() and 0xff
        if (at(1) != 0x02) return null
        return when (at(2)) {
            0x02 -> runCatching {
                val list = JSONObject(String(body, 3, body.size - 3, Charsets.UTF_8)).getJSONArray("src")
                HubMessage.Sources((0 until list.length()).map { list.getJSONObject(it) }.map { HubSource(it.getInt("ix"), it.getString("name"), it.optInt("sts") == 1) })
            }.getOrNull()
            0x0e -> HubMessage.Power(at(3) != 0)
            0x92 -> HubMessage.Mode(at(3))
            0x90 -> HubMessage.Format(String(body, 3, body.size - 3, Charsets.UTF_8).trim('\u0000', ' '))
            0x8b -> HubMessage.Setting(HubSetting.MAX_VOLUME, 0, at(3))
            0x96 -> HubMessage.Setting(HubSetting.BAR, 0, at(3))
            0x7f -> if (body.size < 8 || at(3) != 0x02) null else when (at(4) to at(5)) {
                0x3a to 3 -> if (body.size >= 9) HubMessage.Volume(at(6), at(7) == 0, at(8)) else null
                0x0d to 2 -> HubMessage.Setting(HubSetting.DELAY, at(6), at(7))
                0x38 to 2 -> HubMessage.Setting(HubSetting.GAIN, at(6), at(7))
                0x2c to 2 -> HubMessage.Setting(HubSetting.LEVEL, at(6), at(7))
                0x28 to 3 -> if (body.size >= 9) HubMessage.Setting(HubSetting.DISTANCE, at(6), at(7) * 256 + at(8)) else null
                else -> null
            }
            else -> null
        }
    }

    /** What the Hub writes for a mode alone, without saying what it receives (Stereo never does). */
    private val MODES_ALONE = setOf("Stereo", "Dolby Music", "Dolby Movie", "Dolby Movie Night", "DTS Neural:X")

    /**
     * What arrives from the source: "Dolby Music (PCM 2.0)" is the mode and, in brackets, the signal; "Dolby Digital"
     * alone is the signal (Direct). Null when the Hub only names the mode.
     */
    fun signal(format: String): String? = format.substringAfterLast('(', "").substringBefore(')').trim().ifEmpty { format.takeIf { it !in MODES_ALONE } }

    /** The Hub's own words for an input with nothing playing. */
    fun noSignal(format: String) = signal(format).equals("No Signal", ignoreCase = true)

    /** Cuts the bytes of the connection into frames (one read may bring half a frame or several). */
    class Splitter {
        private var rest = ByteArray(0)

        fun add(bytes: ByteArray, count: Int = bytes.size): List<ByteArray> {
            rest += bytes.copyOf(count)
            val out = mutableListOf<ByteArray>()
            while (rest.size >= 2) {
                val end = 2 + ((rest[0].toInt() and 0xff) shl 8 or (rest[1].toInt() and 0xff))
                if (rest.size < end) break
                out += rest.copyOfRange(2, end)
                rest = rest.copyOfRange(end, rest.size)
            }
            return out
        }
    }
}
