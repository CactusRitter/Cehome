package com.cehome.app.lab

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.cehome.app.BuildConfig
import com.cehome.app.home.Light
import com.cehome.app.home.LightColor
import com.cehome.app.home.Media
import com.cehome.app.home.Room
import com.cehome.app.home.Scene
import com.cehome.app.home.HomeState
import com.cehome.app.home.Source
import com.cehome.app.hub.HubLink
import com.cehome.app.hub.HubMessage
import com.cehome.app.hub.HubMode
import com.cehome.app.hub.HubSource
import com.cehome.app.hub.HubState
import com.cehome.app.spotify.MusicState
import com.cehome.app.spotify.NowPlaying
import com.cehome.app.spotify.QueueTrack
import com.cehome.app.spotify.Playlist
import com.cehome.app.spotify.SpotifyDevice

/**
 * «Cehome Lab» only (BuildConfig.LAB is false in release, so none of this is ever reached there): a made-up house to
 * try the Home design where the emulator has no Hue bridge or Google Home. It can be switched off in the side menu.
 */
object Lab {
    /** True while the sample house replaces the real one. Always false outside the Lab build. */
    var sample by mutableStateOf(BuildConfig.LAB)
    val active: Boolean get() = BuildConfig.LAB && sample

    private fun light(id: String, name: String, on: Boolean, level: Float?, color: LightColor? = null, plug: Boolean = false) =
        Light(id, name, on, level, plug, true, Source.HUE, whites = true, colors = color is LightColor.Xy, color = color)

    private val amber = LightColor.Xy(0.5128f, 0.4147f)
    private val pink = LightColor.Xy(0.4443f, 0.2263f)

    val house = HomeState(
        rooms = listOf(
            Room(
                "salon", "Salón",
                listOf(
                    light("l1", "Luz de pie", true, 0.72f, LightColor.White(380)),
                    light("l2", "Lámpara sofá", true, 0.5f, amber),
                    light("l3", "Techo", false, 1f),
                    light("l4", "Estantería", false, 0.6f),
                ),
                List(5) { Scene("s$it", listOf("Relax", "Lectura", "Cine", "Cena", "Fiesta")[it], it == 0) }, source = Source.HUE,
            ),
            Room(
                "dorm", "Dormitorio",
                listOf(light("l5", "Mesa de noche", true, 0.35f, pink), light("l6", "Techo", false, 1f), light("l7", "Armario", false, 1f)),
                List(4) { Scene("d$it", listOf("Dormir", "Despertar", "Lectura", "Noche")[it], false) }, source = Source.HUE,
            ),
            Room("coc", "Cocina", listOf(light("l8", "Encimera", false, 1f)), List(2) { Scene("c$it", listOf("Cocinar", "Noche")[it], false) }, source = Source.HUE),
            Room("des", "Despacho", listOf(light("l9", "Escritorio", false, 0.8f), light("l10", "Techo", false, 1f)), source = Source.HUE),
        ),
        media = listOf(
            Media("hub", "Surround Hub X", "Salón", true, true, 0.25f, null),
            Media("nest1", "Nest Salón", "Salón", true, true, 0.4f, true),
            Media("nest2", "Nest Dormitorio", "Dormitorio", true, true, 0.6f, false),
            Media("proj", "Proyector", "Salón", true, true, null, null, screen = true),
        ),
        lightsFrom = Source.HUE,
        loading = false,
    )

    /** The Hub favourites, as keys that match [house]. */
    val favorites = listOf("l:Salón/Luz de pie", "l:Dormitorio/Mesa de noche", "m:hub", "m:proj")
    val hub = HubState(
        enabled = true, link = HubLink.CONNECTED, name = "Surround Hub X", on = true,
        sources = listOf(HubSource(0, "eARC", true)), mode = HubMode.DOLBY_MOVIE,
        volumes = mapOf(0 to HubMessage.Volume(0, false, 25)),
    )

