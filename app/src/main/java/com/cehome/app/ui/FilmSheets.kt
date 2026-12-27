package com.cehome.app.ui

import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.layout.PaddingValues
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ce.kit.ui.AccentButton
import com.ce.kit.ui.CeReveal
import com.ce.kit.ui.CeSwap
import com.ce.kit.ui.GlassDialog
import com.ce.kit.ui.GlassSheet
import com.ce.kit.ui.GlassTextField
import com.ce.kit.ui.PlainIconButton
import com.ce.kit.ui.SegmentedControl
import com.ce.kit.ui.SelectableChip
import com.ce.kit.ui.SoftButton
import com.ce.kit.ui.rememberGlassSheetController
import com.ce.kit.ui.springClickable
import com.cehome.app.CehomeApp
import com.cehome.app.R
import com.cehome.app.films.BadKeyException
import com.cehome.app.films.BoxCode
import com.cehome.app.films.BoxName
import com.cehome.app.films.BoxTitle
import com.cehome.app.films.Disc
import com.cehome.app.films.Film
import com.cehome.app.films.FilmPart
import com.cehome.app.films.Films
import com.cehome.app.films.Series
import com.cehome.app.films.isAnime
import com.cehome.app.films.isSeries
import com.cehome.app.films.Found
import com.cehome.app.films.Kind
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

// The sheets of the shelf: adding a film (looked for in TMDB or by hand), editing one, and what to do with a barcode.

/** What the scanner of Google Play services brought back. */
sealed interface Scan {
    data class Code(val code: String) : Scan
    data object Cancelled : Scan
    data object Failed : Scan
}

/**
 * Opens the scanner (its own screen, so Cehome does not need the camera) for the barcode of a box. American codes (UPC, 12
 * digits) are not asked for: seen from the side, a European one was read as one of those, without its first digit.
 */
suspend fun scanBox(context: Context): Scan = suspendCancellableCoroutine { waiting ->
    val options = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8).enableAutoZoom().build()
    runCatching {
        GmsBarcodeScanning.getClient(context, options).startScan()
            .addOnSuccessListener { seen -> waiting.resume(seen.rawValue?.let(BoxCode::clean)?.let { Scan.Code(it) } ?: Scan.Failed) }
            .addOnCanceledListener { waiting.resume(Scan.Cancelled) }
            .addOnFailureListener { com.ce.kit.log.AppLog.e("Films", "scanner", it); waiting.resume(Scan.Failed) }
    }.onFailure { com.ce.kit.log.AppLog.e("Films", "scanner", it); waiting.resume(Scan.Failed) }
}

/** Asks Google Play services beforehand for the scanner and the reader of covers: they are downloaded the first time, and until then they do not work. */
fun prepareScanner(context: Context) {
    runCatching { ModuleInstall.getClient(context).installModules(ModuleInstallRequest.newBuilder().addApi(GmsBarcodeScanning.getClient(context)).addApi(TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)).build()) }
}

@Composable
fun ScanFailedDialog(onDismiss: () -> Unit) = GlassDialog(
    visible = true, title = stringResource(R.string.film_scan_failed), message = stringResource(R.string.film_scan_failed_body),
    confirmLabel = null, onConfirm = {}, onDismiss = onDismiss, dismissLabel = stringResource(R.string.done),
)

/** The films without a barcode, to choose which one [code] belongs to. */
@Composable
fun GiveCodeSheet(app: CehomeApp, code: String, onDismiss: () -> Unit, onGiven: (String) -> Unit) {
    val films by app.films.films.collectAsState()
    var query by remember { mutableStateOf("") }
    FilmSheet(stringResource(R.string.film_box_shelf), onDismiss) {
        GlassTextField(query, { query = it }, placeholder = stringResource(R.string.film_search_shelf), singleLine = true)
        val without = films.filter { it.code == null && !it.wanted && Films.matches(it, query) }.sortedBy { Films.sortKey(it.title) }
        if (without.isEmpty()) Note(stringResource(R.string.film_none_found))
        without.forEach { film ->
            FoundRow(film.title, film.poster, listOfNotNull(film.year?.toString(), discLabel(film.discs)).joinToString(" · ")) { app.films.update(film.id) { it.copy(code = code) }; onGiven(film.id) }
        }
    }
}

