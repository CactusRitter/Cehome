package com.cehome.app.films

import android.text.Html
import com.ce.kit.log.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException

/** What somebody calls the box with a barcode; [exact] when it says the film, the discs and the edition apart, as they are; [page]: where its languages are. */
data class BoxName(val title: String, val year: Int? = null, val discs: Set<Disc> = emptySet(), val edition: String? = null, val exact: Boolean = false, val page: String? = null)

/** Somebody who knows boxes by their barcode. */
interface BoxSource {
    val name: String
    suspend fun names(code: String, waiting: (Int) -> Unit = {}): List<BoxName>
}

private val http = OkHttpClient.Builder().callTimeout(15, TimeUnit.SECONDS).build()

internal suspend fun page(request: Request.Builder): String = withContext(Dispatchers.IO) {
    http.newCall(request.header("User-Agent", "Cehome (Android)").build()).execute().use { r ->
        if (!r.isSuccessful) throw IOException("${r.request.url.host} answered ${r.code}")
        r.body.string()
    }
}

/**
 * bluray-disc.de, the German collection of discs: its own search takes a barcode and gives the exact edition ("Alita:
 * Battle Angel (2019) 4K (4K UHD + 3D Blu-ray + Blu-ray)"). Of César's first 12 boxes it knew 11 (2026-12-24). It has no
 * API: this is one search of its page for each box scanned, as in the browser, which neither its rules nor its robots.txt
 * forbid. If the page changes one day it finds nothing, and the others are asked.
 */
class DiscCollection(private val base: HttpUrl = "https://bluray-disc.de/suche/".toHttpUrl()) : BoxSource {
    override val name = "bluray-disc.de"

    override suspend fun names(code: String, waiting: (Int) -> Unit): List<BoxName> =
        read(page(Request.Builder().url(base).post(FormBody.Builder().add("sq", BoxCode.digits(code)).add("rsektion", "/").add("suchen", "").build())))

    /** What can be heard and read on each disc of the edition at [address] (one of its own pages; empty for any other). */
    suspend fun languages(address: String): List<DiscLanguages> =
        base.resolve(address)?.takeIf { it.host == base.host }?.let { Languages.readCollection(page(Request.Builder().url(it))) }.orEmpty()

    companion object {
        private val RESULT = Regex("""<a href="([^"]*/blu-ray-[a-z-]+/\d+-[^"]+)"[^>]*>\s*<b>([^<]+)</b>""")
        fun read(html: String): List<BoxName> = RESULT.findAll(html).map { parse(Html.fromHtml(it.groupValues[2], 0).toString()).copy(page = it.groupValues[1]) }.toList()

        /** "Blade Runner 2049 4K (Limited Steelbook Edition) (4K UHD + Blu-ray + UV Copy)": the title, and between brackets the year, the edition and the discs. */
        fun parse(text: String): BoxName {
            val brackets = Regex("\\(([^()]*)\\)").findAll(text).map { it.groupValues[1].trim() }.toList()
            val inside = brackets.filter { DISCS.containsMatchIn(it) && !it.contains("edition", true) }
            val year = brackets.firstNotNullOfOrNull { b -> b.toIntOrNull()?.takeIf { it in 1890..2100 } }
            // The edition may also come after the kind of disc: "Jurassic Park: Trilogy 4K - Limited Edition Steelbook (4K UHD)".
            val name = text.substringBefore(" (").trim()
            val after = Regex("\\s+(?:4K|3D|UHD)\\s+-\\s+(.+)$").find(name)
            val title = (if (after != null) name.take(after.range.first) else name).replace(Regex("(\\s+(4K|3D|UHD))+$"), "")
            val discs = inside.flatMap { it.split('+') }.mapNotNull { part ->
                when {
                    part.contains("bonus", true) -> null
                    part.contains("UHD", true) -> Disc.UHD
                    part.contains("3D", true) -> Disc.BLURAY_3D
                    part.contains("Blu-ray", true) -> Disc.BLURAY
                    part.contains("DVD", true) -> Disc.DVD
                    else -> null
                }
            }.toSet()
            val edition = (listOfNotNull(after?.groupValues?.get(1)) + brackets.filter { it !in inside && it.toIntOrNull() == null }).joinToString(", ").ifEmpty { null }
            return BoxName(title, year, discs, edition, exact = true)
        }

        private val DISCS = Regex("UHD|Blu-ray|DVD", RegexOption.IGNORE_CASE)
    }
}

