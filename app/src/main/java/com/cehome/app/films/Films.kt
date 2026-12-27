package com.cehome.app.films

import android.content.Context
import com.ce.kit.log.AppLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.file.StandardCopyOption
import java.util.UUID

/** What a box holds: several of them in one box is the usual thing (4K and Blu-ray). */
enum class Disc { UHD, BLURAY, BLURAY_3D, DVD }

/**
 * Who made a film and what kind it is, for its page. [anime]: animation made in Japan, null while nobody has asked (the
 * films of before 3.13.0); [series]: the name of the series a season is of.
 */
data class FilmInfo(val directors: List<String> = emptyList(), val cast: List<String> = emptyList(), val genres: List<String> = emptyList(), val anime: Boolean? = null, val series: String? = null, val episodes: Int? = null)

/** One film of a box with several (a trilogy); [source] as in [Film]. */
data class FilmPart(
    val title: String, val year: Int? = null, val minutes: Int? = null, val poster: String? = null, val stars: Int? = null,
    val source: String? = null, val directors: List<String> = emptyList(),
)

/**
 * A box on the shelf, or one César would like to have ([wanted]). [source] is where TMDB keeps it ("movie/157336",
 * "tv/85937/3" for a season, "collection/119"); [code] the barcode that says which edition it is; [stars] goes from 1 to
 * 10 (half stars). A box with [parts] is rated film by film.
 */
data class Film(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val year: Int? = null,
    val minutes: Int? = null,
    val about: String? = null,
    val poster: String? = null,
    val source: String? = null,
    val discs: Set<Disc> = emptySet(),
    val code: String? = null,
    val edition: String? = null,
    val stars: Int? = null,
    val wanted: Boolean = false,
    val parts: List<FilmPart> = emptyList(),
    val added: Long = 0,
    /** Null while nobody has asked for it (the films of before 3.11.0). */
    val info: FilmInfo? = null,
    /** Whether César says it is anime; null leaves it to [FilmInfo.anime]. */
    val anime: Boolean? = null,
    /** The series César says a film goes with ([Series.key], or [Series.NONE]); null leaves it to its title. */
    val series: String? = null,
    /** What can be heard and read on each disc; [languagesOf] is the barcode it was asked for, so that nobody asks twice. */
    val languages: List<DiscLanguages> = emptyList(),
    val languagesOf: String? = null,
) {
    /** Its own stars, or the average of its films (rounded to a half star). */
    val rating: Int? get() = if (parts.isEmpty()) stars else parts.mapNotNull { it.stars }.takeIf { it.isNotEmpty() }?.average()?.let { Math.round(it).toInt() }
}

/** The order of the shelf. */
enum class FilmOrder { TITLE, RATING, YEAR, ADDED }

object Films {
    /** "The Matrix" goes under M, and accents and capitals do not count. */
    fun sortKey(title: String): String = plain(title).removePrefix("the ").removePrefix("a ").removePrefix("an ")

    /** Only letters and numbers, without accents, in lower case: "Spider-Man: Into…" and "spider man into" are the same. */
    fun plain(text: String): String = java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
        .lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

    /** Every word of [query] in the title, the edition, one of its films or who made it, or [query] is its barcode. */
    fun matches(film: Film, query: String): Boolean {
        val words = plain(query).split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return true
        if (film.code != null && BoxCode.digits(query).length >= 8 && BoxCode.same(film.code, query)) return true
        val all = plain((listOf(film.title, film.edition.orEmpty()) + film.parts.map { it.title } + film.info?.directors.orEmpty() + film.info?.cast.orEmpty()).joinToString(" "))
        return words.all { it in all }
    }

    /** The shelf as [view] wants it. A series with several boxes takes one place, except among the films and what he wants, where each box counts. */
    fun shelf(films: List<Film>, view: ShelfView): List<ShelfItem> {
        val series = Series.of(films).filter { it.films.size > 1 }
        val seriesOf = series.flatMap { one -> one.films.map { it.id to one } }.toMap()
        val kind = films.filter { film ->
            film.wanted == (view.filter == FilmFilter.WANTED) && view.format.accepts(film) && when (view.filter) {
                FilmFilter.ALL, FilmFilter.WANTED -> true
                FilmFilter.FILMS -> !film.isSeries
                FilmFilter.SERIES -> film.isSeries || film.id in seriesOf
                FilmFilter.ANIME -> film.isAnime
            }
        }
        val found = kind.filter { matches(it, view.query) }
        val apart = view.filter == FilmFilter.FILMS || view.filter == FilmFilter.WANTED
        val items = found.groupBy { film -> seriesOf[film.id]?.key?.takeIf { !apart } }.flatMap { (key, some) ->
            val one = series.firstOrNull { it.key == key }
            // Looking for one of its boxes ("mugen"), that box is what comes out, not the whole series.
            if (one == null || some.size < kind.count { seriesOf[it.id]?.key == key }) some.map { ShelfItem(listOf(it)) } else listOf(ShelfItem(one.films.filter { it in some }, one))
        }
        val byTitle = compareBy<ShelfItem> { sortKey(it.title) }.thenBy { it.year ?: 0 }
        return items.sortedWith(when (view.order) {
            FilmOrder.TITLE -> byTitle
            FilmOrder.RATING -> compareByDescending<ShelfItem> { it.rating ?: 0 }.then(byTitle)
            FilmOrder.YEAR -> compareByDescending<ShelfItem> { it.year ?: 0 }.then(byTitle)
            FilmOrder.ADDED -> compareByDescending<ShelfItem> { it.added }.then(byTitle)
        })
    }

    /** What "Pick for me" chooses from: only films, also those of a series; a season is not for one evening (César, 2026-12-27). */
    fun toPick(shown: List<ShelfItem>): List<Film> = shown.flatMap { it.films }.filter { !it.isSeries && !it.wanted }

