package com.cehome.app.films

import com.cehome.app.TestApp
import com.cehome.app.testApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

/** What can be heard and read on a box, from pages written like those of bluray-disc.de and iMusic. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestApp::class)
class LanguagesTest {
    private val server = MockWebServer()
    private val answers = mutableMapOf<String, MockResponse>()
    private val asked = mutableListOf<String>()
    init {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val key = request.path!! + if (request.method == "POST") " " + Regex("sq=(\\d+)").find(request.body.readUtf8())!!.groupValues[1] else ""
                synchronized(asked) { asked += key }
                return answers[key] ?: MockResponse().setResponseCode(404)
            }
        }
        server.start()
    }
    @After fun stop() = server.shutdown()

    private fun page(audio: String, subtitles: String) = """<div class="key">Sprachen:</div>
        <div class="val">$audio</div> <div class="space10"></div>
        <div class="key">Untertitel:</div>
        <div class="val">$subtitles</div><div class="key">Region:</div><div class="val">A, B, C</div>"""
    private val runner = page(
        "<b>Deutsch DTS-HD MA 5.1</b><br />Englisch Dolby Atmos<br />Englisch Dolby TrueHD 7.1<br />Lateinamerikanisches Spanisch DD 5.1<br />Spanisch DTS-HD MA 5.1<br />Englisch (H&ouml;rfilmfassung) DD 5.1<br /><br /><b>Blu-ray:</b><br />\n<b>Deutsch DTS-HD MA 5.1</b><br />\nPolnisch (Voice-Over) DD 2.0",
        "4K UHD:<br /><b>Deutsch f&uuml;r H&ouml;rgesch&auml;digte</b>, Englisch, Chinesisch (traditionell), Spanisch<br />\n<br />\n<b>Blu-ray:</b><br />\n<b>Deutsch</b>, Englisch- HG, Klingonisch",
    )

    @Test fun eachDiscHasItsOwn() {
        val (uhd, bluray) = Languages.readCollection(runner).also { assertEquals(2, it.size) }
        assertEquals(DiscLanguages(null, listOf(Track("de", "DTS-HD MA 5.1"), Track("en", "Dolby Atmos"), Track("en", "Dolby TrueHD 7.1"), Track("es-419", "DD 5.1"), Track("es", "DTS-HD MA 5.1"), Track("en", "DD 5.1", true)), listOf("de", "en", "zh-Hant", "es")), uhd)
        assertEquals(DiscLanguages("Blu-ray", listOf(Track("de", "DTS-HD MA 5.1"), Track("pl", "DD 2.0")), listOf("de", "en", "Klingonisch")), bluray)
        // His first, each one once, and what is told for the blind at the end.
        assertEquals(listOf("es", "en", "de", "es-419", "en*"), Languages.heard(uhd, listOf("es", "en", "de")).map { it.language + if (it.described) "*" else "" })
        assertEquals(listOf("es", "en", "de", "zh-Hant"), Languages.read(uhd, listOf("es", "en", "de")))
    }

    @Test fun aLanguageHasAllItsTracks() {
        fun english(vararg sounds: String) = Languages.heard(DiscLanguages(null, listOf(Track("de", "DTS-HD MA 5.1")) + sounds.map { Track("en", it) }), listOf("en")).first().sounds
        // "Across the Spider-Verse": three to choose in the menu of the disc.
        assertEquals(listOf("Dolby Atmos", "Dolby TrueHD 7.1", "DTS-HD 5.1"), english("Dolby Atmos", "Dolby TrueHD 7.1", "DTS-HD MA 5.1"))
        // César's "Into the Spider-Verse", as its page has it.
        assertEquals(listOf("Dolby Atmos 7.1", "DTS-HD 5.1"), english("Dolby Atmos 7.1", "DTS-HD MA 5.1"))
        assertEquals(listOf("Dolby TrueHD 5.1", "Dolby Digital 5.1"), english("Dolby TrueHD 5.1", "DD 5.1"))
        assertEquals(listOf("Dolby Atmos", "DTS-HD 7.1"), english("Dolby Atmos", "DTS-HD MA 7.1"))
        assertEquals(emptyList<String>(), Languages.heard(DiscLanguages(null, listOf(Track("en"))), listOf("en")).single().sounds)
    }

    @Test fun subtitlesSaidOnceAreOfAllTheDiscs() {
        val all = Languages.readCollection(page("Final Cut 4K UHD: <br />Deutsch Dolby Atmos<br /><br />Kinofassung 4K UHD:<br />Englisch DD 2.0", "Deutsch, Englisch"))
        assertEquals(listOf("Final Cut 4K UHD", "Kinofassung 4K UHD"), all.map { it.disc })
        assertTrue(all.all { it.subtitles == listOf("de", "en") })
        assertEquals(emptyList<DiscLanguages>(), Languages.readCollection("<html>nothing</html>"))
    }

    private fun shop(language: String, subtitles: String) = """<title>Anime · Mugen Train (Blu-ray) (2022)</title><table><tr> <td>Language</td> <td> $language </td> </tr> <tr> <td>Subtitles</td> <td> $subtitles </td> </tr><tr><td>Director</td><td><span>Finnish</span></td></tr></table>"""
    private fun label(name: String) = """<a href="/x"> <span class="label label-info"> $name </span> </a> &nbsp; """

    @Test fun theShopSaysItInEnglish() {
        assertEquals(listOf(DiscLanguages(null, listOf(Track("en"), Track("ja")), listOf("en"))), Languages.readShop(shop(label("English") + label("Japanese"), label("English"))))
        assertEquals(listOf(DiscLanguages(null, emptyList(), listOf("en"))), Languages.readShop(shop("Original language", label("English"))))
        assertEquals(emptyList<DiscLanguages>(), Languages.readShop("<title>x</title>"))
    }

    @Test fun theyAreCalledAsInThePhone() {
        assertEquals("alemán", Languages.nameOf("de", Locale.forLanguageTag("es")))
        assertEquals("Klingonisch", Languages.nameOf("Klingonisch"))
        assertEquals("DTS-HD 5.1", Languages.soundName("DTS-HD MA 5.1"))
        assertEquals("Dolby Digital 5.1", Languages.soundName("DD 5.1"))
    }

    private val store = testApp().films
    private val finder = LanguageFinder(store, CoroutineScope(Dispatchers.IO), DiscCollection(server.url("/suche/")), WorldShop(server.url("/movies/")), pause = 0)
    private fun result(vararg all: Pair<String, String>) = MockResponse().setBody(all.joinToString("") { (path, name) -> """<a href="${server.url(path)}"><b>$name</b></a>""" })

    @Test fun theRightEditionIsAsked() = runBlocking {
        answers["/suche/ 1"] = result("/blu-ray-filme/1-steel" to "Dune 4K (Steelbook) (4K UHD)", "/blu-ray-filme/2-dune" to "Dune 4K (4K UHD)")
        answers["/blu-ray-filme/1-steel"] = MockResponse().setBody(page("Deutsch DD 5.1", "Deutsch"))
        answers["/blu-ray-filme/2-dune"] = MockResponse().setBody(page("Englisch DD 5.1", "Deutsch"))
        assertEquals("en", finder.find("1").single().audio.single().language)
        assertEquals("de", finder.find("1", "Steelbook").single().audio.single().language)
        // Only its own pages are opened.
        assertEquals(emptyList<DiscLanguages>(), DiscCollection(server.url("/suche/")).languages("https://example.com/blu-ray-filme/1-x"))
    }

    @Test fun everyBoxIsAskedOnce() = runBlocking {
        answers["/suche/ 1"] = result("/blu-ray-filme/2-dune" to "Dune 4K (4K UHD)")
        answers["/blu-ray-filme/2-dune"] = MockResponse().setBody(page("Englisch DD 5.1", "Deutsch"))
        answers["/suche/ 2"] = result(); answers["/movies/2"] = MockResponse().setBody(shop(label("Japanese"), label("English")))
        answers["/suche/ 3"] = result()
        val byHand = listOf(DiscLanguages(null, listOf(Track("es"))))
        listOf(Film("a", "Dune", code = "1"), Film("b", "Train", code = "2"), Film("c", "Unknown", code = "3", languages = byHand), Film("d", "No code")).forEach(store::save)
        finder.start()!!.join()
        assertEquals("en", store.film("a")!!.languages.single().audio.single().language)
        assertEquals("ja", store.film("b")!!.languages.single().audio.single().language)
        // Nobody knows it: what he wrote stays, and it is not asked for again.
        assertEquals(byHand, store.film("c")!!.languages)
        assertNull(finder.start())
        assertFalse(LanguageFinder.lacks(store.film("d")!!))
        // With another code it is another edition.
        store.update("a") { it.copy(code = "2") }
        assertTrue(LanguageFinder.lacks(store.film("a")!!))
    }

    @Test fun whatFailsIsAskedAnotherDay() = runBlocking {
        answers["/suche/ 1"] = MockResponse().setResponseCode(503)
        (1..5).forEach { store.save(Film("$it", "Film $it", code = "1")) }
        finder.start()!!.join()
        assertEquals(3, asked.count { it == "/suche/ 1" })
        assertTrue(store.films.value.all(LanguageFinder::lacks))
    }
}