/**
 * iMusic, a shop with nearly all that is sold in Europe, British discs above all: the address of each one is its barcode
 * (its robots.txt only closes the search and the cart). Of César's six British boxes it knew the six (2026-12-24).
 */
class WorldShop(private val base: HttpUrl = "https://imusic.uk/movies/".toHttpUrl()) : BoxSource {
    override val name = "iMusic"

    override suspend fun names(code: String, waiting: (Int) -> Unit): List<BoxName> = page(code)?.let(::read).orEmpty()

    /** What can be heard and read on the box; empty if it does not say. */
    suspend fun languages(code: String): List<DiscLanguages> = page(code)?.let(Languages::readShop).orEmpty()

    private suspend fun page(code: String): String? = withContext(Dispatchers.IO) {
        val digits = BoxCode.digits(code)
        http.newCall(Request.Builder().url(base.newBuilder().addPathSegment(digits).build()).header("User-Agent", "Cehome (Android)").build()).execute().use { r ->
            // One it does not have leads to its front page.
            if (r.code == 404 || digits !in r.request.url.encodedPath) return@withContext null
            if (!r.isSuccessful) throw IOException("iMusic answered ${r.code}")
            r.body.string()
        }
    }

    companion object {
        fun read(html: String): List<BoxName> = Regex("<title>([^<]+)</title>").find(html)?.let { listOfNotNull(parse(Html.fromHtml(it.groupValues[1], 0).toString())) }.orEmpty()

        private val UHD = Regex("(?:\\s+(?:4K|UHD|Ultra[ -]?HD))+$", RegexOption.IGNORE_CASE)

        /** "Anime · Demon Slayer - Kimetsu no Yaiba - The Movie - Mugen Train (Blu-ray) (2022)": who (or the series), the title, the discs and the year of the disc, not of the film. */
        fun parse(text: String): BoxName? {
            val name = text.substringAfterLast(" · ").trim()
            val brackets = Regex("[(\\[]([^()\\[\\]]*)[)\\]]").findAll(name).map { it.groupValues[1].trim() }.toList()
            val title = name.substringBefore(" (").substringBefore(" [").trim().ifEmpty { return null }
            val edition = brackets.filter { it.toIntOrNull() == null && BoxTitle.discs(listOf(it)).isEmpty() }.joinToString(", ").ifEmpty { null }
            val discs = BoxTitle.discs(brackets)
            // "Belle 4K (Blu-ray)": the 4K is of the disc and not of the film, and the bracket only says the shelf of the shop.
            val film = title.replace(UHD, "")
            return if (film == title) BoxName(title, discs = discs, edition = edition) else BoxName(film, discs = if (Disc.UHD in discs) discs else setOf(Disc.UHD), edition = edition)
        }
    }
}

/** K10plus, the common catalogue of the German libraries: open data, and it has the discs they lend. */
class Libraries(private val base: HttpUrl = "https://sru.k10plus.de/opac-de-627".toHttpUrl()) : BoxSource {
    override val name = "K10plus"

    override suspend fun names(code: String, waiting: (Int) -> Unit): List<BoxName> = read(
        page(
            Request.Builder().url(
                base.newBuilder().addQueryParameter("version", "1.1").addQueryParameter("operation", "searchRetrieve").addQueryParameter("query", "pica.all=" + BoxCode.digits(code))
                    .addQueryParameter("maximumRecords", "1").addQueryParameter("recordSchema", "marcxml").build(),
            ),
        ),
    )

    companion object {
        /** The original title goes first (130, 240), then the other ones it has (246) and the one on the box (245). */
        fun read(xml: String): List<BoxName> {
            fun field(tag: String) = Regex("<(?:\\w+:)?datafield[^>]*tag=\"$tag\"[^>]*>(.*?)</(?:\\w+:)?datafield>", RegexOption.DOT_MATCHES_ALL).findAll(xml)
                .mapNotNull { f -> Regex("<(?:\\w+:)?subfield code=\"a\">([^<]*)<").find(f.groupValues[1])?.groupValues?.get(1) }.map { Html.fromHtml(it, 0).toString().trim() }.filter { it.isNotEmpty() }.toList()
            // "Spielfilm. - Literaturverfilmung. Großbritannien. 1971": the year of the film, not of the disc.
            val year = field("500").firstNotNullOfOrNull { note -> Regex("\\b(19|20)\\d\\d\\b").findAll(note).map { it.value.toInt() }.firstOrNull { it <= java.time.Year.now().value } }
            val discs = BoxTitle.discs(field("300") + field("245"))
            return listOf("130", "240", "246", "245").flatMap(::field).distinct().map { BoxName(it, year, discs) }
        }
    }
}

