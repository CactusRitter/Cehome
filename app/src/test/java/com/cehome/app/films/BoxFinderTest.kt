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
    private val series = HashMap<String, List<Triple<Int, String, Int>>>()
    /** The titles TMDB gives in German for what it calls otherwise in English. */
    private val german = HashMap<Int, String>()
    private var busy = 0
    private var details = "{}"
    private var saga = "{}"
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
                if (url.encodedPath == "/3/collection/328") return MockResponse().setBody(saga)
                if (url.encodedPath == "/3/movie/872585") return MockResponse().setBody(details)
                if ("/season" in url.encodedPath || url.encodedPath.startsWith("/3/tv/")) return MockResponse().setBody("""{"seasons":[{"season_number":1,"name":"Unwavering Resolve Arc","air_date":"2019-04-06"},{"season_number":3,"name":"Entertainment District Arc","air_date":"2021-12-05"}]}""")
                val asked = Films.plain(url.queryParameter("query")!!)
                val list = (if ("movie" in url.encodedPath) movies else if ("collection" in url.encodedPath) boxes else series).entries.firstOrNull { Films.plain(it.key) == asked }?.value.orEmpty()
                return MockResponse().setBody(JSONObject().put("results", JSONArray(list.map { (id, title, year) -> JSONObject().put("id", id).put("title", if (url.queryParameter("language") == "de-DE") german[id] ?: title else title).put("original_title", title).put("original_language", "en").put("release_date", "$year-01-01") })).toString())
            }
        }
    }
    private val keys = object : KeyBox { var key: String? = "0123456789abcdef0123456789abcdef"; override fun load() = key; override fun save(key: String) { this.key = key }; override fun clear() { key = null } }
    private var shelf = listOf(
        Film("i", "Interstellar", 2014, source = "movie/157336"), Film("b", "Blade Runner", 1982, source = "movie/78"), Film("b2", "Blade Runner 2049", 2017, source = "movie/335984"),
        Film("s", "The Shawshank Redemption", 1994, source = "movie/278"), Film("p", "The Prestige", 2006, source = "movie/1124"),
        Film("l", "The Lord of the Rings Trilogy", 2001, source = "collection/119", parts = listOf(FilmPart("The Lord of the Rings: The Two Towers", 2002))),
    )
    private val finder by lazy { BoxFinder({ shelf }, Tmdb(keys, server.url("/3/")), listOf(Shops(server.url("/lookup")))) }
    private fun code(name: String?) = runBlocking { names["4006381333931"] = listOfNotNull(name); finder.byCode("4006381333931") }
    /** What another source says of the box. */
    private fun box(vararg all: BoxName) = runBlocking { BoxFinder({ shelf }, Tmdb(keys, server.url("/3/")), listOf(object : BoxSource { override val name = "test"; override suspend fun names(code: String, waiting: (Int) -> Unit) = all.toList() })).byCode("1") }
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
        assertTrue("Uhrwerk Orange" in BoxTitle.queries("Stanley Kubricks Uhrwerk Orange"))
        // The actors before the title, as it came for César's box.
        assertTrue("2001 Odyssee Weltraum" in BoxTitle.queries("Douglas Rain,frank Miller,k...-2001: Odyssee Weltraum (us Import) Uhd_blu"))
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
        movies["Die Verurteilten"] = listOf(Triple(278, "The Shawshank Redemption", 1994)); german[278] = "Die Verurteilten"
        movies["Meister der Magie"] = listOf(Triple(9, "Meister der Magie", 2010), Triple(1124, "The Prestige", 2006)); german[1124] = "Prestige - Die Meister der Magie"
        code("Die Verurteilten [Blu-ray]").let { assertEquals("s", it.first()); assertEquals(setOf(Disc.BLURAY), it.box!!.discs) }
        // The one of the shelf goes before a better known one.
        assertEquals("p", code("Prestige: Die Meister Der Magi [de-version, Regio 2/b] - Blu Ray3 Warner Ho").first())
        code("Meister der Magie (4K)").let { assertEquals(listOf("movie/9"), it.options.map { o -> o.film?.id ?: o.found?.source }) }
    }

    @Test fun aBoxWithSeveralFilms() {
        boxes["Der Herr der Ringe"] = listOf(Triple(119, "The Lord of the Rings Collection", 0)); german[119] = "Der Herr der Ringe Filmreihe"
        assertEquals("l", code("Der Herr der Ringe Trilogie (4K UHD)").first())
        // One of its films, in a box of its own, is of the trilogy he has.
        movies["Der Herr der Ringe: Die zwei Türme"] = listOf(Triple(121, "The Lord of the Rings: The Two Towers", 2002)); german[121] = "Der Herr der Ringe: Die zwei Türme"
        assertEquals("l", code("Der Herr der Ringe: Die zwei Türme").first())
    }

    @Test fun aNewFilmAndAnotherEditionOfOneHeHas() {
        movies["Oppenheimer"] = listOf(Triple(872585, "Oppenheimer", 2023))
        code("Oppenheimer 4K UHD + Blu-ray").let { assertEquals("movie/872585", it.first()); assertEquals(setOf(Disc.UHD, Disc.BLURAY), it.box!!.discs) }
        // Its box already has its own code, so this is another box.
        shelf = shelf.map { if (it.id == "i") it.copy(code = "5051890309471") else it }
        movies["Interstellar"] = listOf(Triple(157336, "Interstellar", 2014))
        assertEquals("movie/157336", code("Interstellar Blu-ray").first())
    }

    /** What bluray-disc.de answered to César's own boxes on 2026-12-24. */
    @Test fun theGermanCollectionSaysTheExactEdition() {
        fun parse(text: String) = DiscCollection.parse(text)
        val both = setOf(Disc.UHD, Disc.BLURAY)
        assertEquals(BoxName("Her", 2013, setOf(Disc.BLURAY), null, true), parse("Her (2013) (Blu-ray + UV Copy)"))
        assertEquals(BoxName("2001 - Odyssee im Weltraum", null, both, null, true), parse("2001 - Odyssee im Weltraum 4K (4K UHD + Blu-ray + Bonus Blu-ray + Digital Copy)"))
        assertEquals(BoxName("Alita: Battle Angel", 2019, both + Disc.BLURAY_3D, "Neuauflage", true), parse("Alita: Battle Angel (2019) 4K (4K UHD + 3D Blu-ray + Blu-ray) (Neuauflage)"))
        assertEquals(BoxName("Apocalypse Now", null, setOf(Disc.UHD), "Final Cut, Collector's Edition", true), parse("Apocalypse Now (Final Cut) 4K (Collector's Edition) (2 4K UHD + 2 Bonus Blu-ray)"))
        assertEquals(BoxName("Big Fish - Der Zauber, der ein Leben zur Legende macht", null, setOf(Disc.UHD), null, true), parse("Big Fish - Der Zauber, der ein Leben zur Legende macht 4K (4K UHD)"))
        assertEquals(BoxName("Blade Runner 2049", null, both, "Limited Steelbook Edition", true), parse("Blade Runner 2049 4K (Limited Steelbook Edition) (4K UHD + Blu-ray + UV Copy)"))
        assertEquals(BoxName("Zurück in die Zukunft - Trilogie", null, both, null, true), parse("Zurück in die Zukunft - Trilogie 4K (3 4K UHD + 3 Blu-ray)"))
        val html = """<div><a class="review" href="https://bluray-disc.de/blu-ray-filme/1-her?review#ca" target="_blank" title="zum Review">REVIEW</a><a href="https://bluray-disc.de/blu-ray-filme/60213-her_2013_bluray_uv_copy" target="_blank"><b>Her &amp; H&ouml;r (2013) (Blu-ray)</b></a></div><a href="https://bluray-disc.de/blu-ray-news/filme/16-x"><b>News</b></a>"""
        assertEquals(listOf("Her & Hör"), DiscCollection.read(html).map { it.title })
        assertTrue(DiscCollection.read("<html>Something else altogether</html>").isEmpty())
    }

    /** Discs from other countries, as bluray-disc.de lists them. */
    @Test fun importsAndEditionsAfterTheDisc() {
        val both = setOf(Disc.UHD, Disc.BLURAY)
        assertEquals(BoxName("Dune", 2021, both, "ES Import", true), DiscCollection.parse("Dune (2021) 4K (4K UHD + Blu-ray) (ES Import)"))
        assertEquals(BoxName("Jurassic Park", null, both, "Edición Especial 30º Aniversario, ES Import", true), DiscCollection.parse("Jurassic Park 4K - Edición Especial 30º Aniversario (4K UHD + Blu-ray) (ES Import)"))
        assertEquals(BoxName("Jurassic Park: Trilogy", null, setOf(Disc.UHD), "Limited Edition Steelbook, UK Import", true), DiscCollection.parse("Jurassic Park: Trilogy 4K - Limited Edition Steelbook (4K UHD) (UK Import)"))
    }

    /** TMDB keeps seven films of Jurassic Park; a trilogy has the first three. */
    @Test fun aTrilogyHasThreeFilms() = runBlocking {
        val store = FilmStore(com.cehome.app.testApp())
        boxes["Jurassic Park"] = listOf(Triple(328, "Jurassic Park Collection", 0)); german[328] = "Jurassic Park Filmreihe"
        saga = """{"id":328,"name":"Jurassic Park Collection","poster_path":"/c.jpg","parts":[""" + listOf("Jurassic World" to 2015, "Jurassic Park" to 1993, "The Lost World: Jurassic Park" to 1997, "Jurassic Park III" to 2001, "Jurassic World Rebirth" to 2025)
            .joinToString(",") { (t, y) -> """{"id":$y,"title":"$t","original_title":"$t","original_language":"en","release_date":"$y-06-01"}""" } + "]}"
        shelf = emptyList()
        for (name in listOf("Jurassic Park: Trilogy", "Jurassic Park Trilogía", "Jurassic Park - Trilogie")) {
            val guess = box(BoxName(name, discs = setOf(Disc.BLURAY)))
            assertEquals(name, "collection/328", guess.first())
            val film = store.film(BoxFinder({ store.films.value }, Tmdb(keys, server.url("/3/")), emptyList()).keep(guess.options.first(), guess.box, name, store))!!
            assertEquals("Jurassic Park Trilogy", film.title)
            assertEquals(listOf(1993, 1997, 2001), film.parts.map { it.year })
            assertEquals(1993, film.year)
        }
    }

    /** The three Guardians came in as the first film: the box only says how many it has in its edition (César, 2026-12-31). */
    @Test fun aBoxThatSaysItsFilmsInTheEdition() = runBlocking {
        val store = FilmStore(com.cehome.app.testApp())
        movies["Guardians of the Galaxy"] = listOf(Triple(118340, "Guardians of the Galaxy", 2014))
        boxes["Guardians of the Galaxy"] = listOf(Triple(328, "Guardians of the Galaxy Collection", 0))
        saga = """{"id":328,"name":"Guardians of the Galaxy Collection","parts":[""" + listOf("Guardians of the Galaxy Vol. 3" to 2023, "Guardians of the Galaxy" to 2014, "Guardians of the Galaxy Vol. 2" to 2017)
            .joinToString(",") { (t, y) -> """{"id":$y,"title":"$t","original_title":"$t","original_language":"en","release_date":"$y-06-01"}""" } + "]}"
        shelf = listOf(Film("g", "Guardians of the Galaxy", 2014, source = "movie/118340", code = "4013575729098"))
        for (edition in listOf("3-Movie Collection", "3-Filme Set, Neuauflage", "3 Filme", "Trilogie")) {
            val guess = box(DiscCollection.parse("Guardians of the Galaxy 4K ($edition) (3 4K UHD + 3 Blu-ray)"))
            assertEquals(edition, "collection/328", guess.first())
            val film = store.film(BoxFinder({ store.films.value }, Tmdb(keys, server.url("/3/")), emptyList()).keep(guess.options.first(), guess.box, edition, store))!!
            assertEquals("Guardians of the Galaxy Trilogy", film.title)
            assertEquals(listOf(2014, 2017, 2023), film.parts.map { it.year })
            assertEquals(edition, film.edition)
        }
        // An edition with "collection" in it is still one film.
        assertEquals("movie/118340", box(DiscCollection.parse("Guardians of the Galaxy (Marvel Collection) (Blu-ray)")).first())
        assertEquals(listOf(4, 5, 10, null, null), listOf("X 4-Movie Collection", "X (5 Filme)", "X 10 Filme Set", "2 Fast 2 Furious", "The Film Collection").map(BoxTitle::howMany))
    }

    /** What iMusic calls César's British boxes (2026-12-24). */
    @Test fun theBritishBoxes() {
        assertEquals(BoxName("Demon Slayer - Kimetsu no Yaiba - The Movie - Mugen Train", discs = setOf(Disc.BLURAY)), WorldShop.parse("Anime · Demon Slayer - Kimetsu no Yaiba - The Movie - Mugen Train (Blu-ray) (2022)"))
        assertEquals(BoxName("Jurassic Park Trilogy", discs = setOf(Disc.UHD), edition = "Steelbook Edition"), WorldShop.parse("Jurassic Park Trilogy (4K Ultra HD) [Steelbook Edition] (2025)"))
        assertEquals(setOf(Disc.UHD, Disc.BLURAY), WorldShop.parse("Interstellar (4K-UHD+Blu-ray) (Blu-ray) (2018)")!!.discs)
        assertEquals(1, WorldShop.read("<html><title>Her &amp; Him (Blu-ray) (2014)</title>").size)

        movies["Demon Slayer - Kimetsu no Yaiba - The Movie - Mugen Train"] = listOf(Triple(635302, "Demon Slayer -Kimetsu no Yaiba- The Movie: Mugen Train", 2020))
        series["Demon Slayer: Kimetsu no Yaiba"] = listOf(Triple(85937, "Demon Slayer: Kimetsu no Yaiba", 2019)); series["Demon Slayer Yaiba"] = series.getValue("Demon Slayer: Kimetsu no Yaiba")
        // A horror film of 2003, whose whole title is in the name of every one of them: it was what César got.
        // And, as TMDB really has them, a play and a compilation of nearly every season (César's log, 2026-12-24).
        movies["Demon Slayer: Kimetsu no Yaiba: Entertainment District Arc"] = listOf(Triple(1, "Demon Slayer: Kimetsu no Yaiba Entertainment District Infiltration Arc", 2021), Triple(2, "Demon Slayer: Kimetsu no Yaiba - Entertainment District Decisive Battle Arc", 2022))
        movies["Demon Slayer - Kimetsu No Yaiba Part 1"] = listOf(Triple(3, "Demon Slayer: Kimetsu no Yaiba ON STAGE", 2020))
        movies["Demon Slayer: Kimetsu no Yaiba: Unwavering Resolve Arc"] = listOf(Triple(4, "Demon Slayer: Kimetsu no Yaiba ON STAGE Unwavering Resolve Arc", 2020), Triple(5, "Demon Slayer: Kimetsu no Yaiba -To the Unwavering Resolve-", 2020))
        movies["Demon Slayer"] = listOf(Triple(43340, "Demon Slayer", 2003)); series["Demon Slayer"] = series.getValue("Demon Slayer Yaiba")
        shelf = emptyList()
        fun ask(title: String) = box(WorldShop.parse(title)!!)
        assertEquals("movie/635302", ask("Anime · Demon Slayer - Kimetsu no Yaiba - The Movie - Mugen Train (Blu-ray) (2022)").first())
        ask("Demon Slayer: Kimetsu No Yaiba · Demon Slayer: Kimetsu No Yaiba: Entertainment District Arc (Blu-ray) (2024)").let { assertEquals("tv/85937/3", it.first()); assertEquals("Demon Slayer: Kimetsu no Yaiba: Entertainment District Arc", it.options.first().title) }
        ask("Demon Slayer Yaiba Part 1 · Demon Slayer - Kimetsu No Yaiba Part 1 (Blu-ray) (2021)").let { assertEquals("tv/85937", it.first()); assertEquals("Part 1", it.box!!.edition) }
        for ((name, season) in listOf("Entertainment District Arc" to 3, "Unwavering Resolve Arc" to 1)) assertEquals("tv/85937/$season", ask("Demon Slayer: Kimetsu No Yaiba · Demon Slayer: Kimetsu No Yaiba: $name (Blu-ray) (2025)").first())
        // The film itself is still found when it is that one.
        assertEquals("movie/43340", box(BoxName("Demon Slayer", 2003)).first())
        // A film in two parts is a film, even if there is a series of the same name.
        movies["Harry Potter and the Deathly Hallows: Part 2"] = listOf(Triple(12445, "Harry Potter and the Deathly Hallows: Part 2", 2011)); series["Harry Potter"] = listOf(Triple(9, "Harry Potter", 2027))
        assertEquals("movie/12445", box(BoxName("Harry Potter and the Deathly Hallows: Part 2")).first())
        ask("Anime · Demon Slayer Yaiba Part 2 (Blu-ray) (2021)").let { assertEquals("tv/85937", it.first()); assertEquals("Part 2", it.box!!.edition) }
    }

    /** César's "Belle" came out as a Blu-ray, and after three films called nearly the same (his log, 2027-01-01). */
    @Test fun theKindOfDiscIsNotPartOfTheTitle() {
        assertEquals(BoxName("Belle", discs = setOf(Disc.UHD)), WorldShop.parse("Belle 4k Standard Edition Uhd · Belle 4K (Blu-ray) (2024)"))
        assertEquals(setOf(Disc.UHD, Disc.BLURAY), WorldShop.parse("Belle 4K (4K-UHD+Blu-ray) (2024)")!!.discs)
        movies["Belle"] = listOf(Triple(1, "La Belle", 2000), Triple(2, "My Belle", 2018), Triple(3, "Belle's", 2019), Triple(776305, "Belle", 2021), Triple(5, "Belle", 2013))
        shelf = emptyList()
        assertEquals(listOf("movie/776305", "movie/5"), box(WorldShop.parse("Belle 4k Standard Edition Uhd · Belle 4K (Blu-ray) (2024)")!!).options.take(2).map { it.found?.source })
    }

    @Test fun nearlyTheSameIsNotTheSame() {
        listOf("Kirk Douglas" to "Douglas Rain frank Miller 2001 Odyssee Weltraum", "The Arrival" to "Arrival", "Below Her Mouth" to "Her", "Blade Runner 2049" to "Blade Runner", "Dune: Part Two" to "Dune", "Jurassic World Rebirth" to "Jurassic World", "Matrix Reloaded" to "Matrix")
            .forEach { (title, name) -> assertNull(title, BoxTitle.fits(title, name)) }
        assertTrue(BoxTitle.fits("Back to the Future", "Back to the Future")!! > BoxTitle.fits("Back to the Future Part II", "Back to the Future")!!)
    }

    @Test fun theLibrariesSayTheOriginalTitleToo() {
        val xml = """<record><datafield tag="024" ind1="3"><subfield code="a">5051890327901</subfield></datafield><datafield tag="130" ind1="0"><subfield code="a">A clockwork orange</subfield></datafield>
            <datafield tag="245" ind1="1"><subfield code="a">Stanley Kubricks Uhrwerk Orange</subfield><subfield code="c">starring</subfield></datafield><datafield tag="246" ind1="1"><subfield code="a">Uhrwerk Orange</subfield></datafield>
            <datafield tag="300" ind1=" "><subfield code="a">2 Blu-Ray-Discs (136 Min.)</subfield></datafield><datafield tag="500" ind1=" "><subfield code="a">Spielfilm. - Großbritannien. 1971</subfield></datafield></record>"""
        assertEquals(listOf("A clockwork orange", "Uhrwerk Orange", "Stanley Kubricks Uhrwerk Orange"), Libraries.read(xml).map { it.title })
        assertEquals(1971, Libraries.read(xml).first().year)
        assertEquals(setOf(Disc.BLURAY), Libraries.read(xml).first().discs)
        assertTrue(Libraries.read("<zs:numberOfRecords>0</zs:numberOfRecords>").isEmpty())
    }

    @Test fun actorsAreNotTheFilm() {
        // "2001" used to come out as five films about Kirk Douglas.
        movies["Douglas Rain"] = listOf(Triple(1, "Kirk Douglas", 2009), Triple(2, "Douglas", 1970)); movies["Douglas"] = movies.getValue("Douglas Rain")
        movies["2001 Odyssee Weltraum"] = listOf(Triple(62, "2001: A Space Odyssey", 1968)); german[62] = "2001: Odyssee im Weltraum"
        assertEquals(listOf("movie/62"), code("Douglas Rain,frank Miller,k...-2001: Odyssee Weltraum (us Import) Uhd_blu").options.map { it.found?.source })
        movies["2001 - Odyssee im Weltraum"] = movies.getValue("2001 Odyssee Weltraum")
        assertEquals("movie/62", box(DiscCollection.parse("2001 - Odyssee im Weltraum 4K (4K UHD + Blu-ray + Bonus Blu-ray + Digital Copy)")).first())
    }

    @Test fun theYearChoosesBetweenFilmsOfTheSameName() {
        movies["Arrival"] = listOf(Triple(1, "The Arrival", 1996), Triple(2, "Arrival", 2005), Triple(3, "Arrival", 2016))
        box(BoxName("Arrival", 2016, setOf(Disc.UHD), exact = true)).let { assertEquals(listOf("movie/3", "movie/2"), it.options.map { o -> o.found?.source }) }
    }

    @Test fun aTrilogyAndASeason() {
        boxes["Zurück in die Zukunft"] = listOf(Triple(264, "Back to the Future Collection", 0)); german[264] = "Zurück in die Zukunft Filmreihe"
        assertEquals("collection/264", box(DiscCollection.parse("Zurück in die Zukunft - Trilogie 4K (3 4K UHD + 3 Blu-ray)")).first())
        series["Demon Slayer"] = listOf(Triple(85937, "Demon Slayer", 2019))
        shelf = shelf + Film("d", "Demon Slayer: Entertainment District Arc", 2021, source = "tv/85937/3")
        assertEquals("d", box(BoxName("Demon Slayer - Staffel 3")).first())
        assertEquals("tv/85937/1", box(BoxName("Demon Slayer - Staffel 1")).first())
    }

    @Test fun oneTapPutsItOnTheShelf() = runBlocking {
        val store = FilmStore(com.cehome.app.testApp())
        val tmdb = Tmdb(keys, server.url("/3/"))
        val steel = BoxName("Blade Runner 2049", null, setOf(Disc.UHD, Disc.BLURAY), "Limited Steelbook Edition", true)
        shelf.forEach(store::save)
        val asked = BoxFinder({ store.films.value }, tmdb, listOf(object : BoxSource { override val name = "test"; override suspend fun names(code: String, waiting: (Int) -> Unit) = listOf(steel, steel.copy(edition = null)) }))
        val guess = asked.byCode("4030521748460")
        assertEquals(listOf(null, "Limited Steelbook Edition"), guess.editions.map { it.edition })
        assertEquals("b2", asked.keep(guess.options.first(), guess.editions[1], "4030521748460", store))
        store.film("b2")!!.let { assertEquals("4030521748460", it.code); assertEquals("Limited Steelbook Edition", it.edition); assertEquals(setOf(Disc.UHD, Disc.BLURAY), it.discs); assertEquals("Blade Runner 2049", it.title) }
        // One he does not have, as a wish.
        details = """{"id":872585,"title":"Oppenheimer","original_title":"Oppenheimer","original_language":"en","release_date":"2023-07-19","runtime":181,"poster_path":"/o.jpg"}"""
        val id = asked.keep(BoxOption(found = Found("movie/872585", "Oppenheimer")), BoxName("Oppenheimer", 2023, setOf(Disc.UHD)), "1", store, wanted = true)
        store.film(id)!!.let { assertEquals(listOf("Oppenheimer", 2023, "/o.jpg", setOf(Disc.UHD), "1", true), listOf(it.title, it.year, it.poster, it.discs, it.code, it.wanted)) }
    }

    @Test fun oneSourceThatFailsLeavesTheOthers() {
        val down = object : BoxSource { override val name = "down"; override suspend fun names(code: String, waiting: (Int) -> Unit): List<BoxName> = throw java.io.IOException("no") }
        val good = object : BoxSource { override val name = "good"; override suspend fun names(code: String, waiting: (Int) -> Unit) = listOf(BoxName("Interstellar")) }
        fun ask(vararg s: BoxSource) = runBlocking { BoxFinder({ shelf }, Tmdb(keys, server.url("/3/")), s.toList()).byCode("1") }
        assertEquals("i", ask(down, good).first())
        assertTrue(ask(down, down).options.isEmpty())
    }

    @Test fun nobodyKnowsIt() {
        assertEquals(BoxGuess(null, emptyList()), code(null))
        code("Something nobody made (DVD)").let { assertEquals("Something nobody made (DVD)", it.box!!.title); assertTrue(it.options.isEmpty()) }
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

    /** The photo of César's Spanish box: "TRILOGÍA" was all that could be read, and five unknown films came out. */
    @Test fun aWordAloneIsNoFilm() {
        movies["Trilogía"] = listOf(Triple(1, "Diasporadical Trilogìa", 2016), Triple(2, "Trilogía Muda", 2019))
        assertTrue(runBlocking { finder.byWords(listOf("TRILOGÍA", "4K")) }.options.isEmpty())
        boxes["Jurassic Park"] = listOf(Triple(328, "Jurassic Park Collection", 0))
        assertEquals("collection/328", runBlocking { finder.byWords(listOf("JURASSIC PARK", "TRILOGÍA", "4K ULTRA HD")) }.first())
    }

    @Test fun theWordsOfACover() {
        assertEquals("b2", runBlocking { finder.byWords(listOf("BLADE RUNNER", "2049", "RYAN GOSLING", "HARRISON FORD")) }.first())
        assertEquals("b", runBlocking { finder.byWords(listOf("BLADE RUNNER", "THE FINAL CUT")) }.first())
        movies["OPPENHEIMER"] = listOf(Triple(872585, "Oppenheimer", 2023))
        assertEquals("movie/872585", runBlocking { finder.byWords(listOf("OPPENHEIMER", "A FILM BY CHRISTOPHER NOLAN", "4K ULTRA HD")) }.first())
        assertTrue(runBlocking { finder.byWords(listOf("4K", "16")) }.options.isEmpty())
    }
}
