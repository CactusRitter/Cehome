package com.cehome.app.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ce.kit.ui.AccentButton
import com.ce.kit.ui.CeBackHeader
import com.ce.kit.ui.SoftButton
import com.ce.kit.ui.TextAction
import com.ce.kit.ui.glass.GlassIconButton
import com.ce.kit.ui.glass.GlassKind
import com.ce.kit.ui.glass.glass
import com.ce.kit.ui.glass.onBackdrop
import com.ce.kit.ui.springClickable
import com.cehome.app.CehomeApp
import com.cehome.app.R
import com.cehome.app.films.BoxCode
import com.cehome.app.films.Disc
import com.cehome.app.films.Film
import com.cehome.app.films.Series
import com.cehome.app.films.episodes
import com.cehome.app.films.isSeries
import kotlinx.coroutines.launch

/** One film: its cover, its stars, which edition the box is and what it is about. */
@Composable
fun FilmPage(app: CehomeApp, id: String, onBack: () -> Unit) {
    val films by app.films.films.collectAsState()
    val now = films.firstOrNull { it.id == id }
    // Deleted: it leaves with what it showed.
    var last by remember(id) { mutableStateOf(now) }
    if (now != null) last = now
    LaunchedEffect(now == null) { if (now == null) onBack() }
    BackHandler(onBack = onBack)
    val film = last ?: return
    val sheet = LocalSheet.current
    val inPanel = LocalInPanel.current
    // Inside a series the name of the series goes below: with both together the title did not fit.
    val series = remember(films, film) { Series.of(films).firstOrNull { it.films.size > 1 && film in it.films } }
    val edit = { sheet.value = { EditFilmSheet(app, film.id) { sheet.value = null } } }
    val content: @Composable () -> Unit = {
        DetailPage(header = {
            CeBackHeader(
                onBack, stringResource(R.string.back), series?.nameOf(film) ?: film.title,
                subtitle = listOfNotNull(series?.name ?: kindOf(film).takeIf { film.isSeries }, film.year?.toString(), film.minutes?.let { length(it) }, film.episodes?.let { pluralStringResource(R.plurals.series_episodes, it, it) }).joinToString(" · ").ifEmpty { null },
                end = { GlassIconButton(Icons.Filled.Edit, stringResource(R.string.film_edit), edit) },
            )
        }) { FilmBody(app, film) }
    }
    if (inPanel) content() else Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } }) { content() }
}

@Composable
private fun FilmBody(app: CehomeApp, film: Film) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val sheet = LocalSheet.current
        val connected by app.tmdb.connected.collectAsState()
        val source = film.source
        // Another cover: the one TMDB likes best is not always the one of the box.
        val change = if (source == null || !connected) Modifier else Modifier.springClickable(role = Role.Button, onClickLabel = stringResource(R.string.film_cover_change), shape = tileShape()) {
            sheet.value = { CoverSheet(app, source, film.poster, { sheet.value = null }) { path -> app.films.update(film.id) { it.copy(poster = path) } } }
        }
        Poster(film.title, film.poster, Modifier.width(168.dp).then(change))
        val discs = film.discs.sorted().map { stringResource(discName(it)) }
        Text(
            (discs + listOfNotNull(film.edition)).joinToString(" · ").ifEmpty { stringResource(R.string.film_no_disc) }, Modifier.padding(horizontal = 12.dp),
            style = MaterialTheme.typography.titleSmall, color = onBackdrop(colors.onSurface), textAlign = TextAlign.Center,
        )
        if (film.code != null || film.languages.isNotEmpty()) SoftButton(stringResource(R.string.film_languages), { sheet.value = { LanguagesSheet(app, film.id) { sheet.value = null } } }, icon = LanguageIcon)
    }
    if (film.wanted) FilmCard {
        Text(stringResource(R.string.film_is_wanted), style = MaterialTheme.typography.bodyMedium)
        AccentButton(stringResource(R.string.film_got_it), { app.films.update(film.id) { it.copy(wanted = false, added = System.currentTimeMillis()) } })
    }
    if (film.parts.isEmpty()) FilmCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.film_your_rating), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Text(film.stars?.let { stringResource(R.string.film_out_of_ten, it) } ?: stringResource(R.string.film_not_rated), style = MaterialTheme.typography.titleSmall, color = if (film.stars == null) colors.onSurfaceVariant else colors.primary)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Stars(film.stars, size = 40.dp) { given -> app.films.update(film.id) { it.copy(stars = given) } }
            Box(Modifier.weight(1f))
            if (film.stars != null) TextAction(stringResource(R.string.remove), { app.films.update(film.id) { it.copy(stars = null) } })
        }
    } else FilmCard {
        Text(stringResource(R.string.film_in_the_box), style = MaterialTheme.typography.titleSmall)
        film.parts.forEachIndexed { i, part ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Poster(part.title, part.poster, Modifier.width(52.dp), small = true)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(part.title, style = MaterialTheme.typography.titleSmall)
                    Text(listOfNotNull(part.year?.toString(), part.minutes?.let { length(it) }, part.directors.joinToString().ifEmpty { null }, part.stars?.let { stringResource(R.string.film_out_of_ten, it) }).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    Stars(part.stars, size = 30.dp) { given -> app.films.update(film.id) { f -> f.copy(parts = f.parts.mapIndexed { n, p -> if (n == i) p.copy(stars = given) else p }) } }
                }
            }
        }
    }
    val info = film.info
    if (film.about != null || info != null && (info.directors + info.cast + info.genres).isNotEmpty()) FilmCard {
        film.about?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant) }
        info?.let {
            Fact(R.string.film_director, it.directors)
            Fact(R.string.film_cast, it.cast)
            Fact(R.string.film_genre, it.genres)
        }
    }
    CodeCard(app, film)
}