    private val nest = SpotifyDevice("nest1", "Nest Salón", "Speaker", true, 40)
    /** The sample cover that "plays": a light and a warm one or a dark one (a tap on a sample playlist switches it). */
    var cover by androidx.compose.runtime.mutableStateOf("lab:light")
    private var coversDone = false
    private val started = System.currentTimeMillis()

    /** Draws the two sample covers and gives them to the cover cache. */
    fun registerCovers() {
        if (coversDone) return
        coversDone = true
        fun make(top: Int, bottom: Int, dot: Int): android.graphics.Bitmap {
            val b = android.graphics.Bitmap.createBitmap(256, 256, android.graphics.Bitmap.Config.ARGB_8888)
            val c = android.graphics.Canvas(b)
            val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            p.shader = android.graphics.LinearGradient(0f, 0f, 256f, 256f, top, bottom, android.graphics.Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, 256f, 256f, p)
            p.shader = null; p.color = dot
            c.drawCircle(128f, 118f, 62f, p)
            return b
        }
        com.cehome.app.ui.registerCover("lab:light", make(0xFFFFE2B8.toInt(), 0xFFF3A982.toInt(), 0xFFFFF4E0.toInt()))
        com.cehome.app.ui.registerCover("lab:dark", make(0xFF0E1230.toInt(), 0xFF3A1D5C.toInt(), 0xFF7A4DFF.toInt()))
        // Four colours in four corners, to see the second colour at work.
        val m = android.graphics.Bitmap.createBitmap(256, 256, android.graphics.Bitmap.Config.ARGB_8888)
        val mc = android.graphics.Canvas(m)
        val mp = android.graphics.Paint()
        listOf(0xFF1FA89A, 0xFFE0457B, 0xFFF2B233, 0xFF3A5BD9).forEachIndexed { i, col -> mp.color = col.toInt(); mc.drawRect((i % 2) * 128f, (i / 2) * 128f, (i % 2) * 128f + 128f, (i / 2) * 128f + 128f, mp) }
        com.cehome.app.ui.registerCover("lab:multi", m)
    }

    val music: MusicState get() = MusicState(
        configured = true, signedIn = true,
        now = NowPlaying(true, "Weightless", "Marconi Union", cover, nest, progressMs = 84_000, durationMs = 221_000, readAt = started, contextUri = "p1"),
        devices = listOf(nest, SpotifyDevice("nest2", "Nest Dormitorio", "Speaker", false, 60), SpotifyDevice("hub", "Surround Hub X", "Speaker", false, null)),
        playlists = listOf(Playlist("p1", "Chill Evening", "lab:light"), Playlist("p2", "Daily Mix 1", "lab:dark"), Playlist("p3", "Focus", "lab:light"), Playlist("p4", "Rock Classics", "lab:dark"), Playlist("p5", "Mezcla", "lab:multi")),
        queue = listOf(QueueTrack("Strobe", "deadmau5", null), QueueTrack("Open Eye Signal", "Jon Hopkins", null), QueueTrack("Porcelain", "Moby", null), QueueTrack("Teardrop", "Massive Attack", null), QueueTrack("Svefn-g-englar", "Sigur Rós", null)),
        recent = listOf(Playlist("p3", "Focus", "lab:light"), Playlist("p4", "Rock Classics", "lab:dark"), Playlist("a1", "Ambient 1", "lab:light")),
        albums = listOf(Playlist("a1", "Ambient 1", null), Playlist("a2", "Mezzanine", null)),
    )

    /** Since when a light has been on (the real app only knows it from the moment it sees it switch on). */
    val since = mapOf("l1" to "19:40", "l2" to "19:40", "l5" to "21:05")

    val routines = listOf("Buenas noches", "Cine", "Salir")

    // --- Routines (sample, Lab only) ---
    private fun room(vararg names: String) = names.map { com.cehome.app.routines.DeviceRef(it) }

