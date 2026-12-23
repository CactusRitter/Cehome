package com.cehome.app.films

import com.cehome.app.TestApp
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** From a barcode to a film, with the names that UPCitemdb really gave on 2026-12-23 to boxes sold in Austria. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestApp::class)
class BoxFinderTest {
    private val names = HashMap<String, List<String>>()
    /** What TMDB finds, as it does: every word has to be there. */
    private val movies = HashMap<String, List<Triple<Int, String, Int>>>()
    private val boxes = HashMap<String, List<Triple<Int, String, Int>>>()
    private var busy = 0
    private var reset = 2L
    private val server = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val url = request.requestUrl!!
                if (url.encodedPath == "/lookup") {
                    if (busy-- > 0) return MockResponse().setResponseCode(429).setHeader("X-RateLimit-Reset", "${System.currentTimeMillis() / 1000 + reset}")
                    val found = names[url.queryParameter("upc")].orEmpty()
                    return MockResponse().setBody(JSONObject().put("code", "OK").put("items", JSONArray(found.map { JSONObject().put("title", it) })).toString())
                }
                val asked = Films.plain(url.queryParameter("query")!!)
                val list = (if ("movie" in url.encodedPath) movies else if ("collection" in url.encodedPath) boxes else emptyMap()).entries.firstOrNull { Films.plain(it.key) == asked }?.value.orEmpty()
                return MockResponse().setBody(JSONObject().put("results", JSONArray(list.map { (id, title, year) -> JSONObject().put("id", id).put("title", title).put("original_title", title).put("original_language", "en").put("release_date", "$year-01-01") })).toString())
            }
        }
    }
    private val keys = object : KeyBox { var key: String? = "0123456789abcdef0123456789abcdef"; override fun load() = key; override fun save(key: String) { this.key = key }; override fun clear() { key = null } }
    private var shelf = listOf(
        Film("i", "Interstellar", 2014, source = "movie/157336"), Film("b", "Blade Runner", 1982, source = "movie/78"), Film("b2", "Blade Runner 2049", 2017, source = "movie/335984"),
        Film("s", "The Shawshank Redemption", 1994, source = "movie/278"), Film("p", "The Prestige", 2006, source = "movie/1124"),
        Film("l", "The Lord of the Rings Trilogy", 2001, source = "collection/119", parts = listOf(FilmPart("The Lord of the Rings: The Two Towers", 2002))),
    )
    private val finder by lazy { BoxFinder({ shelf }, Tmdb(keys, server.url("/3/")), BoxLookup(server.url("/lookup"))) }
    private fun code(name: String?) = runBlocking { names["4006381333931"] = listOfNotNull(name); finder.byCode("4006381333931") }
    private fun BoxGuess.first() = options.firstOrNull()?.let { it.film?.id ?: it.found?.source }

    @After fun stop() = server.shutdown()

    @Test fun theTitleComesOutOfWhatTheShopWrites() {
        mapOf(
            "Interstellar (4k Ultra Hd + 2d-blu-ray) (2-disc ... | Dvd | Condition Very Good" to "Interstellar",
            "Interstellar [UHD]  Science Fiction" to "Interstellar Science Fiction",
            "Blade Runner 2049 | Dvd | Condition Very Good" to "Blade Runner 2049",
            "Blade Runner 2049 - (german Import) (uk Import) Dvd [region 2]" to "Blade Runner 2049",
            "Prestige: Die Meister Der Magi [de-version, Regio 2/b] - Blu Ray3 Warner Ho" to "Prestige: Die Meister Der Magi",
            "Doctor Strange [de-version, Regio 2/b]-dvd" to "Doctor Strange",
            "Die Tudors - Die Komplette Erste Season [3 Dvds] ... | Dvd | Condition Very Good" to "Die Tudors - Die Komplette Erste Season",
            "Der Bomber (new Digital Remastered) By Michele Lupo | Dvd | Condition Very Good" to "Der Bomber By Michele Lupo",
            "Anchorman - Die Legende Von Ron Burgundy - Paramount Home Entertainment Dvd" to "Anchorman - Die Legende Von Ron Burgundy",
            "Dune: Part Two 4K UHD + Blu-ray Steelbook Limited Edition" to "Dune: Part Two", "Alita 3D Blu-Ray" to "Alita",
            // Words that are also of a film stay.
            "Us (4K Ultra HD)" to "Us", "Universal Soldier Blu-ray" to "Universal Soldier", "New York, New York DVD" to "New York, New York", "2001: A Space Odyssey 4K" to "2001: A Space Odyssey",
        ).forEach { (name, title) -> assertEquals(name, title, BoxTitle.clean(name)) }
    }

    @Test fun itIsShortenedUntilItSaysSomethingNoMore() {
        assertEquals("Prestige: Die Meister Der Magi", BoxTitle.queries("Prestige: Die Meister Der Magi [de").first())
        assertTrue("Prestige" in BoxTitle.queries("Prestige: Die Meister Der Magi [de"))
        assertTrue("Die Bestimmung-divergent" in BoxTitle.queries("Die Bestimmung-divergent (dvd)-shailene Woodley / Theo James-dvd"))
        BoxTitle.queries("Der Bomber By Michele Lupo").let { assertTrue("Der Bomber" in it); assertTrue("Der" !in it) }
        assertEquals(listOf("Us"), BoxTitle.queries("Us (4K)"))
        assertTrue(BoxTitle.queries("(4K) [UHD]").isEmpty())
    }

    @Test fun theDiscsAreSaidToo() {
        assertEquals(setOf(Disc.UHD, Disc.BLURAY), BoxTitle.discs(listOf("Interstellar (4k Ultra Hd + 2d-blu-ray)")))
        assertEquals(setOf(Disc.BLURAY, Disc.BLURAY_3D), BoxTitle.discs(listOf("Ready Player One Blu-ray 3D")))
        assertEquals(setOf(Disc.DVD), BoxTitle.discs(listOf("Der Bomber Dvd")))
        assertTrue(BoxTitle.discs(listOf("Her")).isEmpty())
    }

    @Test fun oneOfTheShelfIsFoundEvenWithoutTmdb() {
        keys.key = null
        assertEquals("i", code("Interstellar (4k Ultra Hd + 2d-blu-ray) (2-disc ... | Dvd | Condition Very Good").first())
        assertEquals("b2", code("Blade Runner 2049 | Dvd | Condition Very Good").first())
        assertNull(code("Die Verurteilten [Blu-ray]").first())
    }

    @Test fun aGermanTitleIsTheSameFilm() {
        movies["Die Verurteilten"] = listOf(Triple(278, "The Shawshank Redemption", 1994))
        movies["Meister der Magie"] = listOf(Triple(9, "Another", 2010), Triple(1124, "The Prestige", 2006))
        code("Die Verurteilten [Blu-ray]").let { assertEquals("s", it.first()); assertEquals(setOf(Disc.BLURAY), it.discs) }
        // The one of the shelf goes before a better known one.
        assertEquals("p", code("Prestige: Die Meister Der Magi [de-version, Regio 2/b] - Blu Ray3 Warner Ho").first())
        code("Meister der Magie (4K)").let { assertEquals(listOf("p", "movie/9"), it.options.map { o -> o.film?.id ?: o.found?.source }) }
    }

    @Test fun aBoxWithSeveralFilms() {
        boxes["Der Herr der Ringe"] = listOf(Triple(119, "The Lord of the Rings Collection", 0))
        assertEquals("l", code("Der Herr der Ringe Trilogie (4K UHD)").first())
        movies["Der Herr der Ringe"] = listOf(Triple(121, "The Lord of the Rings: The Two Towers", 2002))
        assertEquals("l", code("Der Herr der Ringe: Extended Edition Box").first())
    }

    @Test fun aNewFilmAndAnotherEditionOfOneHeHas() {
        movies["Oppenheimer"] = listOf(Triple(872585, "Oppenheimer", 2023))
        code("Oppenheimer 4K UHD + Blu-ray").let { assertEquals("movie/872585", it.first()); assertEquals("Oppenheimer", it.said) }
        // Its box already has its own code, so this is another box.
        shelf = shelf.map { if (it.id == "i") it.copy(code = "5051890309471") else it }
        movies["Interstellar"] = listOf(Triple(157336, "Interstellar", 2014))
        assertEquals("movie/157336", code("Interstellar Blu-ray").first())
    }

    @Test fun nobodyKnowsIt() {
        assertEquals(BoxGuess(null, emptyList()), code(null))
        code("Something nobody made (DVD)").let { assertEquals("Something nobody made", it.said); assertTrue(it.options.isEmpty()) }
    }

    @Test fun askedTooFastItWaitsItsTurn() {
        busy = 1
        val waits = mutableListOf<Int>()
        names["1"] = listOf("Interstellar")
        assertEquals("i", runBlocking { finder.byCode("1") { waits += it } }.first())
        assertEquals(1, waits.size)
        assertTrue(waits.single() in 1..3)
        // Tomorrow is too long to wait.
        busy = 1; reset = 40_000
        assertTrue(runCatching { runBlocking { finder.byCode("1") } }.isFailure)
    }

    /** What the phone really read on these covers (S26, 2026-12-23). */
    @Test fun titlesAreDrawnNotWritten() {
        val titles = listOf("Interstellar", "Arrival", "Mad Max: Fury Road", "The Prestige", "Her", "Gladiator", "Life of Pi", "The Matrix", "The Matrix Reloaded", "Blade Runner", "The Martian", "Dune", "Dune: Part Two")
        fun read(vararg lines: String) = titles.filter { BoxFinder.onCover(it, Films.plain(lines.joinToString(" "))) }
        assertEquals(listOf("Interstellar"), read("INTE RS TELLAR"))
        assertEquals(listOf("Arrival"), read("A RR VAL", "AR"))
        assertEquals(listOf("Mad Max: Fury Road"), read("MAX", "MAD", "FURY ROAD"))
        assertEquals(listOf("The Prestige"), read("THEPRESTIGE"))
        assertEquals(listOf("Her"), read("her"))
        assertEquals(listOf("The Matrix"), read("MATRIX"))
        assertEquals(listOf("Gladiator"), read("GLADIATOR")); assertEquals(listOf("Life of Pi"), read("LIFE OF PI"))
        assertEquals(emptyList<String>(), read("T W", "PA RT")); assertEquals(emptyList<String>(), read()); assertEquals(emptyList<String>(), read("THE OTHER ONE", "WHERE THERE IS NOTHING"))
    }

    @Test fun theWordsOfACover() {
        assertEquals("b2", runBlocking { finder.byWords(listOf("BLADE RUNNER", "2049", "RYAN GOSLING", "HARRISON FORD")) }.first())
        assertEquals("b", runBlocking { finder.byWords(listOf("BLADE RUNNER", "THE FINAL CUT")) }.first())
        movies["OPPENHEIMER"] = listOf(Triple(872585, "Oppenheimer", 2023))
        assertEquals("movie/872585", runBlocking { finder.byWords(listOf("OPPENHEIMER", "A FILM BY CHRISTOPHER NOLAN", "4K ULTRA HD")) }.first())
        assertTrue(runBlocking { finder.byWords(listOf("4K", "16")) }.options.isEmpty())
    }
}
