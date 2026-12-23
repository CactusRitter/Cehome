package com.cehome.app.films

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * What the shops call the box with a barcode, from UPCitemdb: free and without an account, 100 codes a day and 6 a
 * minute for each phone. It knows most of the older boxes, European ones too, and few of the newest (measured on
 * 2026-12-23 with 15 Austrian and German ones: 9).
 */
class BoxLookup(private val base: HttpUrl = "https://api.upcitemdb.com/prod/trial/lookup".toHttpUrl()) {
    private val http = OkHttpClient.Builder().callTimeout(15, TimeUnit.SECONDS).build()

    /** The names of the box, or none if nobody knows it. Asked too often, it waits its turn and tells [waiting] how long. */
    suspend fun names(code: String, waiting: (Int) -> Unit = {}): List<String> {
        repeat(3) {
            val answer = withContext(Dispatchers.IO) { ask(code) }
            answer.names?.let { return it }
            waiting(answer.wait)
            delay(answer.wait * 1000L)
        }
        throw IOException("UPCitemdb is busy")
    }

    private class Answer(val names: List<String>?, val wait: Int = 0)

    private fun ask(code: String): Answer =
        http.newCall(Request.Builder().url(base.newBuilder().addQueryParameter("upc", BoxCode.digits(code)).build()).header("Accept", "application/json").build()).execute().use { r ->
            if (r.code == 429) {
                val reset = r.header("X-RateLimit-Reset")?.toLongOrNull()?.let { (it - System.currentTimeMillis() / 1000).toInt() } ?: 20
                // Further away than a minute it is the limit of the day.
                if (reset > 70) throw IOException("UPCitemdb: no more codes today")
                return Answer(null, reset.coerceIn(2, 65))
            }
            // It answers 400 to a code that is not one, and 404 to one it does not have.
            if (r.code == 400 || r.code == 404) return Answer(emptyList())
            if (!r.isSuccessful) throw IOException("UPCitemdb answered ${r.code}")
            Answer(JSONObject(r.body.string()).optJSONArray("items").objects().mapNotNull { it.text("title") })
        }
}

/** Takes the title of a film out of what a shop calls its box: "Interstellar (4k Ultra Hd + 2d-blu-ray) (2-disc ... | Dvd | Condition Very Good". */
object BoxTitle {
    // Words about the disc, the edition or the shop, never the film.
    private val NOISE = Regex(
        "(?<![\\p{L}\\p{N}])(4k|uhd|ultra[ -]?hd|(?:2d|3d)?[ -]?blu[ -]?rays?|bd|dvds?|hd|2d|3d|\\d+[ -]?dis[ck]s?|discs?|digital(?: copy| hd)?|steel ?book|mediabook|digi(?:pack|book)|" +
            "limited|limitiert\\w*|collector'?s?|sammler\\w*|deluxe|\\d+(?:th|st|nd|rd) anniversary|extended|theatrical|director'?s cut|final cut|ultimate cut|kinofassung|version|" +
            "edition|edici[oó]n|import|region|regio|remastered|remasterizad[ao]|widescreen|" +
            "warner home video|warner bros\\.?|universal pictures|paramount(?: home entertainment| pictures)|sony pictures|studiocanal|20th century fox|" +
            "condition(?: very)? good|like new|brand new|ovp|fsk ?\\d+)(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE,
    )

    // The kind of disc comes after the title, and after it only what the shop adds.
    private val DISC = Regex("(?<![\\p{L}\\p{N}])(4k|uhd|ultra[ -]?hd|blu[ -]?ray|dvd)", RegexOption.IGNORE_CASE)

    private fun beforeDisc(name: String) = DISC.find(name)?.takeIf { name.take(it.range.first).count(Char::isLetterOrDigit) > 1 }?.let { name.take(it.range.first) } ?: name

    fun clean(name: String): String = name
        .substringBefore(" | ")
        // What is between brackets is about the edition; the last one may have been cut short.
        .replace(Regex("\\([^()]*\\)|\\[[^\\[\\]]*]"), " ").replace(Regex("[(\\[].*$"), " ")
        .let(::beforeDisc)
        .replace(NOISE, " ").replace(Regex("\\.{2,}|…"), " ")
        .replace(Regex("\\s+"), " ").trim(' ', '-', '+', ',', ':', '/', '&', '.', '|')
        .replace(Regex("(\\s[-+/&|,]\\s?){2,}"), " - ").trim()

    /**
     * What to look for, from all the title to its first words: shops add actors, directors and subtitles, and with one
     * word too many TMDB finds nothing. Never less than a word that says something ("Der" is not a film).
     */
    fun queries(name: String): List<String> {
        val whole = clean(name)
        val words = whole.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val shorter = (words.size - 1 downTo 1).map { n -> words.take(n).joinToString(" ").trimEnd('-', ':', ',', '/', '&', '+', ' ') }
        // First, cut where the shop itself separates.
        val parts = listOf(" - ", ":", " / ").mapNotNull { sep -> whole.substringBefore(sep, "").trim().ifEmpty { null } }.sortedByDescending { it.length }
        return (listOf(whole) + parts + shorter).map { it.trim() }.filter { q -> q.any { it.isLetterOrDigit() } && (Films.plain(q).length >= 4 || q == whole) && Films.plain(q) !in ARTICLES }
            .distinctBy { Films.plain(it) }.take(MOST)
    }

