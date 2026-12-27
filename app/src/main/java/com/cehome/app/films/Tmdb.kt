package com.cehome.app.films

import android.content.Context
import com.ce.kit.auth.TokenStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit

/** What is looked for: a film, a series (or one season of it) or a box with several films (TMDB calls it a collection). */
enum class Kind(val path: String) { FILM("movie"), SERIES("tv"), BOX("collection") }

/** One answer of a search, or one season of a series. [names] are the titles it goes by: the one in the language asked for and the original. */
data class Found(val source: String, val title: String, val year: Int? = null, val poster: String? = null, val about: String? = null, val names: List<String> = listOf(title))

/** TMDB did not take the key. */
class BadKeyException : IOException("TMDB does not accept the key")

/** TMDB answered, but not what was asked for (it is not there any more, or it is having a bad moment). */
class TmdbAnswerException(val code: Int) : IOException("TMDB answered $code")

/** Where the key is kept. */
interface KeyBox {
    fun load(): String?
    fun save(key: String)
    fun clear()
}

/** Encrypted on this phone (as the sessions of the other accounts); it goes in no backup. */
private class EncryptedKey(context: Context) : KeyBox {
    private val store = TokenStore(context, "cehome_tmdb", "tmdb_key")
    override fun load() = store.loadSecret("tmdb")
    override fun save(key: String) = store.saveSecret("tmdb", key)
    override fun clear() = store.clear("tmdb")
}

/**
 * Titles, covers and what films are about, from The Movie Database (free for a use that is not commercial). The key is
 * César's own: he writes it in Settings → Connections and it stays encrypted on the phone, since Cehome's code is public.
 */
class Tmdb(private val keys: KeyBox, private val base: HttpUrl = "https://api.themoviedb.org/3/".toHttpUrl()) {
    constructor(context: Context) : this(EncryptedKey(context))

