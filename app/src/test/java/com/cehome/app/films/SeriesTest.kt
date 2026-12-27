package com.cehome.app.films

import com.cehome.app.TestApp
import com.cehome.app.testApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Series with their films, anime, and what the shelf shows of them; the boxes are like César's Demon Slayer. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestApp::class)
class SeriesTest {
    private val yaiba = "Demon Slayer: Kimetsu no Yaiba"
    private fun season(id: String, title: String, year: Int, source: String, edition: String? = null, stars: Int? = null) =
        Film(id, title, year, source = source, edition = edition, stars = stars, discs = setOf(Disc.BLURAY), info = FilmInfo(anime = true, series = yaiba))
    private val train = Film("train", "Demon Slayer -Kimetsu no Yaiba- The Movie: Mugen Train", 2020, source = "movie/635302", discs = setOf(Disc.BLURAY), info = FilmInfo(anime = true), stars = 10)
    private val castle = Film("castle", "Demon Slayer: Kimetsu no Yaiba Infinity Castle", 2025, source = "movie/1311031", wanted = true, info = FilmInfo(anime = true))
    private val dune = Film("dune", "Dune: Part Two", 2024, source = "movie/693134", discs = setOf(Disc.UHD, Disc.BLURAY), info = FilmInfo(anime = false))
    private val belle = Film("belle", "Belle", 2021, source = "movie/776305", discs = setOf(Disc.UHD), info = FilmInfo(anime = true))
    private val shelf = listOf(
        castle, season("smiths", "$yaiba: Swordsmith Village Arc", 2023, "tv/85937/4"), season("two", yaiba, 2019, "tv/85937", "Part 2", 8), train, dune, belle,
        season("one", yaiba, 2019, "tv/85937", "Part 1"),
    )
    private fun shown(view: ShelfView, films: List<Film> = shelf) = Films.shelf(films, view).map { it.id }

    @Test fun aSeriesHasItsSeasonsAndFilmsInOrder() {
        val one = Series.of(shelf).single()
        assertEquals("Demon Slayer", one.name)
        assertEquals(listOf("one", "two", "train", "smiths", "castle"), one.films.map { it.id })
        assertEquals(listOf("Part 1", "Part 2", "The Movie: Mugen Train", "Swordsmith Village Arc", "Infinity Castle"), one.films.map(one::nameOf))
        assertEquals(listOf("castle"), one.wanted.map { it.id })
        // The films of before, that do not know yet which series they are of.
        assertEquals(yaiba, Series.of(shelf.map { it.copy(info = null) }).single().title)
        assertEquals(yaiba, Series.of(listOf(shelf[1].copy(info = null))).single().title)
    }

    @Test fun whatCesarSaysGoesFirst() {
        assertFalse(Series.of(shelf.map { if (it.id == "train") it.copy(series = Series.NONE) else it }).single().films.any { it.id == "train" })
        assertTrue(Series.of(shelf.map { if (it.id == "dune") it.copy(series = "tv/85937") else it }).single().films.any { it.id == "dune" })
        assertFalse(belle.copy(anime = false).isAnime)
        assertTrue(dune.copy(anime = true).isAnime)
        // Its series is not on the shelf any more: the film is still there, on its own.
        assertEquals(listOf("train"), shown(ShelfView(), listOf(train.copy(series = "tv/85937"))))
    }

    @Test fun aNameOfOneWordIsNotEnough() {
        val series = Film("s", "Dune", 2000, source = "tv/1", info = FilmInfo(anime = false, series = "Dune"))
        assertEquals(listOf("s"), Series.of(listOf(series, dune)).single().films.map { it.id })
        val naruto = Film("n", "Naruto", 2002, source = "tv/2", info = FilmInfo(anime = true, series = "Naruto"))
        assertEquals(2, Series.of(listOf(naruto, Film("m", "Naruto the Movie", 2004, source = "movie/3", info = FilmInfo(anime = true)))).single().films.size)
        // Two of the same family keep their whole name.
        val trek = listOf("Star Trek: Picard", "Star Trek: Discovery").mapIndexed { i, t -> Film("$i", t, source = "tv/1$i", info = FilmInfo(series = t)) }
        assertEquals(listOf("Star Trek: Picard", "Star Trek: Discovery"), Series.of(trek).map { it.name })
    }

    @Test fun theShelfShowsASeriesOnce() {
        assertEquals(listOf("belle", "tv/85937", "dune"), shown(ShelfView()))
        assertEquals(4, Films.shelf(shelf, ShelfView())[1].films.size)
        assertEquals(9, Films.shelf(shelf, ShelfView())[1].rating)
        assertEquals(listOf("belle", "train", "dune"), shown(ShelfView(FilmFilter.FILMS)))
        assertEquals(listOf("tv/85937"), shown(ShelfView(FilmFilter.SERIES)))
        assertEquals(listOf("belle", "tv/85937"), shown(ShelfView(FilmFilter.ANIME)))
        assertEquals(listOf("castle"), shown(ShelfView(FilmFilter.WANTED)))
        assertEquals(listOf("belle"), shown(ShelfView(FilmFilter.ANIME, FilmFormat.UHD)))
        // A series with a single box is that box.
        assertEquals(listOf("one"), shown(ShelfView(FilmFilter.SERIES), shelf.takeLast(1)))
    }

    @Test fun lookingForOneOfItsBoxes() {
        assertEquals(listOf("train"), shown(ShelfView(query = "mugen")))
        assertEquals(listOf("tv/85937"), shown(ShelfView(query = "demon slayer")))
    }

    @Test fun onlyFilmsAreSuggested() {
        assertEquals(setOf("train", "belle", "dune"), Films.toPick(Films.shelf(shelf, ShelfView())).map { it.id }.toSet())
        assertTrue(Films.toPick(Films.shelf(shelf, ShelfView(FilmFilter.WANTED))).isEmpty())
    }

    @Test fun itIsAllKept() {
        val app = testApp()
        val all = train.copy(anime = false, series = Series.NONE, languagesOf = "1", languages = listOf(DiscLanguages("Blu-ray", listOf(Track("ja", "PCM 2.0"), Track("en", null, true)), listOf("en"))))
        app.films.save(all)
        assertEquals(all, FilmStore(app).film("train"))
    }
}