    /** Which discs the name speaks of; a 4K box brings the Blu-ray too almost always, but that is for him to say. */
    fun discs(names: List<String>): Set<Disc> {
        val all = names.joinToString(" ").lowercase()
        return setOfNotNull(
            Disc.UHD.takeIf { Regex("4k|uhd|ultra[ -]?hd").containsMatchIn(all) }, Disc.BLURAY_3D.takeIf { Regex("3d[ -]?blu|blu[ -]?ray[ -]?3d").containsMatchIn(all) },
            Disc.BLURAY.takeIf { Regex("blu[ -]?ray").containsMatchIn(all) },
        ).ifEmpty { setOfNotNull(Disc.DVD.takeIf { "dvd" in all }) }
    }

    private val ARTICLES = setOf("der", "die", "das", "the", "los", "las", "el", "la", "ein", "eine", "una")
    private const val MOST = 8
}

/** One film a box may be: the one of the shelf ([film]) or one TMDB knows ([found]). */
data class BoxOption(val film: Film? = null, val found: Found? = null) {
    val title get() = film?.title ?: found!!.title
    val poster get() = film?.poster ?: found?.poster
    val year get() = film?.year ?: found?.year
}

/** What a box seems to be: how the shop calls it ([said]), and which films that may be, the likeliest first. */
data class BoxGuess(val said: String?, val options: List<BoxOption>, val discs: Set<Disc> = emptySet())

/** Finds out which film a barcode, or the words on a cover, belong to. */
class BoxFinder(private val shelf: () -> List<Film>, private val tmdb: Tmdb, private val lookup: BoxLookup) {
    suspend fun byCode(code: String, waiting: (Int) -> Unit = {}): BoxGuess {
        val names = lookup.names(code, waiting)
        if (names.isEmpty()) return BoxGuess(null, emptyList())
        // Every shop writes it its own way: the first that leads somewhere is enough.
        val options = names.take(3).firstNotNullOfOrNull { name -> options(BoxTitle.queries(name)).ifEmpty { null } }.orEmpty()
        return BoxGuess(BoxTitle.clean(names.first()).ifEmpty { names.first() }, options, BoxTitle.discs(names))
    }

    /** From the lines read on a cover, the biggest first. */
    suspend fun byWords(lines: List<String>): BoxGuess {
        val cover = Films.plain(lines.joinToString(" "))
        // A film of the shelf whose whole title is on the box; the longest, or "Blade Runner 2049" would be "Blade Runner".
        val mine = open().filter { onCover(it.title, cover) }.sortedByDescending { it.title.length }.take(2)
        if (mine.isNotEmpty()) return BoxGuess(null, mine.map { BoxOption(it) })
        val clean = lines.map(BoxTitle::clean).filter { Films.plain(it).length >= 3 }
        val queries = listOf(clean.take(3).joinToString(" "), clean.take(2).joinToString(" ")) + clean.take(4)
        return BoxGuess(null, options(queries.filter { it.isNotBlank() }.distinct()), BoxTitle.discs(lines))
    }

    /** The boxes that still have no code: one that has another code is another edition. */
    private fun open() = shelf().filter { it.code == null }

    private suspend fun options(queries: List<String>): List<BoxOption> {
        val open = open()
        queries.forEach { query -> open.filter { Films.sortKey(it.title) == Films.sortKey(query) }.takeIf { it.isNotEmpty() }?.let { same -> return same.map { BoxOption(it) } } }
        if (!tmdb.connected.value) return emptyList()
        for (query in queries) {
            val films = tmdb.search(Kind.FILM, query)
            // "Der Herr der Ringe Trilogie" is no film, and a season of a series is none either.
            val found = films.ifEmpty { tmdb.search(Kind.BOX, query.replace(TRILOGY, " ").trim()) }.ifEmpty { tmdb.search(Kind.SERIES, query) }
            if (found.isEmpty()) continue
            // Those of the shelf first: in German it is "Die Verurteilten", but TMDB says it is the same film.
            val near = found.take(8)
            val mine = (near.flatMap { f -> open.filter { it.source == f.source || f.source.startsWith("tv/") && it.source?.startsWith(f.source + "/") == true } } +
                // One film of a box with several.
                near.flatMap { f -> open.filter { box -> box.parts.any { Films.plain(it.title) == Films.plain(f.title) } } }).distinct()
            return (mine.map { BoxOption(it) } + found.filter { f -> mine.none { it.source == f.source } }.map { BoxOption(found = it) }).take(MOST)
        }
        return emptyList()
    }

    internal companion object {
        /**
         * Whether [title] is among the words read on a [cover] (both plain). Titles are drawn, not written: letters come
         * apart ("INTE RS TELLAR"), together ("THEPRESTIGE"), one above the other ("MAX MAD FURY ROAD") or one is missed
         * ("ARRVAL"). A short title ("Her") has to be there as it is.
         */
        fun onCover(title: String, cover: String): Boolean {
            val name = Films.sortKey(title)
            val read = cover.split(' ').toSet()
            if (name.split(' ').all { it in read }) return true
            val letters = name.replace(" ", "")
            return letters.length >= 6 && apart(letters, cover.replace(" ", "")) <= letters.length / 6
        }

        /** How many letters have to change for [what] to be somewhere in [text]. */
        private fun apart(what: String, text: String): Int {
            var row = IntArray(text.length + 1)
            what.forEachIndexed { i, letter ->
                val next = IntArray(text.length + 1)
                next[0] = i + 1
                for (j in 1..text.length) next[j] = minOf(row[j - 1] + (if (text[j - 1] == letter) 0 else 1), row[j] + 1, next[j - 1] + 1)
                row = next
            }
            return row.min()
        }

        const val MOST = 5
        val TRILOGY = Regex("trilog(ie|y|[ií]a)|collection|colecci[oó]n|box ?set|komplett\\w*|1-3", RegexOption.IGNORE_CASE)
    }
}
