package com.cehome.app.films

import android.text.Html
import com.ce.kit.log.AppLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException

/** One sound of a disc: its [language] (a tag, "es" or "es-419"; what the page says if it is not known), how it sounds ("DTS-HD MA 5.1") and whether it tells what is seen, for the blind. */
data class Track(val language: String, val sound: String? = null, val described: Boolean = false)

/** A language that can be heard, with all its [sounds], in the order the page gives them (the best one first). */
data class Heard(val language: String, val sounds: List<String> = emptyList(), val described: Boolean = false)

/** What can be heard and read on a [disc] of a box ("Blu-ray"; null for the main one, or if the box does not tell them apart). */
data class DiscLanguages(val disc: String? = null, val audio: List<Track> = emptyList(), val subtitles: List<String> = emptyList())

object Languages {
    /** "español latinoamericano", in the language of the phone. */
    fun nameOf(language: String, phone: Locale = Locale.getDefault()): String = if (TAG.matches(language)) Locale.forLanguageTag(language).getDisplayName(phone) else language

    /** Those of the phone and those Cehome speaks: what César wants to know first. */
    fun mine(phone: List<String>): List<String> = (phone + listOf("es", "en", "de")).distinct()

    /**
     * What can be heard on a disc, each language once with all its sounds, those of [mine] first. "Dolby Atmos" and "Dolby
     * TrueHD 7.1" stay apart, as in the menu of the disc (César's "Across the Spider-Verse").
     */
    fun heard(disc: DiscLanguages, mine: List<String>): List<Heard> = disc.audio.groupBy { it.language to it.described }
        .map { (one, tracks) -> Heard(one.first, tracks.mapNotNull { it.sound }.map(::soundName).distinct(), one.second) }.sortedBy { rank(it.language, mine) + if (it.described) 1000 else 0 }

    fun read(disc: DiscLanguages, mine: List<String>): List<String> = disc.subtitles.distinct().sortedBy { rank(it, mine) }

    private fun rank(language: String, mine: List<String>) = mine.indexOf(language).let { if (it < 0) mine.size else it }

    /** "DTS-HD MA 5.1" and "DD 5.1", as people say them. */
    fun soundName(sound: String): String = sound.replace("DTS-HD MA", "DTS-HD").replace(Regex("\\bDD\\b"), "Dolby Digital")

    /** The page of an edition in bluray-disc.de: "Sprachen:" with one sound in each line and "Untertitel:" with commas, disc by disc. */
    fun readCollection(html: String): List<DiscLanguages> {
        val audio = blocks(html, "Sprachen").mapValues { (_, lines) -> lines.mapNotNull(::track).distinct() }
        val subtitles = blocks(html, "Untertitel").mapValues { (_, lines) -> lines.flatMap { it.split(',') }.map(String::trim).filter { it.isNotEmpty() }.map { tag(it, GERMAN) }.distinct() }
        val general = subtitles[null].orEmpty().takeIf { null !in audio }.orEmpty()
        return (audio.keys + subtitles.keys.filter { it != null || general.isEmpty() }).distinct()
            // Subtitles said once for all the discs are those of each one.
            .map { disc -> DiscLanguages(disc, audio[disc].orEmpty(), subtitles[disc] ?: general) }.filter { it.audio.isNotEmpty() || it.subtitles.isNotEmpty() }
    }

    /** The page of a box in iMusic: the names in English, without the sound. */
    fun readShop(html: String): List<DiscLanguages> {
        fun row(name: String) = Regex("<td>\\s*$name\\s*</td>\\s*<td>(.*?)</td>", RegexOption.DOT_MATCHES_ALL).find(html)?.groupValues?.get(1).orEmpty()
        fun names(cell: String) = Regex("<span[^>]*>([^<]+)</span>").findAll(cell).map { tag(it.groupValues[1].trim(), ENGLISH) }.distinct().toList()
        // "Original language" is what it writes when it does not know: no language is taken from it.
        val audio = names(row("Language"))
        val one = DiscLanguages(null, audio.map { Track(it) }, names(row("Subtitles")))
        return if (one.audio.isEmpty() && one.subtitles.isEmpty()) emptyList() else listOf(one)
    }

