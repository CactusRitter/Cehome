package com.cehome.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.ce.kit.log.AppLog
import com.ce.kit.ui.SegmentedControl
import com.ce.kit.ui.SelectableChip
import com.ce.kit.ui.SoftButton
import com.ce.kit.ui.TextAction
import com.cehome.app.CehomeApp
import com.cehome.app.R
import com.cehome.app.films.Disc
import com.cehome.app.films.DiscLanguages
import com.cehome.app.films.Film
import com.cehome.app.films.LanguageFinder
import com.cehome.app.films.Languages
import com.cehome.app.films.Track
import kotlinx.coroutines.CancellationException

/** What can be heard and read on each disc of a box, one disc at a time (César chose this one of three, 2026-12-27); it can be corrected by hand. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LanguagesSheet(app: CehomeApp, id: String, onDismiss: () -> Unit) {
    val films by app.films.films.collectAsState()
    val film = films.firstOrNull { it.id == id } ?: return
    var chosen by remember { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf(false) }
    // Each number is one time it is asked: the first by itself, if nobody has yet.
    var ask by remember { mutableIntStateOf(if (LanguageFinder.lacks(film)) 1 else 0) }
    var asking by remember { mutableStateOf(ask > 0) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(ask) {
        if (ask == 0) return@LaunchedEffect
        asking = true; failed = false
        try {
            app.languageFinder.ask(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.e("Films", "languages of ${film.code}", e)
            failed = true
        }
        asking = false
    }
    val locales = LocalConfiguration.current.locales
    val mine = remember(locales) { Languages.mine((0 until locales.size()).map { locales[it].language }) }
    FilmSheet(stringResource(R.string.film_languages), onDismiss) {
        val discs = film.languages.ifEmpty { if (editing) listOf(DiscLanguages()) else emptyList() }
        val now = chosen.coerceIn(0, maxOf(0, discs.size - 1))
        if (discs.size > 1) {
            val names = discs.map { it.disc ?: mainDisc(film) }
            // The names of some boxes are long ("Redux-Fassung 4K UHD"): they do not fit side by side.
            if (names.size <= 3 && names.all { it.length <= 12 }) SegmentedControl(names, now, { chosen = it })
            else FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { names.forEachIndexed { i, name -> SelectableChip(name, i == now, { chosen = i }) } }
        }
        val disc = discs.getOrNull(now)
        when {
            disc == null -> {
                Note(stringResource(if (asking) R.string.film_languages_looking else if (failed) R.string.film_languages_failed else R.string.film_languages_unknown), error = failed && !asking)
                if (!asking) {
                    if (film.code != null) SoftButton(stringResource(R.string.film_languages_retry), { ask++ })
                    SoftButton(stringResource(R.string.film_languages_by_hand), { editing = true })
                }
            }
            editing -> Editor(disc, mine) { new ->
                // Said by him: nobody is asked again for this code.
                app.films.update(id) { f -> f.copy(languages = discs.mapIndexed { i, old -> if (i == now) new else old }, languagesOf = f.code) }
            }
            else -> Contents(disc, mine)
        }
        if (disc != null) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextAction(stringResource(if (editing) R.string.done else R.string.film_languages_correct), { editing = !editing })
        }
    }
}

/** The disc that has no name of its own on the page of the box: the best one. */
@Composable
private fun mainDisc(film: Film): String = stringResource(discName(film.discs.minOrNull() ?: Disc.UHD))

@Composable
private fun ColumnScope.Contents(disc: DiscLanguages, mine: List<String>) {
    val type = MaterialTheme.typography
    val colors = MaterialTheme.colorScheme
    Text(stringResource(R.string.film_audio), style = type.titleSmall, color = colors.primary)
    if (disc.audio.isEmpty()) Note(stringResource(R.string.film_audio_unknown)) else {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Languages.heard(disc, mine).forEach { track ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val name = languageName(track.language)
                    Text(if (track.described) stringResource(R.string.film_audio_described, name) else name, Modifier.weight(1f).alignByBaseline(), style = type.bodyLarge, fontWeight = if (track.language in mine && !track.described) FontWeight.SemiBold else null)
                    // A language may have several tracks (Atmos, DTS-HD, the mix of its day): one below another.
                    if (track.sounds.isNotEmpty()) Column(Modifier.alignByBaseline(), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        track.sounds.forEach { Text(it, style = type.bodyMedium, color = colors.onSurfaceVariant) }
                    }
                }
            }
        }
    }
    if (disc.subtitles.isNotEmpty()) {
        Text(stringResource(R.string.film_subtitles), Modifier.padding(top = 8.dp), style = type.titleSmall, color = colors.primary)
        val all = Languages.read(disc, mine).mapIndexed { i, one -> one to languageName(one, start = i == 0) }
        Text(buildAnnotatedString {
            all.forEachIndexed { i, (language, name) ->
                if (i > 0) append(", ")
                if (language in mine) withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(name) } else append(name)
            }
        }, style = type.bodyLarge)
    }
}

/** Which languages the disc has, touching them: his, those it already has and the usual ones. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Editor(disc: DiscLanguages, mine: List<String>, onChange: (DiscLanguages) -> Unit) {
    val offered = remember(mine) { (mine + USUAL + disc.audio.map { it.language } + disc.subtitles).distinct() }
    val spoken = disc.audio.map { it.language }
    listOf(true, false).forEach { audio ->
        Text(stringResource(if (audio) R.string.film_audio else R.string.film_subtitles), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            offered.forEach { one ->
                val on = one in if (audio) spoken else disc.subtitles
                SelectableChip(languageName(one), on, {
                    onChange(
                        if (audio) disc.copy(audio = if (on) disc.audio.filter { it.language != one } else disc.audio + Track(one))
                        else disc.copy(subtitles = if (on) disc.subtitles - one else disc.subtitles + one),
                    )
                }, role = Role.Checkbox)
            }
        }
    }
}

private val USUAL = listOf("fr", "it", "ja")

@Composable
private fun languageName(language: String, start: Boolean = true): String {
    val phone = LocalConfiguration.current.locales[0]
    return Languages.nameOf(language, phone).let { name -> if (start) name.replaceFirstChar { it.titlecase(phone) } else name }
}