/**
 * UPCitemdb, what the shops of the world call it: free and without an account, 100 codes a day and 6 a minute for each
 * phone. The titles come with actors, shops and half words.
 */
class Shops(private val base: HttpUrl = "https://api.upcitemdb.com/prod/trial/lookup".toHttpUrl()) : BoxSource {
    override val name = "UPCitemdb"

    /** Asked too often, it waits its turn and tells [waiting] how long. */
    override suspend fun names(code: String, waiting: (Int) -> Unit): List<BoxName> {
        repeat(3) {
            val answer = withContext(Dispatchers.IO) { ask(code) }
            answer.names?.let { found -> return found.take(3).map { BoxName(it, discs = BoxTitle.discs(listOf(it))) } }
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
     * What to look for: all of it, its parts (a shop may write the actors before the title: "Douglas Rain,frank Miller-2001:
     * Odyssee Weltraum") and then with a word less at one end or the other, the longest first. With one word too many TMDB
     * finds nothing, and with too few it finds others: that is for [fits] to say.
     */
    fun queries(name: String): List<String> {
        val whole = clean(name)
        val parts = whole.split(Regex("\\s*[-–:,/|]\\s*|\\s+-")).map { it.trim() }.filter { it.isNotEmpty() }
        val joined = if (parts.size < 2) emptyList() else listOf(parts.takeLast(2).joinToString(" "), parts.take(2).joinToString(" ")) + parts.sortedByDescending { it.length }
        val words = whole.split(Regex("[^\\p{L}\\p{N}'’.]+")).filter { it.isNotEmpty() }
        val fewer = (words.size - 1 downTo 1).flatMap { n -> listOf(words.take(n), words.takeLast(n)) }.map { it.joinToString(" ") }
        return (listOf(whole) + joined + fewer).filter { q -> q.any { it.isLetterOrDigit() } && (Films.plain(q).length >= 3 || q == whole) && Films.plain(q) !in ARTICLES }
            .distinctBy { Films.plain(it) }.take(MOST)
    }

    /**
     * How well a film called [title] fits the [name] of a box, or null if it is another one: its words have to be in it
     * (little ones aside: "2001: Odyssee im Weltraum" is "2001: Odyssee Weltraum"; of four or more, one may be missing:
     * "Demon Slayer Yaiba Part 2"), and the fewer words are missing or left over the better.
     */
    fun fits(title: String, name: String): Int? {
        val all = Films.plain(name).split(' ').toSet()
        val mine = Films.plain(title).split(' ').filter { it.isNotEmpty() }.toSet()
        val big = mine.filter { it.length > 2 || it.any(Char::isDigit) }.ifEmpty { mine.toList() }
        // One letter wrong, or the end cut off, is still the same word ("Magi…").
        val there = big.count { word -> word in all || word.length > 4 && all.any { it.length > 3 && word.startsWith(it) && word.length - it.length <= 2 } }
        if (big.isEmpty() || there < big.size - big.size / 4) return null
        // A little word the box does not have makes it another title: "La Belle" is not "Belle".
        val little = mine.count { it !in big && it !in all }
        return there * 3 - (big.size - there) * 5 - little - (all.size - mine.size).coerceAtLeast(0)
    }

    /** Which discs the names speak of. */
    fun discs(names: List<String>): Set<Disc> {
        val all = names.joinToString(" ").lowercase()
        return setOfNotNull(
            Disc.UHD.takeIf { Regex("4k|uhd|ultra[ -]?hd").containsMatchIn(all) }, Disc.BLURAY_3D.takeIf { Regex("3d[ -]?blu|blu[ -]?ray[ -]?3d").containsMatchIn(all) },
            Disc.BLURAY.takeIf { Regex("blu[ -]?ray").containsMatchIn(all) },
        ).ifEmpty { setOfNotNull(Disc.DVD.takeIf { "dvd" in all }) }
    }

    /** "3-Movie Collection", "4-Filme Set", "5 Filme": how many films are in the box. */
    private const val COUNTED = "(?<![\\p{L}\\p{N}])([2-9]|[1-9]\\d)[ -]?(?:movies?|films?|filme|pel[ií]culas)(?:[ -]?(?:collection|kollektion|colecci[oó]n|set|pack|box|edition))?(?![\\p{L}\\p{N}])"
    /** What says, in the edition of a box and not in its title, that it has several films: "Guardians of the Galaxy (3-Movie Collection)". */
    val SET = Regex("$COUNTED|trilog(?:ie|y|[ií]a)|quadrilog\\w*|tetralog\\w*", RegexOption.IGNORE_CASE)
    /** "… Trilogie": a box with several films; and "Staffel 2": which season of a series. */
    val SEVERAL = Regex("$COUNTED|trilog(ie|y|[ií]a)|quadrilog\\w*|tetralog\\w*|collection|kollektion|colecci[oó]n|box ?set|\\bbox\\b|komplett\\w*|1-3", RegexOption.IGNORE_CASE)
    /** How many films a box with several has, when it says so: TMDB keeps the whole saga (seven Jurassic Parks), and the box has the first ones. */
    fun howMany(name: String): Int? = when {
        Regex("trilog|1-3", RegexOption.IGNORE_CASE).containsMatchIn(name) -> 3
        Regex("quadrilog|tetralog|1-4", RegexOption.IGNORE_CASE).containsMatchIn(name) -> 4
        else -> Regex(COUNTED, RegexOption.IGNORE_CASE).find(name)?.groupValues?.get(1)?.toInt()
    }

    /** What TMDB adds to the name of a saga, which no box says: "Jurassic Park Filmreihe", "Jurassic Park - Colección". */
    val SAGA = Regex("\\s*-?\\s*(collection|kollektion|filmreihe|reihe|sammlung|colecci[oó]n|saga|anthology)\\b", RegexOption.IGNORE_CASE)
    /** "Part 2": a series sold in pieces. */
    val PIECE = Regex("\\b(?:part|teil|parte|vol(?:ume|umen)?\\.?)\\s*\\d+\\b", RegexOption.IGNORE_CASE)
    val SEASON = Regex("(?:staffel|season|temporada|series)\\s*(\\d+)", RegexOption.IGNORE_CASE)

    private val ARTICLES = setOf("der", "die", "das", "the", "los", "las", "ein", "eine", "una", "and", "und", "von", "for")
    private const val MOST = 14
}

/** One film a box may be: the one of the shelf ([film]) or one TMDB knows ([found]). */
data class BoxOption(val film: Film? = null, val found: Found? = null) {
    val title get() = film?.title ?: found!!.title
    val poster get() = film?.poster ?: found?.poster
    val year get() = film?.year ?: found?.year
}

/**
 * What a box seems to be: how it is called ([box], null if nobody knows its barcode), and which films that may be, the likeliest first.
 * [editions]: all those sold with that barcode, when they are several (the usual one and a steelbook).
 */
data class BoxGuess(val box: BoxName?, val options: List<BoxOption>, val editions: List<BoxName> = emptyList())

/** Finds out which film a barcode, or the words on a cover, belong to. The [sources] are asked in order, until one leads to a film. */
class BoxFinder(private val shelf: () -> List<Film>, private val tmdb: Tmdb, private val sources: List<BoxSource> = listOf(DiscCollection(), WorldShop(), Libraries(), Shops())) {
    suspend fun byCode(code: String, waiting: (Int) -> Unit = {}): BoxGuess {
        var known: BoxName? = null
        var failed: Exception? = null
        for (source in sources) {
            // The usual edition first: with the same barcode there may be a steelbook, that hardly anybody has.
            val names = try {
                // A piece of a series is said beside its edition, since both pieces are the same series.
                source.names(code, waiting).map { n -> BoxTitle.PIECE.find(n.title)?.let { n.copy(edition = listOfNotNull(it.value, n.edition).joinToString(", ")) } ?: n }
                    // And a box with several films may only say so in its edition: then it is part of what it is called.
                    .map { n -> n.edition?.takeIf { !BoxTitle.SEVERAL.containsMatchIn(n.title) }?.let { BoxTitle.SET.find(it) }?.let { n.copy(title = n.title + " " + it.value) } ?: n }
                    .sortedBy { it.edition?.contains(Regex("steel|media ?book", RegexOption.IGNORE_CASE)) == true }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // One that is down does not keep the others from answering.
                AppLog.e("Films", source.name, e)
                failed = e
                continue
            }
            if (names.isEmpty()) continue
            if (known == null) known = names.first()
            for (name in names) options(name).ifEmpty { null }?.let { return BoxGuess(name, it, names.filter { n -> n.exact }.distinctBy { n -> n.copy(page = null) }.takeIf { all -> all.size > 1 }.orEmpty()) }
        }
        if (known == null && failed != null && sources.size == 1) throw failed
        return BoxGuess(known, emptyList())
    }

    /** From the lines read on a cover, the biggest first. */
    suspend fun byWords(lines: List<String>): BoxGuess {
        val cover = Films.plain(lines.joinToString(" "))
        // A film of the shelf whose whole title is on the box; the longest, or "Blade Runner 2049" would be "Blade Runner".
        val mine = open().filter { onCover(it.title, cover) }.sortedByDescending { it.title.length }.take(2)
        val discs = BoxTitle.discs(lines)
        if (mine.isNotEmpty()) return BoxGuess(BoxName("", discs = discs), mine.map { BoxOption(it) })
        val clean = lines.map(BoxTitle::clean).filter { Films.plain(it).length >= 3 }
        val words = clean.map { it.replace(BoxTitle.SEVERAL, " ").trim() }.filter { Films.plain(it).length >= 3 }
        val queries = listOf(words.take(3).joinToString(" "), words.take(2).joinToString(" ")) + words.take(4)
        val several = BoxTitle.SEVERAL.containsMatchIn(lines.joinToString(" "))
        for (query in queries.filter { it.isNotBlank() }.distinct()) {
            // Only what can be read on the box: "Trilogía" alone found five films nobody had heard of.
            val found = (if (several) search(Kind.BOX, query, null) else emptyList()).ifEmpty { search(Kind.FILM, query, null) }.ifEmpty { search(Kind.SERIES, query, null) }
                .filter { f -> f.names.any { onCover(it.replace(BoxTitle.SAGA, ""), cover) } }
            if (found.isNotEmpty()) return BoxGuess(BoxName("", discs = discs), found.map { BoxOption(found = it) }.take(MOST))
        }
        return BoxGuess(BoxName("", discs = discs), emptyList())
    }

    /** Puts the box with [code] on the shelf: its code, edition and discs go to the film he has, or the film is added with them. */
    suspend fun keep(option: BoxOption, box: BoxName?, code: String, store: FilmStore, wanted: Boolean = false): String {
        val mine = option.film
        if (mine != null) {
            AppLog.i("Films", "kept $code: ${mine.title}")
            store.update(mine.id) { it.copy(code = code, edition = box?.edition ?: it.edition, discs = box?.discs.orEmpty().ifEmpty { it.discs }) }
            return mine.id
        }
        val full = tmdb.details(option.found!!.source)
        val many = box?.let { BoxTitle.howMany(it.title) }?.takeIf { it < full.parts.size || it == 3 && full.parts.size == 3 }
        val whole = if (many == null) full else full.copy(title = if (many == 3) full.title.replace("Collection", "Trilogy") else full.title, parts = full.parts.take(many), year = full.year ?: full.parts.first().year)
        val new = (if (whole.parts.isEmpty()) whole else runCatching { tmdb.withPeople(whole) }.getOrDefault(whole)).copy(discs = box?.discs.orEmpty(), edition = box?.edition, code = code, wanted = wanted, added = System.currentTimeMillis())
        store.save(new)
        AppLog.i("Films", "added $code: ${new.title}, ${new.edition ?: "-"}, ${new.discs}")
        return new.id
    }

    /** The boxes that still have no code: one that has another code is another edition. */
    private fun open() = shelf().filter { it.code == null }

    private suspend fun options(box: BoxName): List<BoxOption> {
        val open = open()
        val queries = if (box.exact) listOf(box.title) + BoxTitle.queries(box.title) else BoxTitle.queries(box.title)
        val several = BoxTitle.SEVERAL.containsMatchIn(box.title)
        val season = BoxTitle.SEASON.find(box.title)?.groupValues?.get(1)?.toIntOrNull()
        if (!several && season == null) queries.forEach { query ->
            open.filter { Films.sortKey(it.title) == Films.sortKey(query) && (box.year == null || it.year == null || kotlin.math.abs(it.year - box.year) <= 1) }.ifEmpty { null }?.let { same -> return same.map { BoxOption(it) } }
        }
        if (!tmdb.connected.value) return emptyList()
        val clean = queries.map { it.replace(BoxTitle.SEVERAL, " ").replace(BoxTitle.SEASON, " ").replace(Regex("\\s+"), " ").trim(' ', '-', ':', ',') }.filter { it.isNotEmpty() }.distinct()
        /** The films of [kind] that fit the box, with how well, from the first words that find any. */
        suspend fun fitting(kind: Kind): List<Pair<Found, Int>> {
            for (query in clean) {
                // TMDB gives something for almost anything ("Kirk Douglas"): only what is really in the name of the box.
                search(kind, query, box.year.takeIf { kind == Kind.FILM }).mapNotNull { f ->
                    f.names.mapNotNull { BoxTitle.fits(if (kind == Kind.BOX) it.replace(BoxTitle.SAGA, "") else it, box.title) }.maxOrNull()?.let { fit ->
                        // The year is the best sign there is; and what is sold in parts is a series.
                        f to fit + (if (box.year != null && f.year == box.year) 4 else 0) + (if (kind == Kind.SERIES && BoxTitle.PIECE.containsMatchIn(box.title)) 3 else 0)
                    }
                }.ifEmpty { null }?.let { found -> return found.sortedByDescending { it.second } }
            }
            return emptyList()
        }
        // Films and series together, the one that fits best first: there is a film of 2003 called just "Demon Slayer", which
        // is also in "Demon Slayer: Kimetsu no Yaiba – Part 2" (César, 2026-12-24).
        val best = (if (several) fitting(Kind.BOX).map { Kind.BOX to it } else emptyList())
            .ifEmpty { (if (season != null) emptyList() else fitting(Kind.FILM).map { Kind.FILM to it }) + fitting(Kind.SERIES).take(2).flatMap { seasonsOf(it, box, season) }.map { Kind.SERIES to it } }
            .sortedByDescending { it.second.second }.take(MOST)
        val right = best.map { it.second.first }
        // Those of the shelf first; one film of a box with several counts too.
        val mine = right.flatMap { f ->
            open.filter { film -> film.source != null && (film.source == f.source || f.source.startsWith("tv/") && film.source.startsWith(f.source + "/")) || film.parts.any { Films.plain(it.title) == Films.plain(f.title) } }
        }.distinct()
        return (mine.map { BoxOption(it) } + right.filter { f -> mine.none { it.source == f.source } }.map { BoxOption(found = it) }).take(MOST)
    }

    /**
     * A series and how well it fits: the season the box says, by its number or by its name ("… Swordsmith Village Arc"), and
     * if it says none, the series itself. The name of the season counts as part of the title: TMDB also has, as films, a
     * play and a compilation of nearly every season, with one word more.
     */
    private suspend fun seasonsOf(fit: Pair<Found, Int>, box: BoxName, number: Int?): List<Pair<Found, Int>> {
        val (series, how) = fit
        val seasons = tmdb.seasons(series.source)
        fun whole(season: Found) = season.copy(title = series.title + ": " + season.title, poster = season.poster ?: series.poster)
        val right = if (number != null) seasons.filter { it.source.endsWith("/$number") }.map { whole(it) to how }
        else seasons.filter { !BoxTitle.SEASON.containsMatchIn(it.title) && BoxTitle.fits(it.title, box.title) != null }
            .map { season -> whole(season) to maxOf(how, series.names.mapNotNull { BoxTitle.fits(it + " " + season.title, box.title) }.maxOrNull() ?: how) }
        return right.ifEmpty { listOf(fit) }
    }

    /** What TMDB calls it in German, Spanish, English and the language of the phone, each film once. */
    private suspend fun search(kind: Kind, query: String, year: Int?): List<Found> = coroutineScope {
        val languages = listOf("en-US", "de-DE", "es-ES", Locale.getDefault().toLanguageTag()).distinctBy { it.take(2) }
        val all = languages.map { async { tmdb.search(kind, query, year, it) } }.awaitAll().flatten()
        val found = all.groupBy { it.source }.values.map { same -> same.first().copy(names = same.flatMap { it.names }.distinct()) }
        // The year of a box may be that of its first showing in another country.
        if (found.isEmpty() && year != null) search(kind, query, null) else found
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
    }
}
