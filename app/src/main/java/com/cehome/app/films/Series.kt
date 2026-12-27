package com.cehome.app.films

/** Where TMDB keeps the series this box is of ("tv/85937"), whatever its season; null for a film. */
val Film.seriesKey: String? get() = source?.split('/')?.takeIf { it.size >= 2 && it[0] == Kind.SERIES.path }?.let { "${it[0]}/${it[1]}" }
val Film.isSeries: Boolean get() = seriesKey != null

/** Whether it is one season, whose episodes can be counted; not a piece of it ("Part 1"): TMDB does not know where it is cut. */
val Film.isSeason: Boolean get() = isSeries && source!!.count { it == '/' } == 2

/** The episodes of the season in the box, if they are known. */
val Film.episodes: Int? get() = info?.episodes?.takeIf { it > 0 && isSeason && edition?.let(BoxTitle.PIECE::containsMatchIn) != true }

/** What César says, or else what TMDB does (Japanese animation). */
val Film.isAnime: Boolean get() = anime ?: info?.anime ?: false

/** A series with its boxes in the order they came out: its seasons and the films that go with it, those he has and those he wants. */
data class Series(val key: String, val title: String, val name: String, val films: List<Film>) {
    val have get() = films.filter { !it.wanted }
    val wanted get() = films.filter { it.wanted }

    /** How [film] is called inside the series, without the name of the series; a piece of a season, by its edition ("Part 1"). */
    fun nameOf(film: Film): String {
        val words = Films.plain(title).split(' ')
        val own = WORD.findAll(film.title).take(words.size).toList()
        if (own.map { Films.plain(it.value) } != words) return film.title
        return film.title.substring(own.last().range.last + 1).trimStart { !it.isLetterOrDigit() }.ifEmpty { film.edition ?: film.title }
    }

    companion object {
        private val WORD = Regex("[\\p{L}\\p{N}]+")

        /** [Film.series] of a film that goes on its own although its title says otherwise. */
        const val NONE = "-"

        /**
         * The series of the shelf, also those with one box. A film goes with one when César says so or, by itself, when its
         * title starts with the whole name of the series and says something more; for a name of one word both have to be
         * anime ("Naruto the Movie"), or the film "Dune: Part Two" would go with any series called "Dune".
         */
        fun of(films: List<Film>): List<Series> {
            val boxes = films.filter { it.isSeries }.groupBy { it.seriesKey!! }
            val titles = boxes.mapValues { (_, own) -> titleOf(own) }
            val others = films.filter { !it.isSeries }.groupBy { film ->
                if (film.series != null) film.series.takeIf { it in boxes } else {
                    val title = Films.plain(film.title)
                    titles.filter { (key, name) ->
                        val plain = Films.plain(name)
                        plain.isNotEmpty() && title.startsWith("$plain ") && (' ' in plain || film.isAnime && boxes.getValue(key).any { it.isAnime })
                    }.maxByOrNull { it.value.length }?.key
                }
            }
            val order = compareBy<Film> { it.year ?: Int.MAX_VALUE }.thenBy { it.source?.split('/')?.getOrNull(2)?.toIntOrNull() ?: 0 }.thenBy { it.edition.orEmpty() }.thenBy { it.title }
            return boxes.map { (key, own) ->
                val title = titles.getValue(key)
                // "Demon Slayer: Kimetsu no Yaiba" is just "Demon Slayer", unless there is another "Star Trek: …".
                val short = title.substringBefore(": ")
                Series(key, title, if (titles.any { (k, t) -> k != key && Films.plain(t.substringBefore(": ")) == Films.plain(short) }) title else short, (own + others[key].orEmpty()).sortedWith(order))
            }
        }

        private fun titleOf(boxes: List<Film>): String = boxes.firstNotNullOfOrNull { it.info?.series }
            ?: boxes.firstOrNull { it.source!!.count { c -> c == '/' } == 1 }?.title
            ?: boxes.first().title.let { if (": " in it) it.substringBeforeLast(": ") else it }
    }
}

/** One place on the shelf: a box, or a [series] with those of its boxes that are shown. */
data class ShelfItem(val films: List<Film>, val series: Series? = null) {
    val id get() = series?.key ?: films.first().id
    val title get() = series?.name ?: films.first().title
    val poster get() = films.firstNotNullOfOrNull { it.poster }
    val discs get() = films.flatMap { it.discs }.toSet()
    val year get() = films.mapNotNull { it.year }.minOrNull()
    val added get() = films.maxOf { it.added }
    val rating get() = films.mapNotNull { it.rating }.takeIf { it.isNotEmpty() }?.average()?.let { Math.round(it).toInt() }
}

/** What the shelf shows. */
enum class FilmFilter { ALL, FILMS, SERIES, ANIME, WANTED }

/** The best disc of the box. */
enum class FilmFormat {
    ANY, UHD, BLURAY, THREE_D;

    fun accepts(film: Film) = when (this) {
        ANY -> true
        UHD -> Disc.UHD in film.discs
        // What its cover says: a 4K box brings the Blu-ray too almost always.
        BLURAY -> Disc.BLURAY in film.discs && Disc.UHD !in film.discs
        THREE_D -> Disc.BLURAY_3D in film.discs
    }
}

/** What to show of the shelf. */
data class ShelfView(val filter: FilmFilter = FilmFilter.ALL, val format: FilmFormat = FilmFormat.ANY, val query: String = "", val order: FilmOrder = FilmOrder.TITLE)