/** One line about a film: what it is and the names; nothing if there are none. */
@Composable
private fun Fact(label: Int, names: List<String>) {
    if (names.isEmpty()) return
    Column {
        Text(stringResource(label), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(names.joinToString(), style = MaterialTheme.typography.bodyMedium)
    }
}

/** The barcode of the box: which edition it is exactly. */
@Composable
private fun CodeCard(app: CehomeApp, film: Film) {
    val context = LocalContext.current
    val sheet = LocalSheet.current
    val scope = rememberCoroutineScope()
    FilmCard {
        Text(stringResource(R.string.film_code), style = MaterialTheme.typography.titleSmall)
        val code = film.code
        if (code != null) {
            Text(BoxCode.shown(code), style = MaterialTheme.typography.titleMedium)
            // Badly recognised: the same code again, to choose another film in its place.
            SoftButton(stringResource(R.string.film_code_not_this), {
                val close = { sheet.value = null }
                sheet.value = { BoxSheet(app, code, before = code, onDismiss = close, onOpen = { close() }, onAgain = { close() }, onConnections = close, replacing = film.id) { box ->
                    sheet.value = { AddFilmSheet(app, wanted = film.wanted, code = code, onDismiss = close, onConnections = close, box = box) { app.films.delete(film.id) } }
                } }
            })
            SoftButton(stringResource(R.string.film_code_look_up), {
                // Any search engine knows the barcode of a box; there is no free list of editions to ask.
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=$code"))) }
            })
        } else {
            Text(stringResource(R.string.film_code_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AccentButton(stringResource(R.string.film_scan_short), {
                    scope.launch {
                        when (val seen = scanBox(context)) {
                            is Scan.Code -> app.films.update(film.id) { it.copy(code = seen.code) }
                            Scan.Failed -> sheet.value = { ScanFailedDialog { sheet.value = null } }
                            Scan.Cancelled -> Unit
                        }
                    }
                }, icon = BarcodeIcon)
                SoftButton(stringResource(R.string.film_code_type), { sheet.value = { EditFilmSheet(app, film.id) { sheet.value = null } } })
            }
        }
    }
}

@Composable
internal fun FilmCard(content: @Composable ColumnScope.() -> Unit) {
    val shape = tileShape()
    Column(Modifier.fillMaxWidth().glass(shape, GlassKind.Card).clip(shape).padding(18.dp, 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
}

internal fun discName(disc: Disc): Int = when (disc) {
    Disc.UHD -> R.string.disc_uhd
    Disc.BLURAY -> R.string.disc_bluray
    Disc.BLURAY_3D -> R.string.disc_3d
    Disc.DVD -> R.string.disc_dvd
}

/** "2 h 49 min". */
@Composable
private fun length(minutes: Int): String = if (minutes < 60) stringResource(R.string.film_minutes, minutes) else stringResource(R.string.film_hours, minutes / 60, minutes % 60)