    // --- JSON (the file on the phone and the section of the backup) ---

    fun toJson(films: List<Film>): JSONObject = JSONObject().put("films", JSONArray(films.map(::toJson)))

    /** What cannot be read is left out, never the whole list. */
    fun fromJson(json: JSONObject): List<Film> = json.optJSONArray("films").objects().mapNotNull { runCatching { fromJsonFilm(it) }.getOrNull() }.distinctBy { it.id }

    private fun toJson(f: Film) = JSONObject().put("id", f.id).put("title", f.title).putOpt("year", f.year).putOpt("minutes", f.minutes).putOpt("about", f.about)
        .putOpt("poster", f.poster).putOpt("source", f.source).put("discs", JSONArray(f.discs.map { it.name })).putOpt("code", f.code).putOpt("edition", f.edition)
        .putOpt("stars", f.stars).put("wanted", f.wanted).put("added", f.added)
        .put("parts", JSONArray(f.parts.map { JSONObject().put("title", it.title).putOpt("year", it.year).putOpt("minutes", it.minutes).putOpt("poster", it.poster).putOpt("stars", it.stars).putOpt("source", it.source).put("directors", JSONArray(it.directors)) }))
        .putOpt("info", f.info?.let { JSONObject().put("directors", JSONArray(it.directors)).put("cast", JSONArray(it.cast)).put("genres", JSONArray(it.genres)).putOpt("anime", it.anime).putOpt("series", it.series).putOpt("episodes", it.episodes) })
        .putOpt("anime", f.anime).putOpt("series", f.series).putOpt("languagesOf", f.languagesOf).apply { if (f.languages.isNotEmpty()) put("languages", Languages.toJson(f.languages)) }

    private fun fromJsonFilm(j: JSONObject) = Film(
        id = j.text("id") ?: UUID.randomUUID().toString(),
        title = requireNotNull(j.text("title")),
        year = j.number("year"), minutes = j.number("minutes"), about = j.text("about"), poster = j.text("poster"), source = j.text("source"),
        discs = (0 until (j.optJSONArray("discs")?.length() ?: 0)).mapNotNull { i -> Disc.entries.firstOrNull { it.name == j.getJSONArray("discs").optString(i) } }.toSet(),
        code = j.text("code"), edition = j.text("edition"), stars = j.number("stars")?.coerceIn(1, 10), wanted = j.optBoolean("wanted"), added = j.optLong("added"),
        parts = j.optJSONArray("parts").objects().mapNotNull { p -> p.text("title")?.let { FilmPart(it, p.number("year"), p.number("minutes"), p.text("poster"), p.number("stars")?.coerceIn(1, 10), p.text("source"), p.optJSONArray("directors").texts()) } },
        info = j.optJSONObject("info")?.let { FilmInfo(it.optJSONArray("directors").texts(), it.optJSONArray("cast").texts(), it.optJSONArray("genres").texts(), it.yesOrNo("anime"), it.text("series"), if (it.has("episodes")) it.optInt("episodes") else null) },
        anime = j.yesOrNo("anime"), series = j.text("series"), languages = Languages.fromJson(j.optJSONArray("languages")), languagesOf = j.text("languagesOf"),
    )
}

internal fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
internal fun JSONArray?.texts(): List<String> = if (this == null) emptyList() else (0 until length()).map { optString(it).trim() }.filter { it.isNotEmpty() }
internal fun JSONObject.text(key: String): String? = if (isNull(key)) null else optString(key).trim().ifEmpty { null }
internal fun JSONObject.yesOrNo(key: String): Boolean? = if (has(key) && !isNull(key)) optBoolean(key) else null
internal fun JSONObject.number(key: String): Int? = if (isNull(key)) null else optInt(key).takeIf { it > 0 }

/** The shelf, kept in one file of the app. */
class FilmStore(context: Context) {
    private val file = File(context.filesDir, "films.json")
    private val _films = MutableStateFlow(read())
    val films: StateFlow<List<Film>> = _films.asStateFlow()

    fun film(id: String): Film? = _films.value.firstOrNull { it.id == id }

    fun withCode(code: String): Film? = _films.value.firstOrNull { it.code != null && BoxCode.same(it.code, code) }

    /** Changes a film, or adds it if it is new. */
    @Synchronized
    fun save(film: Film) {
        val old = _films.value
        write(if (old.any { it.id == film.id }) old.map { if (it.id == film.id) film else it } else old + film)
    }

    /** Changes the film as it is now (nothing if it was deleted meanwhile). */
    @Synchronized
    fun update(id: String, change: (Film) -> Film) {
        film(id)?.let { save(change(it)) }
    }

    @Synchronized
    fun delete(id: String) = write(_films.value.filterNot { it.id == id })

    @Synchronized
    fun restore(json: JSONObject): Int = Films.fromJson(json).also(::write).size

    fun exportJson(): JSONObject = Films.toJson(_films.value)

    private fun write(list: List<Film>) {
        // Written apart and put in its place in one go: a phone that dies half way keeps the list it had.
        val fresh = File(file.path + ".new")
        FileOutputStream(fresh).use { it.write(Films.toJson(list).toString().toByteArray()); it.fd.sync() }
        java.nio.file.Files.move(fresh.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        _films.value = list
    }

    private fun read(): List<Film> {
        if (!file.exists()) return emptyList()
        return runCatching { Films.fromJson(JSONObject(file.readText())) }.onFailure {
            // Unreadable: it is set aside, so that the next film saved does not write over it.
            AppLog.e("Films", "cannot read the shelf", it)
            runCatching { file.copyTo(File(file.path + ".bad"), overwrite = true) }
        }.getOrDefault(emptyList())
    }
}
