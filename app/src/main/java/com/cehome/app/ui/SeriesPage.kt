package com.cehome.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.ce.kit.ui.CeBackHeader
import com.ce.kit.ui.SoftButton
import com.ce.kit.ui.springClickable
import com.ce.kit.ui.glass.onBackdrop
import com.cehome.app.CehomeApp
import com.cehome.app.R
import com.cehome.app.films.Film
import com.cehome.app.films.Series
import com.cehome.app.films.episodes
import com.cehome.app.films.isAnime
import com.cehome.app.films.isSeries

/** A series: its seasons and its films in the order they came out, and below those he would like to have. */
@Composable
fun SeriesPage(app: CehomeApp, key: String, onBack: () -> Unit, onOpen: (String) -> Unit, onAdd: (Series) -> Unit) {
    val films by app.films.films.collectAsState()
    val now = remember(films, key) { Series.of(films).firstOrNull { it.key == key } }
    // Without its last box: it leaves with what it showed.
    var last by remember(key) { mutableStateOf(now) }
    if (now != null) last = now
    LaunchedEffect(now == null) { if (now == null) onBack() }
    BackHandler(onBack = onBack)
    val series = last ?: return
    val content: @Composable () -> Unit = {
        DetailPage(header = {
            CeBackHeader(
                onBack, stringResource(R.string.back), series.name,
                subtitle = listOfNotNull(
                    stringResource(R.string.kind_series), stringResource(R.string.films_anime).takeIf { series.films.any { it.isAnime } },
                    pluralStringResource(R.plurals.series_boxes, series.have.size, series.have.size),
                ).joinToString(" · "),
            )
        }) {
            if (series.have.isNotEmpty()) FilmCard { series.have.forEach { Member(series, it, onOpen) } }
            if (series.wanted.isNotEmpty()) {
                Text(stringResource(R.string.films_wanted), Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelLarge, color = onBackdrop(MaterialTheme.colorScheme.onSurfaceVariant))
                FilmCard {
                    series.wanted.forEach { film ->
                        Member(series, film, onOpen) { SoftButton(stringResource(R.string.film_got_it), { app.films.update(film.id) { it.copy(wanted = false, added = System.currentTimeMillis()) } }) }
                    }
                }
            }
            SoftButton(stringResource(R.string.series_add, series.name), { onAdd(series) }, Modifier.fillMaxWidth(), icon = Icons.Filled.Add)
        }
    }
    if (LocalInPanel.current) content() else Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } }) { content() }
}

/** "Series" or "Film". */
@Composable
internal fun kindOf(film: Film): String = stringResource(if (film.isSeries) R.string.kind_series else R.string.kind_film)

/** One box of the series; [end] takes the place of its stars. */
@Composable
private fun Member(series: Series, film: Film, onOpen: (String) -> Unit, end: (@Composable () -> Unit)? = null) = Row(
    Modifier.fillMaxWidth().springClickable(role = Role.Button, shape = tileShape()) { onOpen(film.id) },
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
) {
    val name = series.nameOf(film)
    Poster(name, film.poster, Modifier.width(52.dp), small = true)
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(name, style = MaterialTheme.typography.titleSmall)
        Text(
            listOfNotNull(kindOf(film), film.episodes?.let { pluralStringResource(R.plurals.series_episodes, it, it) }, film.year?.toString(), discLabel(film.discs).takeIf { !film.wanted }, film.edition?.takeIf { it != name }).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (end != null) end() else film.rating?.let { Text("★ $it", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) }
}
