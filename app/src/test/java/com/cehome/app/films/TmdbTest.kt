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
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

/** Covers and data from a TMDB of our own, that answers as the real one does. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestApp::class)
class TmdbTest {
    private class Memory(var key: String? = null) : KeyBox {
        override fun load() = key
        override fun save(key: String) { this.key = key }
        override fun clear() { key = null }
    }

    private val app = testApp()
    private val before = Locale.getDefault()
    private val asked = CopyOnWriteArrayList<RecordedRequest>()
    private val answers = HashMap<String, String>()
    private var down = false
    private val server = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                asked += request
                val url = request.requestUrl!!
                if (url.queryParameter("api_key") != SHORT && request.getHeader("Authorization") != "Bearer $LONG") return MockResponse().setResponseCode(401).setBody("{}")
                if (down) return MockResponse().setResponseCode(503)
                val path = url.encodedPath.removePrefix("/3/")
                val name = url.queryParameter("query")?.let { "$path?$it" } ?: "$path ${url.queryParameter("language")}"
                return answers[name]?.let { MockResponse().setBody(it) } ?: if (path == "configuration") MockResponse().setBody("{}") else if (path.startsWith("search/")) MockResponse().setBody("""{"results":[]}""") else MockResponse().setResponseCode(404)
            }
        }
    }
    private val keys = Memory(SHORT)
    private val tmdb by lazy { Tmdb(keys, server.url("/3/")) }

    @Before fun start() = Locale.setDefault(Locale.forLanguageTag("es-ES"))
    @After fun stop() { Locale.setDefault(before); server.shutdown() }

    private fun movie(id: Int, title: String, date: String, extra: String = "") = """{"id":$id,"title":"$title","original_title":"$title","original_language":"en","release_date":"$date","poster_path":"/$id.jpg"$extra}"""

    @Test fun theKeyIsTriedBeforeItIsKept() {
        keys.key = null
        assertFalse(tmdb.connected.value)
        assertTrue(runCatching { runBlocking { tmdb.connect("b".repeat(32)) } }.exceptionOrNull() is BadKeyException)
        val calls = asked.size
        // A paragraph pasted by mistake goes nowhere.
        assertTrue(runCatching { runBlocking { tmdb.connect("my password is this one, do not tell anybody") } }.exceptionOrNull() is BadKeyException)
        assertEquals(calls, asked.size)
        assertNull(keys.key)
        runBlocking { tmdb.connect("  $LONG\n") }
        assertEquals(LONG, keys.key)
        assertTrue(tmdb.connected.value)
        assertNull(asked.last().requestUrl!!.queryParameter("api_key"))
        tmdb.forget()
        assertNull(keys.key)
        assertFalse(tmdb.connected.value)
    }

    @Test fun aFilmComesInEnglishWithItsStoryInTheLanguageOfThePhone() = runBlocking {
        answers["movie/157336 en-US"] = movie(157336, "Interstellar", "2014-11-05", ""","runtime":169,"overview":"Explorers."""")
        answers["movie/157336 es-ES"] = movie(157336, "Interstellar", "2014-11-05", ""","runtime":169,"overview":"Exploradores."""")
        val film = tmdb.details("movie/157336")
        assertEquals(listOf("Interstellar", 2014, 169, "Exploradores.", "/157336.jpg", "movie/157336"), listOf(film.title, film.year, film.minutes, film.about, film.poster, film.source))
        // Nothing in Spanish: better in English than nothing.
        answers["movie/157336 es-ES"] = movie(157336, "Interstellar", "2014-11-05", ""","overview":""""")
        assertEquals("Explorers.", tmdb.details("movie/157336").about)
    }

    @Test fun aSpanishFilmKeepsItsOwnTitle() = runBlocking {
        answers["search/movie?laberinto"] = """{"results":[{"id":1417,"title":"Pan's Labyrinth","original_title":"El laberinto del fauno","original_language":"es","release_date":"2006-10-10"},
            {"id":372058,"title":"Your Name.","original_title":"君の名は。","original_language":"ja","release_date":""}]}"""
        assertEquals(listOf("El laberinto del fauno" to 2006, "Your Name." to null), tmdb.search(Kind.FILM, "laberinto").map { it.title to it.year })
    }

    @Test fun seasonsAndBoxes() = runBlocking {
        val show = """{"id":85937,"name":"Demon Slayer","original_name":"鬼滅の刃","original_language":"ja","seasons":[{"season_number":0,"name":"Specials"},{"season_number":3,"name":"Entertainment District Arc","air_date":"2021-12-05","poster_path":"/s3.jpg"}]}"""
        answers["tv/85937 en-US"] = show
        answers["tv/85937/season/3 en-US"] = """{"name":"Entertainment District Arc","air_date":"2021-12-05","poster_path":"/s3.jpg","overview":"Night."}"""
        answers["tv/85937/season/3 es-ES"] = """{"name":"Barrio del placer","overview":""}"""
        assertEquals(listOf(Found("tv/85937/3", "Entertainment District Arc", 2021, "/s3.jpg")), tmdb.seasons("tv/85937"))
        assertEquals("Demon Slayer: Entertainment District Arc", tmdb.details("tv/85937/3").title)

        answers["collection/119 en-US"] = """{"id":119,"name":"The Lord of the Rings Collection","poster_path":"/c.jpg","parts":[${movie(122, "The Return of the King", "2003-12-17")},${movie(120, "The Fellowship of the Ring", "2001-12-18")},${movie(9, "Not made yet", "")}]}"""
        answers["collection/119 es-ES"] = answers.getValue("collection/119 en-US")
        assertEquals(listOf("The Fellowship of the Ring" to 2001, "The Return of the King" to 2003), tmdb.details("collection/119").parts.map { it.title to it.year })
    }

    @Test fun aMissingCoverIsOnlyFilledWithTheRightFilm() = runBlocking {
        answers["search/movie?Matrix"] = """{"results":[${movie(1, "The Matrix Resurrections", "2021-12-16")},${movie(603, "The Matrix", "1999-03-31")}]}"""
        answers["movie/603 en-US"] = movie(603, "The Matrix", "1999-03-31", ""","runtime":136""")
        answers["movie/603 es-ES"] = answers.getValue("movie/603 en-US")
        val mine = Film("m", "Matrix", 1999, discs = setOf(Disc.UHD), stars = 9, code = "4006381333931")
        val full = tmdb.complete(mine)!!
        assertEquals(mine.copy(minutes = 136, poster = "/603.jpg", source = "movie/603", info = FilmInfo(anime = false)), full)
        answers["search/movie?Dune"] = """{"results":[${movie(841, "Dune", "1984-12-14")}]}"""
        assertNull(tmdb.complete(Film(title = "Dune", year = 2021)))
        assertNull(tmdb.complete(Film(title = "Nobody knows it")))
    }

    @Test fun theFilmsOfABoxGetTheirOwnCovers() = runBlocking {
        answers["collection/328 en-US"] = """{"name":"Jurassic Park Collection","poster_path":"/c.jpg","parts":[${movie(329, "Jurassic Park", "1993-06-11")},${movie(330, "The Lost World: Jurassic Park", "1997-05-23")},${movie(135397, "Jurassic World", "2015-06-06")}]}"""
        answers["collection/328 es-ES"] = answers.getValue("collection/328 en-US")
        val box = tmdb.complete(Film("j", "Jurassic Park Trilogy", source = "collection/328", parts = listOf(FilmPart("Jurassic Park", 1993, stars = 10), FilmPart("The Lost World", 1997))))!!
        assertEquals("Jurassic Park Trilogy", box.title)
        assertEquals(listOf("/329.jpg", "/330.jpg"), box.parts.map { it.poster })
        assertEquals(10, box.parts.first().stars)
    }

    private fun people(director: String, vararg cast: String) = ""","runtime":120,"genres":[{"name":"Drama"}],"credits":{"cast":[${cast.joinToString(",") { """{"name":"$it"}""" }}],"crew":[{"name":"Somebody","job":"Producer"},{"name":"$director","job":"Director"}]}"""

    @Test fun whoMadeIt() = runBlocking {
        answers["movie/1 en-US"] = movie(1, "Interstellar", "2014-11-05", people("Christopher Nolan", *(1..12).map { "Actor $it" }.toTypedArray()))
        answers["movie/1 es-ES"] = movie(1, "Interstellar", "2014-11-05", ""","genres":[{"name":"Ciencia ficción"},{"name":"Aventura"}]""")
        val film = tmdb.details("movie/1")
        assertEquals(FilmInfo(listOf("Christopher Nolan"), (1..8).map { "Actor $it" }, listOf("Ciencia ficción", "Aventura"), anime = false), film.info)
        assertTrue(Films.matches(film, "nolan")); assertTrue(Films.matches(film, "actor 3")); assertFalse(Films.matches(film, "spielberg"))
        assertEquals(film, Films.fromJson(Films.toJson(listOf(film))).single())
        // Of a series, who created it.
        answers["tv/5 en-US"] = """{"name":"A series","original_language":"ja","created_by":[{"name":"Her Creator"}],"genres":[{"id":16,"name":"Animation"}]}"""
        answers["tv/5/season/2 en-US"] = """{"name":"Season 2","air_date":"2020-01-01","episodes":[{"id":1},{"id":2}],"credits":{"cast":[{"name":"A Voice"}],"crew":[{"name":"One of many","job":"Director"}]}}"""
        answers["tv/5/season/2 es-ES"] = """{"name":"Temporada 2"}"""
        assertEquals(FilmInfo(listOf("Her Creator"), listOf("A Voice"), listOf("Animation"), anime = true, series = "A series", episodes = 2), tmdb.details("tv/5/2").info)
        answers["tv/5 es-ES"] = """{"name":"Una serie"}"""
        assertNull(tmdb.details("tv/5").info!!.episodes)
        // One of the shelf from before the episodes were counted: asked for once more, and only once.
        app.films.save(Film("old", "A series: Season 2", source = "tv/5/2", poster = "/x.jpg", info = FilmInfo(anime = true, series = "A series")))
        FilmFinder(app.films, tmdb, CoroutineScope(Dispatchers.Default)).start(quietly = true)!!.join()
        val old = app.films.film("old")!!
        assertEquals(2, old.episodes)
        assertEquals(old, Films.fromJson(Films.toJson(listOf(old))).single())
        // Only a piece of the season: nobody knows how many it has.
        assertNull(old.copy(edition = "Part 1").episodes)
        assertNull(FilmFinder(app.films, tmdb, CoroutineScope(Dispatchers.Default)).start(quietly = true))
    }

    @Test fun aBoxSaysWhoMadeEachFilm() = runBlocking {
        answers["collection/7 en-US"] = """{"name":"Saga Collection","parts":[${movie(71, "One", "1993-06-11")},${movie(72, "Two", "1997-05-23")}]}"""; answers["collection/7 es-ES"] = answers.getValue("collection/7 en-US")
        answers["movie/71 en-US"] = movie(71, "One", "1993-06-11", people("Spielberg", "Sam", "Laura")); answers["movie/72 en-US"] = movie(72, "Two", "1997-05-23", people("Johnston", "Jeff", "Sam"))
        answers["movie/71 es-ES"] = answers.getValue("movie/71 en-US"); answers["movie/72 es-ES"] = answers.getValue("movie/72 en-US")
        // One of the shelf from before, whose films did not say where TMDB keeps them.
        app.films.save(Film("s", "Saga", source = "collection/7", poster = "/x.jpg", parts = listOf(FilmPart("One", 1993, stars = 9), FilmPart("Two", 1997))))
        FilmFinder(app.films, tmdb, CoroutineScope(Dispatchers.Default)).start(quietly = true)!!.join()
        val box = app.films.film("s")!!
        assertEquals(listOf(listOf("Spielberg"), listOf("Johnston")), box.parts.map { it.directors })
        assertEquals(listOf(9, null), box.parts.map { it.stars })
        assertEquals(120, box.parts.first().minutes)
        // Who is in both goes first.
        assertEquals(FilmInfo(listOf("Spielberg", "Johnston"), listOf("Sam", "Laura", "Jeff"), listOf("Drama"), anime = false), box.info)
        // Asked for once.
        val calls = asked.size
        assertNull(FilmFinder(app.films, tmdb, CoroutineScope(Dispatchers.Default)).start(quietly = true))
        assertEquals(calls, asked.size)
    }

    @Test fun theBoxOfASagaIsOfferedWithItsFilms() = runBlocking {
        answers["search/collection?Jurassic Park"] = """{"results":[{"id":328,"name":"Jurassic Park Collection"},{"id":9,"name":"Making Jurassic Park Collection"}]}"""
        answers["search/movie?Jurassic Park"] = """{"results":[${movie(329, "Jurassic Park", "1993-06-11")}]}"""
        assertEquals(listOf("collection/328", "movie/329"), tmdb.searchFilms("Jurassic Park").map { it.source })
        assertEquals(listOf("collection/328", "movie/329"), tmdb.searchFilms("Jurassic Park Trilogía").map { it.source })
    }

    @Test fun theCoversOfASeasonAndOfItsSeries() = runBlocking {
        fun posters(vararg all: Pair<String, Double>) = """{"posters":[${all.joinToString(",") { (p, v) -> """{"file_path":"$p","vote_average":$v}""" }}]}"""
        answers["tv/85937/season/1/images null"] = posters("/dark.jpg" to 5.8, "/yellow.jpg" to 5.2); answers["tv/85937/images null"] = posters("/series.jpg" to 5.0, "/dark.jpg" to 5.8)
        assertEquals(listOf("/dark.jpg", "/yellow.jpg", "/series.jpg"), tmdb.covers("tv/85937"))
        // A season without covers of its own still has those of the series.
        assertEquals(listOf("/dark.jpg", "/series.jpg"), tmdb.covers("tv/85937/4"))
        answers["movie/1/images null"] = posters("/a.jpg" to 1.0)
        assertEquals(listOf("/a.jpg"), tmdb.covers("movie/1"))
        assertTrue(tmdb.covers("movie/2").isEmpty())
    }

    @Test fun aTrilogyWrittenByHand() = runBlocking {
        answers["search/collection?Jurassic Park"] = """{"results":[{"id":328,"name":"Jurassic Park Collection","original_name":"Jurassic Park Collection","original_language":"en"}]}"""
        answers["collection/328 en-US"] = """{"name":"Jurassic Park Collection","poster_path":"/c.jpg","parts":[${listOf(1993, 1997, 2001, 2015).joinToString(",") { movie(it, "Film $it", "$it-06-01") }}]}"""
        answers["collection/328 es-ES"] = answers.getValue("collection/328 en-US")
        for (title in listOf("Trilogía Jurassic Park", "Jurassic Park Trilogy", "Jurassic Park - Trilogía")) {
            val box = tmdb.complete(Film(title = title, code = "8414533147897"))!!
            assertEquals(listOf(title, "/c.jpg", "8414533147897"), listOf(box.title, box.poster, box.code))
            assertEquals(listOf(1993, 1997, 2001), box.parts.map { it.year })
        }
    }

    @Test fun allTheMissingCoversOneAfterAnother() = runBlocking {
        val finder = FilmFinder(app.films, tmdb, CoroutineScope(Dispatchers.Default))
        answers["search/movie?Arrival"] = """{"results":[${movie(329865, "Arrival", "2016-11-10")}]}"""
        answers["movie/329865 en-US"] = movie(329865, "Arrival", "2016-11-10"); answers["movie/329865 es-ES"] = answers.getValue("movie/329865 en-US")
        app.films.save(Film("a", "Arrival", 2016)); app.films.save(Film("g", "Gone", source = "movie/404")); app.films.save(Film("h", "Has one", poster = "/h.jpg"))
        finder.start()!!.join()
        assertNull(finder.progress.value)
        assertEquals(listOf("/329865.jpg", null, "/h.jpg"), app.films.films.value.map { it.poster })
        // TMDB is down: it says so and goes on another time.
        down = true
        finder.start()!!.join()
        assertTrue(finder.progress.value!!.failed)
        down = false
        finder.start()!!.join()
        assertNull(finder.progress.value)
        tmdb.forget()
        assertNull(finder.start()?.takeIf { it.isActive })
    }

    private companion object {
        const val SHORT = "0123456789abcdef0123456789abcdef"
        const val LONG = "header.payload-payload_payload.signature"
    }
}