@Composable
internal fun FilmSheet(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) = GlassSheet(onDismissed = onDismiss, paneTitle = title, expandable = true) {
    Column(Modifier.padding(horizontal = 20.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        content()
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
internal fun Note(text: String, error: Boolean = false) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)

/** One film of a list: small cover, title and a line below. */
@Composable
internal fun FoundRow(title: String, poster: String?, below: String, mine: String? = null, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().springClickable(role = Role.Button, shape = tileShape(), onClick = onClick).padding(vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
) {
    Poster(title, poster, Modifier.width(44.dp), small = true)
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (below.isNotEmpty()) Note(below)
        if (mine != null) Text(mine, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
    }
}

/** Adding a film (to a [series], if it was asked for from its page): looked for in TMDB (or written by hand) and then which discs and edition (those of its [box], if it was scanned) and whether he has it. */
@Composable
fun AddFilmSheet(app: CehomeApp, wanted: Boolean, code: String?, onDismiss: () -> Unit, onConnections: () -> Unit, box: BoxName? = null, series: Series? = null, onSaved: (String) -> Unit) {
    val connected by app.tmdb.connected.collectAsState()
    var kind by remember { mutableStateOf(Kind.FILM) }
    var text by remember { mutableStateOf(series?.name.orEmpty()) }
    // The series whose seasons are shown, and the film being filled in.
    var chosen by remember { mutableStateOf<Found?>(null) }
    var draft by remember { mutableStateOf<Film?>(null) }
    var parts by remember { mutableStateOf(emptyList<FilmPart>()) }
    var problem by remember { mutableStateOf<Int?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val controller = rememberGlassSheetController()
    val blank = Film(title = "", discs = box?.discs.orEmpty().ifEmpty { setOf(Disc.UHD, Disc.BLURAY) }, edition = box?.edition, wanted = wanted, code = code)

    fun open(found: Found) {
        if (busy) return
        busy = true
        problem = null
        scope.launch {
            try {
                val full = app.tmdb.details(found.source)
                parts = full.parts
                // A trilogy: the first three are chosen, and the others can still be added.
                val many = BoxTitle.howMany(text) ?: box?.let { BoxTitle.howMany(it.title) }
                draft = full.copy(parts = if (many != null) full.parts.take(many) else full.parts, discs = blank.discs, edition = blank.edition, wanted = wanted, code = code)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                problem = problemOf(e)
            } finally {
                busy = false
            }
        }
    }

    val title = stringResource(R.string.film_add)
    GlassSheet(onDismissed = onDismiss, controller = controller, paneTitle = title, expandable = true) {
        CeSwap(draft != null) { filling ->
            Column(Modifier.padding(horizontal = 20.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                val film = draft
                if (filling && film != null) {
                    FilmForm(app, film, parts) { draft = it }
                    Row(Modifier.fillMaxWidth()) {
                        SoftButton(stringResource(R.string.back), { draft = null })
                        Spacer(Modifier.weight(1f))
                        AccentButton(stringResource(R.string.save), {
                            val new = film.tidy().copy(added = System.currentTimeMillis())
                            // Added from the page of a series, it goes with it whatever it is called.
                            val done = if (series == null || new.series != null || new.isSeries || Series.of(app.films.films.value + new).any { it.key == series.key && new in it.films }) new else new.copy(series = series.key)
                            app.films.save(done)
                            app.filmFinder.start()
                            onSaved(done.id)
                            controller.close()
                        }, enabled = film.title.isNotBlank())
                    }
                } else if (!filling) SearchTmdb(app, connected, kind, { kind = it; chosen = null }, text, { text = it; chosen = null }, chosen, { chosen = it }, busy, problem, { problem = it }, onConnections, ::open) {
                    parts = emptyList()
                    draft = blank.copy(title = text.trim())
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

private fun problemOf(e: Exception): Int = if (e is BadKeyException) R.string.tmdb_bad_key else R.string.tmdb_no_answer

@Composable
private fun ColumnScope.SearchTmdb(
    app: CehomeApp, connected: Boolean, kind: Kind, onKind: (Kind) -> Unit, text: String, onText: (String) -> Unit, series: Found?, onSeries: (Found) -> Unit,
    busy: Boolean, problem: Int?, onProblem: (Int?) -> Unit, onConnections: () -> Unit, onOpen: (Found) -> Unit, onByHand: () -> Unit,
) {
    val shelf by app.films.films.collectAsState()
    var found by remember { mutableStateOf(emptyList<Found>()) }
    var searched by remember { mutableStateOf("") }
    if (connected) SegmentedControl(listOf(stringResource(R.string.kind_film), stringResource(R.string.kind_series), stringResource(R.string.kind_box)), kind.ordinal, { onKind(Kind.entries[it]) })
    GlassTextField(text, onText, Modifier.focusRequester(rememberFocus()), placeholder = stringResource(R.string.film_title), singleLine = true)
    LaunchedEffect(kind, text, connected, series) {
        val asked = text.trim()
        if (!connected || series == null && asked.length < 2) { found = emptyList(); searched = ""; return@LaunchedEffect }
        // While he is still typing nothing is asked.
        if (series == null) delay(450)
        onProblem(null)
        try {
            found = if (series != null) app.tmdb.seasons(series.source) else if (kind == Kind.FILM) app.tmdb.searchFilms(asked) else app.tmdb.search(kind, asked)
            searched = asked
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            found = emptyList()
            onProblem(problemOf(e))
        }
    }
    if (!connected) {
        Note(stringResource(R.string.films_covers_connect))
        SoftButton(stringResource(R.string.films_covers_connect_button), onConnections)
    }
    if (problem != null) Note(stringResource(problem), error = true)
    if (busy) Note(stringResource(R.string.loading))
    if (series != null) FoundRow(series.title, series.poster, stringResource(R.string.series_whole)) { onOpen(series) }
    found.forEach { one ->
        val here = shelf.firstOrNull { it.source == one.source }
        val mine = when {
            here == null -> null
            here.wanted -> stringResource(R.string.film_already_wanted)
            else -> listOfNotNull(stringResource(R.string.film_already_here), discLabel(here.discs)).joinToString(" · ")
        }
        FoundRow(one.title, one.poster, if (one.source.startsWith("collection/")) stringResource(R.string.kind_box_body) else one.year?.toString().orEmpty(), mine) { if (kind == Kind.SERIES && series == null) onSeries(one) else onOpen(one) }
    }
    if (connected && found.isEmpty() && searched.isNotEmpty() && searched == text.trim() && problem == null) Note(stringResource(R.string.film_none_found))
    CeReveal(text.isNotBlank()) { SoftButton(stringResource(R.string.film_by_hand, text.trim()), onByHand) }
}

/** Editing a film that is already there. */
@Composable
fun EditFilmSheet(app: CehomeApp, id: String, onDismiss: () -> Unit) {
    val before = remember { app.films.film(id) } ?: return
    var film by remember { mutableStateOf(before) }
    var deleting by remember { mutableStateOf(false) }
    val controller = rememberGlassSheetController()
    val title = stringResource(R.string.film_edit)
    GlassSheet(onDismissed = onDismiss, controller = controller, paneTitle = title, expandable = true) {
        Column(Modifier.padding(horizontal = 20.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            FilmForm(app, film, before.parts) { film = it }
            Row(Modifier.fillMaxWidth()) {
                SoftButton(stringResource(R.string.film_delete), { deleting = true }, contentColor = MaterialTheme.colorScheme.error)
                Spacer(Modifier.weight(1f))
                AccentButton(stringResource(R.string.save), {
                    val done = film.tidy()
                    // Only what is written here: its cover may have arrived meanwhile.
                    app.films.update(id) { it.copy(title = done.title, year = done.year, discs = done.discs, code = done.code, edition = done.edition, wanted = done.wanted, parts = done.parts, anime = done.anime, series = done.series) }
                    app.filmFinder.start()
                    controller.close()
                }, enabled = film.title.isNotBlank())
            }
            Spacer(Modifier.height(16.dp))
        }
    }
    GlassDialog(
        visible = deleting, title = stringResource(R.string.film_delete_title, before.title), message = stringResource(R.string.film_delete_body),
        confirmLabel = stringResource(R.string.film_delete), onConfirm = { deleting = false; app.films.delete(id); controller.close() }, onDismiss = { deleting = false }, destructive = true,
    )
}

/** What was typed, without loose spaces and with only the digits of the barcode. */
private fun Film.tidy() = copy(title = title.trim(), edition = edition?.trim()?.ifEmpty { null }, code = code?.let(BoxCode::clean))

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilmForm(app: CehomeApp, film: Film, allParts: List<FilmPart>, onChange: (Film) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var scanFailed by remember { mutableStateOf(false) }
    SegmentedControl(listOf(stringResource(R.string.film_have), stringResource(R.string.film_want)), if (film.wanted) 1 else 0, { onChange(film.copy(wanted = it == 1)) })
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (film.poster != null) Poster(film.title, film.poster, Modifier.width(64.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassTextField(film.title, { onChange(film.copy(title = it)) }, label = stringResource(R.string.film_title), singleLine = true)
            GlassTextField(film.year?.toString().orEmpty(), { onChange(film.copy(year = it.filter(Char::isDigit).take(4).toIntOrNull())) }, label = stringResource(R.string.film_year), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        }
    }
    Text(stringResource(R.string.film_discs), style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Disc.entries.forEach { disc ->
            val on = disc in film.discs
            SelectableChip(stringResource(discName(disc)), on, { onChange(film.copy(discs = if (on) film.discs - disc else film.discs + disc)) }, role = Role.Checkbox)
        }
    }
    if (allParts.isNotEmpty()) {
        Text(stringResource(R.string.film_in_the_box), style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            allParts.forEach { part ->
                val on = film.parts.any { it.title == part.title }
                SelectableChip(part.title, on, { onChange(film.copy(parts = allParts.filter { p -> if (p.title == part.title) !on else film.parts.any { it.title == p.title } })) }, role = Role.Checkbox)
            }
        }
    }
    GlassTextField(
        film.code.orEmpty(), { onChange(film.copy(code = it)) }, label = stringResource(R.string.film_code), singleLine = true,
        isError = !film.code.isNullOrBlank() && !BoxCode.valid(film.code), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        trailingIcon = {
            PlainIconButton(BarcodeIcon, stringResource(R.string.film_scan), {
                scope.launch {
                    when (val seen = scanBox(context)) {
                        is Scan.Code -> onChange(film.copy(code = seen.code))
                        Scan.Failed -> scanFailed = true
                        Scan.Cancelled -> Unit
                    }
                }
            })
        },
    )
    when {
        scanFailed -> Note(stringResource(R.string.film_scan_failed_body), error = true)
        !film.code.isNullOrBlank() && !BoxCode.valid(film.code) -> Note(stringResource(R.string.film_code_wrong), error = true)
    }
    GlassTextField(film.edition.orEmpty(), { onChange(film.copy(edition = it)) }, label = stringResource(R.string.film_edition), singleLine = true)
    val shelf by app.films.films.collectAsState()
    // Which series it goes with: a season knows by itself.
    val all = remember(shelf, film.title, film.series, film.anime) { Series.of(shelf.filter { it.id != film.id } + film) }
    if (!film.isSeries && all.isNotEmpty()) {
        val with = all.firstOrNull { film in it.films }
        Text(stringResource(R.string.film_belongs), style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SelectableChip(stringResource(R.string.film_belongs_none), with == null, { onChange(film.copy(series = Series.NONE)) })
            all.forEach { one -> SelectableChip(one.name, one == with, { onChange(film.copy(series = one.key)) }) }
        }
    }
    com.ce.kit.ui.settings.SwitchRow(stringResource(R.string.films_anime), stringResource(R.string.film_anime_body), film.isAnime) { onChange(film.copy(anime = it)) }
}

/** All the covers TMDB has of a film or a season, to choose the one of the box. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CoverSheet(app: CehomeApp, source: String, current: String?, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    var covers by remember { mutableStateOf<List<String>?>(null) }
    var problem by remember { mutableStateOf<Int?>(null) }
    val controller = rememberGlassSheetController()
    LaunchedEffect(source) {
        try {
            covers = app.tmdb.covers(source)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            problem = problemOf(e)
        }
    }
    val title = stringResource(R.string.film_cover_change)
    GlassSheet(onDismissed = onDismiss, controller = controller, paneTitle = title, expandable = true) {
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            problem?.let { Note(stringResource(it), error = true) }
            if (covers == null && problem == null) Note(stringResource(R.string.loading))
            if (covers?.isEmpty() == true) Note(stringResource(R.string.film_none_found))
            LazyVerticalGrid(
                GridCells.Adaptive(96.dp), Modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(covers.orEmpty(), key = { it }) { path ->
                    Poster("", path, Modifier.fillMaxWidth().springClickable(role = Role.Button, shape = tileShape()) { onPick(path); controller.close() }, small = true) {
                        if (path == current) com.ce.kit.ui.glass.SelectionBadge(Modifier.align(Alignment.TopEnd).padding(6.dp))
                    }
                }
            }
        }
    }
}