    /** Sample routines: switching one on or off in Lab only changes this list. */
    var sampleRoutines by mutableStateOf(
        listOf(
            com.cehome.app.routines.Routine(
                "s1", "Buenas noches",
                starters = listOf(com.cehome.app.routines.Starter.At(com.cehome.app.routines.TimeOfDay.Clock(23 * 60))),
                conditions = listOf(com.cehome.app.routines.Condition.Presence(true)),
                steps = listOf(
                    com.cehome.app.routines.Step.Lights(room("Salón", "Dormitorio", "Cocina", "Despacho"), com.cehome.app.routines.LightMode.OFF),
                    com.cehome.app.routines.Step.Music("p1", "Chill Evening", "Dormitorio"),
                    com.cehome.app.routines.Step.MusicVolume(15),
                    com.cehome.app.routines.Step.Hub(on = false),
                ),
            ),
            com.cehome.app.routines.Routine(
                "s2", "Llegar a casa",
                starters = listOf(com.cehome.app.routines.Starter.Arrive),
                conditions = listOf(com.cehome.app.routines.Condition.Daylight(false)),
                steps = listOf(
                    com.cehome.app.routines.Step.Lights(listOf(com.cehome.app.routines.DeviceRef("Salón", "Luz de pie")), com.cehome.app.routines.LightMode.ON, level = 70),
                    com.cehome.app.routines.Step.Hub(on = true),
                ),
            ),
            com.cehome.app.routines.Routine(
                "s3", "Salir de casa",
                starters = listOf(com.cehome.app.routines.Starter.Leave),
                steps = listOf(com.cehome.app.routines.Step.AllOff),
            ),
            com.cehome.app.routines.Routine(
                "s4", "Despertar",
                starters = listOf(com.cehome.app.routines.Starter.At(com.cehome.app.routines.TimeOfDay.Clock(7 * 60 + 15), days = (1..5).toSet())),
                steps = listOf(com.cehome.app.routines.Step.Lights(room("Dormitorio"), com.cehome.app.routines.LightMode.ON, level = 30, fade = 300)),
                enabled = false,
            ),
            com.cehome.app.routines.Routine(
                "s5", "Cine",
                steps = listOf(
                    com.cehome.app.routines.Step.Hub(on = true),
                    com.cehome.app.routines.Step.Lights(room("Salón"), com.cehome.app.routines.LightMode.ADJUST, level = 15),
                ),
            ),
        ),
    )

    private fun ago(minutes: Int) = started - minutes * 60_000L
    private fun yesterday(h: Int, m: Int) = java.time.LocalDate.now().minusDays(1).atTime(h, m).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()

    /** Sample runs: some today, some yesterday, one that failed. */
    val sampleHistory: Map<String, List<com.cehome.app.routines.RunRecord>>
        get() = mapOf(
            "s1" to listOf(com.cehome.app.routines.RunRecord(yesterday(23, 0), true)),
            "s2" to listOf(com.cehome.app.routines.RunRecord(yesterday(19, 40), true)),
            "s3" to listOf(com.cehome.app.routines.RunRecord(ago(90), true)),
            "s5" to listOf(com.cehome.app.routines.RunRecord(yesterday(21, 15), false, "Surround Hub X")),
        )

    /** Sample starts that did not go ahead: a condition not met, and a routine that was off. */
    val sampleSkips: List<com.cehome.app.routines.SkipRecord>
        get() = listOf(
            com.cehome.app.routines.SkipRecord("s4", ago(200), com.cehome.app.routines.SKIP_OFF),
            com.cehome.app.routines.SkipRecord("s2", ago(300), com.cehome.app.routines.SKIP_CONDITION, "Es de noche"),
        )
}

/** Sample "last time on" of lights that are off: yesterday evening. */
val Lab.lastOff: Map<String, Long>
    get() {
        fun yesterday(h: Int, m: Int) = java.time.LocalDate.now().minusDays(1).atTime(h, m).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        return mapOf("l3" to yesterday(23, 10), "l4" to yesterday(21, 30))
    }
