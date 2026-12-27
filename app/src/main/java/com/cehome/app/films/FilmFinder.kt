package com.cehome.app.films

import com.ce.kit.log.AppLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

/** Looks for the covers and the data that are missing, one film after another, while Cehome is open. */
class FilmFinder(private val store: FilmStore, private val tmdb: Tmdb, private val scope: CoroutineScope) {
    /** How far a search is; [failed] when it had to stop (no connection, or the key is not good any more). */
    data class Progress(val done: Int, val of: Int, val failed: Boolean = false)

    private val _progress = MutableStateFlow<Progress?>(null)
    val progress: StateFlow<Progress?> = _progress.asStateFlow()
    private var job: Job? = null

    /** [quietly]: only what is known to be there (the data of films TMDB already has), not again the covers it did not find. */
    @Synchronized
    fun start(quietly: Boolean = false): Job? {
        if (!tmdb.connected.value || job?.isActive == true) return job
        val missing = store.films.value.filter { val unknown = it.info?.anime == null || it.isSeason && it.info.episodes == null; if (quietly) it.source != null && unknown else lacks(it) || unknown }
        if (missing.isEmpty()) return null
        _progress.value = Progress(0, missing.size)
        return scope.launch {
            var found = 0
            try {
                missing.forEachIndexed { i, film ->
                    val answer = try { tmdb.complete(film) } catch (e: TmdbAnswerException) {
                        if (e.code != 404) throw e
                        // TMDB does not have it any more: not asked again each time.
                        store.update(film.id) { it.copy(info = (it.info ?: FilmInfo()).copy(anime = it.info?.anime ?: false, episodes = 0)) }
                        null
                    }
                    answer?.let { full ->
                        // Only what was looked for: he may be rating it or writing its code meanwhile.
                        store.update(film.id) { now ->
                            now.copy(
                                source = full.source, year = now.year ?: full.year, minutes = now.minutes ?: full.minutes, about = now.about ?: full.about, poster = now.poster ?: full.poster, info = full.info,
                                parts = if (now.parts.isEmpty()) full.parts else now.parts.mapIndexed { n, part ->
                                    full.parts.getOrNull(n)?.let { part.copy(poster = part.poster ?: it.poster, minutes = part.minutes ?: it.minutes, source = it.source, directors = it.directors) } ?: part
                                },
                            )
                        }
                        found++
                    }
                    _progress.value = Progress(i + 1, missing.size)
                }
                _progress.value = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.e("Films", "looking for covers", e)
                _progress.value = _progress.value?.copy(failed = true)
            }
            AppLog.i("Films", "covers: $found of ${missing.size}")
        }.also { job = it }
    }

    companion object {
        /** Without a cover. */
        fun lacks(film: Film) = film.poster == null
    }
}