    private val http = OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS).build()
    private val _connected = MutableStateFlow(keys.load() != null)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    /** Tries [key] and keeps it if TMDB takes it; throws [BadKeyException] if not. */
    suspend fun connect(key: String) = withContext(Dispatchers.IO) {
        val clean = key.trim()
        // Anything else pasted by mistake is not sent anywhere.
        if (!clean.matches(Regex("[A-Za-z0-9._-]{20,1000}"))) throw BadKeyException()
        get("configuration", clean)
        keys.save(clean)
        _connected.value = true
    }

    fun forget() {
        keys.clear()
        _connected.value = false
    }

    /** What is called [text], best answers first; in English, as the boxes of César's shelf, whatever language it was typed in. */
    suspend fun search(kind: Kind, text: String, year: Int? = null, language: String = ENGLISH): List<Found> = withContext(Dispatchers.IO) {
        val json = get("search/${kind.path}", query = listOfNotNull("query" to text, "language" to language, year?.let { (if (kind == Kind.SERIES) "first_air_date_year" else "primary_release_year") to "$it" }))
        json.optJSONArray("results").objects().mapNotNull { r ->
            val title = titleOf(r) ?: return@mapNotNull null
            Found("${kind.path}/${r.optInt("id")}", title, yearOf(r), r.text("poster_path"), r.text("overview"), listOfNotNull(r.text("title") ?: r.text("name"), r.text("original_title") ?: r.text("original_name")).distinct())
        }
    }

    /** What to offer for [text]: films, and before them the box with all those of that saga, which is easy to miss elsewhere. */
    suspend fun searchFilms(text: String): List<Found> {
        val name = text.replace(BoxTitle.SEVERAL, " ").replace(Regex("\\s+"), " ").trim(' ', '-', ':', ',').ifEmpty { text }
        val boxes = search(Kind.BOX, name).filter { f -> f.names.any { Films.plain(it.replace(BoxTitle.SAGA, "")).startsWith(Films.plain(name)) } }.take(2)
        return boxes + search(Kind.FILM, name)
    }

    /**
     * All the covers there are of [source], the best liked first: a season has those of its series too, and a series those of
     * its first season (sold in two parts, each box has a cover of its own: César's Demon Slayer).
     */
    suspend fun covers(source: String): List<String> = withContext(Dispatchers.IO) {
        val (kind, id, season) = source.split('/').let { Triple(it[0], it[1], it.getOrNull(2)) }
        val whole = "$kind/$id/images"
        val places = if (kind != Kind.SERIES.path) listOf(whole) else if (season != null) listOf("$kind/$id/season/$season/images", whole) else listOf("$kind/$id/season/1/images", whole)
        places.flatMap { place ->
            // Without a language it gives those of all of them.
            val json = try { get(place) } catch (e: TmdbAnswerException) { if (e.code != 404) throw e; null }
            json?.optJSONArray("posters").objects().sortedByDescending { it.optDouble("vote_average", 0.0) }.mapNotNull { it.text("file_path") }
        }.distinct().take(MOST_COVERS)
    }

    /** The seasons of a series ("tv/85937"), without the specials. */
    suspend fun seasons(series: String): List<Found> = withContext(Dispatchers.IO) {
        val json = get(series, query = listOf("language" to ENGLISH))
        json.optJSONArray("seasons").objects().filter { it.optInt("season_number") > 0 }.map {
            Found("$series/${it.optInt("season_number")}", it.text("name") ?: "${it.optInt("season_number")}", it.text("air_date").year(), it.text("poster_path"))
        }
    }

    /** All that TMDB says about [source], as a film to put on the shelf; what it is about, in the phone's language if there is. */
    suspend fun details(source: String): Film = withContext(Dispatchers.IO) {
        val (kind, id, season) = source.split('/').let { Triple(it[0], it[1], it.getOrNull(2)) }
        val path = if (season != null) "$kind/$id/season/$season" else "$kind/$id"
        val english = get(path, query = listOf("language" to ENGLISH, "append_to_response" to "credits"))
        val own = Locale.getDefault().toLanguageTag().takeIf { Locale.getDefault().language != "en" }?.let { get(path, query = listOf("language" to it)) }
        // A season says little of the series it belongs to: its name, its genres and who created it.
        val series = if (season != null) get("$kind/$id", query = listOf("language" to ENGLISH)) else null
        val title = if (series != null) listOfNotNull(titleOf(series), english.text("name")).joinToString(": ") else titleOf(english)
        val parts = english.optJSONArray("parts").objects().mapNotNull { p -> titleOf(p)?.let { FilmPart(it, yearOf(p), null, p.text("poster_path"), source = "movie/${p.optInt("id")}") } }
            .filter { it.year != null }.sortedBy { it.year }
        Film(
            title = title ?: throw IOException("TMDB: no title for $source"),
            year = yearOf(english), minutes = english.number("runtime"), about = own?.text("overview") ?: english.text("overview"),
            poster = english.text("poster_path"), source = source,
            parts = parts, info = if (kind == Kind.BOX.path) null else infoOf(english, series ?: english, own ?: series ?: english),
        )
    }

    private fun infoOf(film: JSONObject, whole: JSONObject, own: JSONObject): FilmInfo {
        val credits = film.optJSONObject("credits")
        val directors = credits?.optJSONArray("crew").objects().filter { it.text("job") == "Director" }.mapNotNull { it.text("name") }
        return FilmInfo(
            // The episodes of a series have many directors: who created it says more.
            whole.optJSONArray("created_by").objects().mapNotNull { it.text("name") }.ifEmpty { directors }.distinct().take(4),
            credits?.optJSONArray("cast").objects().mapNotNull { it.text("name") }.distinct().take(CAST),
            (own.optJSONArray("genres").objects().ifEmpty { whole.optJSONArray("genres").objects() }).mapNotNull { it.text("name") }.take(4),
            anime = whole.text("original_language") == "ja" && whole.optJSONArray("genres").objects().any { it.optInt("id") == ANIMATION },
            series = titleOf(whole).takeIf { whole.has("first_air_date") || whole.has("name") },
            // Only a season brings them one by one; 0 if TMDB has none yet.
            episodes = if (film !== whole) film.optJSONArray("episodes")?.length() ?: 0 else null,
        )
    }

    /** The box [film] with who made each of its films; as a whole, those who are in most of them. */
    suspend fun withPeople(film: Film): Film = withContext(Dispatchers.IO) {
        val each = film.parts.map { part ->
            // One that TMDB does not have any more leaves the others as they are.
            try { part.source?.let { source -> details(source) } } catch (e: TmdbAnswerException) { if (e.code != 404) throw e; null }
        }
        val parts = film.parts.mapIndexed { i, part -> each[i]?.let { part.copy(minutes = part.minutes ?: it.minutes, directors = it.info?.directors.orEmpty()) } ?: part }
        val infos = each.mapNotNull { it?.info }
        fun most(names: List<String>) = names.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
        film.copy(parts = parts, info = FilmInfo(most(infos.flatMap { it.directors }), most(infos.flatMap { it.cast }).take(CAST), most(infos.flatMap { it.genres }).take(4), anime = infos.isNotEmpty() && infos.all { it.anime == true }))
    }

    /**
     * What [film] lacks (cover, year, length, what it is about), keeping what César wrote: its title, its films and its
     * editions. Without a [Film.source] it is looked for by its title, and only taken if the title (or at least the year)
     * is the same: a wrong cover is worse than none. Null if there is nothing.
     */
    suspend fun complete(film: Film): Film? {
        val several = BoxTitle.howMany(film.title)
        val source = film.source ?: (if (several == null) match(film.title, film.year, search(Kind.FILM, film.title, film.year)) else saga(film.title))?.source ?: return null
        val found = details(source)
        val parts = if (film.parts.isEmpty()) (if (several != null) found.parts.take(several) else found.parts) else film.parts.map { mine ->
            val same = found.parts.firstOrNull { it.year == mine.year } ?: found.parts.firstOrNull { Films.plain(it.title) == Films.plain(mine.title) }
            mine.copy(poster = mine.poster ?: same?.poster, year = mine.year ?: same?.year, source = mine.source ?: same?.source)
        }
        val full = film.copy(info = found.info, source = source, year = film.year ?: found.year, minutes = film.minutes ?: found.minutes, about = film.about ?: found.about, poster = film.poster ?: found.poster, parts = parts)
        return if (parts.isEmpty()) full else withPeople(full)
    }

    /** A box written by hand as "Trilogía Jurassic Park": the saga of that name. */
    private suspend fun saga(title: String): Found? {
        val name = title.replace(BoxTitle.SEVERAL, " ").replace(Regex("\\s+"), " ").trim(' ', '-', ':', ',')
        if (name.isEmpty()) return null
        return listOf(ENGLISH, "de-DE", "es-ES").firstNotNullOfOrNull { language ->
            search(Kind.BOX, name, language = language).firstOrNull { f -> f.names.any { Films.sortKey(it.replace(BoxTitle.SAGA, "")) == Films.sortKey(name) } }
        }
    }

    private fun match(title: String, year: Int?, found: List<Found>): Found? {
        val same = found.filter { Films.sortKey(it.title) == Films.sortKey(title) }
        return same.firstOrNull { year == null || it.year == year } ?: found.firstOrNull { year != null && it.year == year }
    }

    /** The title in its own language when that is English or the phone's; else in English ("Your Name.", not 君の名は。). */
    private fun titleOf(r: JSONObject): String? {
        val original = r.text("original_title") ?: r.text("original_name")
        return original?.takeIf { r.text("original_language") == Locale.getDefault().language } ?: r.text("title") ?: r.text("name") ?: original
    }

    private fun yearOf(r: JSONObject): Int? = (r.text("release_date") ?: r.text("first_air_date") ?: r.text("air_date")).year()
    private fun String?.year(): Int? = this?.take(4)?.toIntOrNull()

    private fun get(path: String, key: String = keys.load() ?: throw BadKeyException(), query: List<Pair<String, String>> = emptyList()): JSONObject {
        val url = base.newBuilder().addPathSegments(path)
        query.forEach { (name, value) -> url.addQueryParameter(name, value) }
        val request = Request.Builder().header("Accept", "application/json")
        // TMDB gives two keys: the short one goes in the address, the long one (with dots) in the header.
        if ('.' in key) request.header("Authorization", "Bearer $key") else url.addQueryParameter("api_key", key)
        http.newCall(request.url(url.build()).build()).execute().use { answer ->
            if (answer.code == 401) throw BadKeyException()
            if (!answer.isSuccessful) throw TmdbAnswerException(answer.code)
            return JSONObject(answer.body.string())
        }
    }

    companion object {
        private const val ENGLISH = "en-US"
        private const val MOST_COVERS = 60
        /** The genre "Animation". */
        private const val ANIMATION = 16
        /** How many actors a page names. */
        private const val CAST = 8

        /** Where a cover is: 342 px wide for the shelf and the film's page. */
        fun posterUrl(path: String): String = "https://image.tmdb.org/t/p/w342$path"
    }
}