    /** The lines of [title], under the disc each one is of. */
    private fun blocks(html: String, title: String): Map<String?, List<String>> {
        val text = Regex("$title:</div>\\s*<div class=\"val\">(.*?)</div>", RegexOption.DOT_MATCHES_ALL).find(html)?.groupValues?.get(1) ?: return emptyMap()
        val found = linkedMapOf<String?, MutableList<String>>()
        var disc: String? = null
        Html.fromHtml(text, 0).toString().lines().map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
            // The main disc is sometimes said ("4K UHD:") and sometimes not.
            if (line.endsWith(':')) disc = line.dropLast(1).trim().takeIf { it != "4K UHD" } else found.getOrPut(disc) { mutableListOf() } += line
        }
        return found
    }

    /** "Englisch (Hörfilmfassung) DD 5.1". */
    private fun track(line: String): Track? {
        val at = SOUND.find(line)?.range?.first ?: line.length
        val name = line.take(at).trim().ifEmpty { return null }
        return Track(tag(name, GERMAN), line.drop(at).replace(Regex("\\([^)]*\\)"), "").trim().ifEmpty { null }, line.contains("Hörfilm", true))
    }

    /** The tag of a language by its [names]; what is between brackets only matters for Chinese. */
    private fun tag(name: String, names: Map<String, String>): String {
        val whole = name.trim().lowercase()
        val bare = whole.replace(Regex("\\([^)]*\\)"), " ").substringBefore(" für ").substringBefore("- hg").replace(Regex("\\s+"), " ").trim()
        return names[whole] ?: names[bare] ?: name.trim()
    }

    private fun namesIn(language: Locale) = Locale.getISOLanguages().filter { it.length == 2 }.associateBy { Locale.forLanguageTag(it).getDisplayLanguage(language).lowercase() }
    private val GERMAN by lazy {
        namesIn(Locale.GERMAN) + mapOf(
            "brasilianisches portugiesisch" to "pt-BR", "kanadisches französisch" to "fr-CA", "lateinamerikanisches spanisch" to "es-419", "kastilisches spanisch" to "es", "flämisch" to "nl-BE",
            "mandarin" to "zh", "kantonesisch" to "yue", "chinesisch (traditionell)" to "zh-Hant", "chinesisch (vereinfacht)" to "zh-Hans",
        )
    }
    private val ENGLISH by lazy { namesIn(Locale.ENGLISH) }
    private val SOUND = Regex("\\b(DD|DTS|Dolby|L?PCM|AAC|Auro|MPEG|FLAC|Mono|Stereo)\\b", RegexOption.IGNORE_CASE)
    private val TAG = Regex("[a-z]{2,3}(-[A-Za-z0-9]{2,4})?")

    // --- JSON ---

    fun toJson(all: List<DiscLanguages>): JSONArray = JSONArray(all.map { d ->
        JSONObject().putOpt("disc", d.disc).put("audio", JSONArray(d.audio.map { JSONObject().put("language", it.language).putOpt("sound", it.sound).apply { if (it.described) put("described", true) } })).put("subtitles", JSONArray(d.subtitles))
    })

    fun fromJson(all: JSONArray?): List<DiscLanguages> = all.objects().map { d ->
        DiscLanguages(d.text("disc"), d.optJSONArray("audio").objects().mapNotNull { t -> t.text("language")?.let { Track(it, t.text("sound"), t.optBoolean("described")) } }, d.optJSONArray("subtitles").texts())
    }
}

/** Finds out the languages of the boxes by their barcode, each one once, slowly and while Cehome is open. */
class LanguageFinder(private val store: FilmStore, private val scope: CoroutineScope, private val collection: DiscCollection = DiscCollection(), private val shop: WorldShop = WorldShop(), private val pause: Long = 4000) {
    private var job: Job? = null

    /** Those of the edition with [code]; if several share it, the one called [edition], or the usual one. Empty if nobody says. */
    suspend fun find(code: String, edition: String? = null, page: String? = null): List<DiscLanguages> {
        var failed: Exception? = null
        try {
            val address = page ?: collection.names(code).let { all ->
                all.firstOrNull { edition != null && it.edition != null && it.edition in edition } ?: all.minByOrNull { if (it.edition?.contains(Regex("steel|media ?book", RegexOption.IGNORE_CASE)) == true) 1 else 0 }
            }?.page
            address?.let { collection.languages(it) }?.ifEmpty { null }?.let { return it }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed = e
        }
        return shop.languages(code).ifEmpty { if (failed != null) throw failed else emptyList() }
    }

    /** Asks for the box [id] now; false if nobody says. */
    suspend fun ask(id: String): Boolean {
        val film = store.film(id) ?: return false
        val code = film.code ?: return false
        val found = find(code, film.edition)
        // The code may have been changed meanwhile; and what he wrote is not lost because nobody else knows.
        store.update(id) { if (it.code != code) it else it.copy(languages = found.ifEmpty { it.languages }, languagesOf = code) }
        return found.isNotEmpty()
    }

    @Synchronized
    fun start(): Job? {
        if (job?.isActive == true) return job
        if (store.films.value.none(::lacks)) return null
        return scope.launch {
            var found = 0
            var failures = 0
            val tried = mutableSetOf<String>()
            // One by one as the shelf is then: a box scanned meanwhile gets its turn too.
            while (true) {
                val film = store.films.value.firstOrNull { lacks(it) && it.id !in tried } ?: break
                if (tried.isNotEmpty()) delay(pause)
                tried += film.id
                try {
                    if (ask(film.id)) found++
                    failures = 0
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLog.e("Films", "languages of ${film.code}", e)
                    // No connection, or they are down: another day.
                    if (++failures == 3) break
                }
            }
            AppLog.i("Films", "languages: $found of ${tried.size}")
        }.also { job = it }
    }

    companion object {
        fun lacks(film: Film) = film.code != null && film.languagesOf != film.code
    }
}
