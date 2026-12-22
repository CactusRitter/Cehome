package com.cehome.app.spotify

import com.cehome.app.TestApp
import com.cehome.app.testApp
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList

/** Spotify as its Web API answers: what plays, the speakers, and the orders. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestApp::class)
class SpotifyTest {
    private var session = true
    private val answers = HashMap<String, MockResponse>()
    private val orders = CopyOnWriteArrayList<Pair<String, String>>()
    private val server = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path!!
                if (request.method == "GET") return answers[path.substringBefore('?')] ?: MockResponse().setResponseCode(404)
                orders += (request.method + " " + path) to request.body.readUtf8()
                return answers[request.method + " " + path.substringBefore('?')] ?: MockResponse().setResponseCode(204)
            }
        }
        start()
    }
    private val spotify = Spotify(testApp(), object : SpotifyAuth(testApp(), "client") {
        override val signedIn get() = session
        override suspend fun accessToken() = if (session) "token" else null
    }, server.url("").toString().trimEnd('/'))

    @After fun close() = server.shutdown()

    private fun says(path: String, json: String) { answers[path] = MockResponse().setBody(json) }
    private fun read() = runBlocking { spotify.refresh() }.let { spotify.state.value }
    private fun playing() {
        says("/me/player", """{"is_playing":true,"progress_ms":1000,"device":{"id":"pc","name":"PC","type":"Computer","is_active":true,"volume_percent":99},"context":{"uri":"spotify:playlist:rain"},
            "item":{"name":"Lluvia","duration_ms":60000,"artists":[{"name":"Uno"},{"name":"Dos"}],"album":{"images":[{"url":"big"},{"url":"small"}]}}}""")
        says("/me/player/devices", """{"devices":[{"id":"pc","name":"PC","type":"Computer","is_active":true,"volume_percent":99},{"id":"nest","name":"Nest Dormitorio","type":"Speaker","is_active":false,"volume_percent":null}]}""")
        says("/me/playlists", """{"items":[{"uri":"spotify:playlist:rain","name":"Tormenta","images":[{"url":"cover"}]},null,{"uri":"spotify:playlist:empty","name":"Vacía","images":null}]}""")
    }

    @Test fun whatPlaysAndWhere() {
        playing()
        val state = read()
        assertEquals("Lluvia", state.now!!.title)
        assertEquals("Uno, Dos", state.now!!.artist)
        assertEquals("big", state.now!!.artUrl)
        assertEquals("PC", state.now!!.device!!.name)
        assertEquals(listOf(99, null), state.devices.map { it.volume })
        assertEquals(listOf("Tormenta", "Vacía"), state.playlists.map { it.name })
        assertFalse(state.loading)
    }

    @Test fun aPodcastAndSilence() {
        says("/me/player", """{"is_playing":true,"item":{"name":"Episodio","duration_ms":5,"show":{"name":"Programa"},"images":[{"url":"show"}]}}""")
        assertEquals("Programa", read().now!!.artist)
        assertEquals("show", spotify.state.value.now!!.artUrl)
        // Nothing playing: Spotify answers with nothing.
        answers["/me/player"] = MockResponse().setResponseCode(204)
        assertNull(read().now)
    }

    /** A moment without network (or too many questions) is not silence, nor a house without speakers. */
    @Test fun aFailedReadingKeepsWhatWasKnown() {
        playing()
        read()
        answers["/me/player"] = MockResponse().setResponseCode(429)
        answers["/me/player/devices"] = MockResponse().setResponseCode(500)
        answers["/me/playlists"] = MockResponse().setResponseCode(500)
        val state = runBlocking { spotify.refresh(withPlaylists = true) }.let { spotify.state.value }
        assertEquals("Lluvia", state.now?.title)
        assertEquals(2, state.devices.size)
        assertEquals(2, state.playlists.size)
        assertFalse(state.loading)
    }

    @Test fun ordersGoToTheSpeakerAsked() {
        playing()
        runBlocking {
            spotify.transfer("nest")
            spotify.playContext("spotify:playlist:rain", "a b&c")
            spotify.volume(140)
            spotify.seek(-5)
        }
        assertEquals(listOf("PUT /me/player", "PUT /me/player/play?device_id=a+b%26c", "PUT /me/player/volume?volume_percent=100", "PUT /me/player/seek?position_ms=0"), orders.map { it.first })
        assertEquals("""["nest"]""", JSONObject(orders[0].second).getJSONArray("device_ids").toString())
        assertTrue(JSONObject(orders[0].second).getBoolean("play"))
        assertEquals("spotify:playlist:rain", JSONObject(orders[1].second).getString("context_uri"))
    }

    @Test fun aCastSpeakerAnswersWithSomethingThatIsNotJson() {
        answers["PUT /me/player/pause"] = MockResponse().setBody("a1b2c3")
        runBlocking { spotify.pause() }
        assertEquals(1, orders.size)
    }

    @Test fun aRefusedOrderIsAFailure() {
        answers["PUT /me/player"] = MockResponse().setResponseCode(404)
        assertEquals(404, (runCatching { runBlocking { spotify.transfer("asleep") } }.exceptionOrNull() as SpotifyException).code)
        session = false
        assertEquals(401, (runCatching { runBlocking { spotify.pause() } }.exceptionOrNull() as SpotifyException).code)
        assertFalse(spotify.state.value.signedIn)
    }

    @Test fun aSpeakerIsFoundByItsNameWhateverTheCase() {
        playing()
        assertEquals("nest", runBlocking { spotify.deviceNamed("NEST dormitorio") })
        assertNull(runBlocking { spotify.deviceNamed("Nest Salón") })
    }

    @Test fun lastPlayedWithoutRepeating() {
        playing()
        says("/me/player/recently-played", """{"items":[
            {"track":{"album":{"uri":"spotify:album:a","name":"Disco","images":[{"url":"x"}]}},"context":{"uri":"spotify:playlist:rain"}},
            {"track":{"album":{"uri":"spotify:album:a","name":"Disco","images":[{"url":"x"}]}},"context":{"uri":"spotify:playlist:rain"}},
            {"track":{"album":{"uri":"spotify:album:a","name":"Disco","images":[{"url":"x"}]}},"context":null},
            {"track":{"album":{"uri":"spotify:album:b","name":"Otro","images":[]}},"context":{"uri":"spotify:playlist:someone-elses"}}]}""")
        assertEquals(listOf("Tormenta", "Disco"), read().recent.map { it.name })
    }
}
