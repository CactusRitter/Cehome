package com.cehome.app.films

import com.cehome.app.TestApp
import com.cehome.app.testApp
import com.cehome.app.ui.starsAt
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** The shelf: barcodes, order, search and the file it is kept in. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestApp::class)
class FilmsTest {
    private val app = testApp()
    private fun film(title: String, vararg discs: Disc, year: Int? = null, stars: Int? = null, wanted: Boolean = false, code: String? = null, parts: List<FilmPart> = emptyList(), added: Long = 0) =
        Film(id = title, title = title, year = year, discs = discs.toSet(), stars = stars, wanted = wanted, code = code, parts = parts, added = added)

    @Test fun aMistypedBarcodeIsNoticed() {
        listOf("4006381333931", "036000291452", "96385074", "4 006381 333931").forEach { assertTrue(it, BoxCode.valid(it)) }
        listOf("4006381333932", "4006381339331", "036000291453", "123", "", "40063813339311234").forEach { assertFalse(it, BoxCode.valid(it)) }
        // Any single wrong digit.
        "4006381333931".indices.forEach { i -> ('0'..'9').filter { it != "4006381333931"[i] }.forEach { assertFalse(BoxCode.valid("4006381333931".replaceRange(i, i + 1, "$it"))) } }
    }

    @Test fun anAmericanCodeIsTheSameWithItsZeroInFront() {
        assertTrue(BoxCode.same("036000291452", "0036000291452"))
        assertFalse(BoxCode.same("036000291452", "4006381333931"))
        assertFalse(BoxCode.same("", "000"))
        assertEquals("4 006381 333931", BoxCode.shown("4006381333931"))
        assertEquals("0 36000 29145 2", BoxCode.shown("036000291452"))
        assertNull(BoxCode.clean(" - "))
    }

    @Test fun theArticleDoesNotCountInTheOrder() {
        val shelf = listOf(film("The Prestige"), film("Arrival"), film("Matrix"), film("A Clockwork Orange"), film("Ánima"))
        assertEquals(listOf("Ánima", "Arrival", "A Clockwork Orange", "Matrix", "The Prestige"), Films.shelf(shelf, ShelfView()).map { it.title })
    }

    @Test fun filtersAndOrders() {
        val shelf = listOf(
            film("Alita", Disc.UHD, Disc.BLURAY_3D, year = 2019, stars = 7, added = 1), film("Her", Disc.BLURAY, year = 2013, stars = 10, added = 3),
            film("Dune", Disc.UHD, year = 2021, added = 2), film("Heat", Disc.UHD, year = 1995, wanted = true),
        )
        fun titles(filter: FilmFilter, order: FilmOrder = FilmOrder.TITLE, query: String = "", format: FilmFormat = FilmFormat.ANY) = Films.shelf(shelf, ShelfView(filter, format, query, order)).map { it.title }
        assertEquals(listOf("Alita", "Dune", "Her"), titles(FilmFilter.ALL))
        assertEquals(listOf("Alita", "Dune"), titles(FilmFilter.ALL, format = FilmFormat.UHD))
        assertEquals(listOf("Alita"), titles(FilmFilter.ALL, format = FilmFormat.THREE_D))
        assertEquals(listOf("Her"), titles(FilmFilter.ALL, format = FilmFormat.BLURAY))
        assertEquals(listOf("Heat"), titles(FilmFilter.WANTED))
        assertEquals(listOf("Her", "Alita", "Dune"), titles(FilmFilter.ALL, FilmOrder.RATING))
        assertEquals(listOf("Dune", "Alita", "Her"), titles(FilmFilter.ALL, FilmOrder.YEAR))
        assertEquals(listOf("Her", "Dune", "Alita"), titles(FilmFilter.ALL, FilmOrder.ADDED))
        assertEquals(listOf("Her"), titles(FilmFilter.ALL, query = "HÉR"))
    }

    @Test fun searchLooksInsideTheBoxAndAtTheBarcode() {
        val box = film("The Lord of the Rings", code = "4006381333931", parts = listOf(FilmPart("The Two Towers", 2002))).copy(edition = "Steelbook")
        listOf("two towers", "rings lord", "steel", "4006381333931", "4 006381 333931", "").forEach { assertTrue(it, Films.matches(box, it)) }
        listOf("hobbit", "towers 1999", "40063813").forEach { assertFalse(it, Films.matches(box, it)) }
    }

    @Test fun aBoxIsWorthTheAverageOfItsFilms() {
        assertNull(film("Box", parts = listOf(FilmPart("One"))).rating)
        assertEquals(9, film("Box", stars = 1, parts = listOf(FilmPart("One", stars = 10), FilmPart("Two", stars = 7), FilmPart("Three"))).rating)
        assertEquals(6, film("Alone", stars = 6).rating)
    }

    @Test fun aFingerGivesHalfStars() {
        assertEquals(1, starsAt(-20f, 500)); assertEquals(1, starsAt(0f, 500)); assertEquals(1, starsAt(50f, 500))
        assertEquals(2, starsAt(51f, 500)); assertEquals(10, starsAt(500f, 500)); assertEquals(10, starsAt(900f, 500))
    }

    @Test fun theShelfIsStillThereNextTime() {
        val all = Film("a", "Alien «1»", 1979, 117, "In space…", "/p.jpg", "movie/348", setOf(Disc.UHD, Disc.BLURAY), "4006381333931", "Steelbook", 9, true, listOf(FilmPart("One", 1979, 117, "/q.jpg", 3)), 42)
        app.films.save(all)
        app.films.save(Film("b", "Bare"))
        assertEquals(app.films.films.value, FilmStore(app).films.value)
        assertEquals(all, FilmStore(app).film("a"))
        app.films.update("a") { it.copy(stars = 2) }
        app.films.update("gone") { error("not here") }
        app.films.delete("b")
        assertEquals(listOf(2), FilmStore(app).films.value.map { it.stars })
        assertEquals("a", app.films.withCode("04006381333931")?.id)
    }

    @Test fun aBrokenFileIsSetAsideAndABrokenFilmLeftOut() {
        File(app.filesDir, "films.json").writeText("{ not json")
        val store = FilmStore(app)
        assertTrue(store.films.value.isEmpty())
        store.save(Film("n", "New"))
        assertEquals("{ not json", File(app.filesDir, "films.json.bad").readText())
        assertEquals(1, store.restore(JSONObject("""{"films":[{"year":1999},{"id":"x","title":"Good","stars":99,"discs":["UHD","LASERDISC"]},"text"]}""")))
        assertEquals(Film("x", "Good", stars = 10, discs = setOf(Disc.UHD)), store.films.value.single())
    }
}
