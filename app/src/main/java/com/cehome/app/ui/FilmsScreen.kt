package com.cehome.app.ui

import com.ce.kit.ui.GridViewIcon
import androidx.compose.foundation.layout.width
import com.ce.kit.ui.CeUnderHeader
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ce.kit.ui.AccentButton
import com.ce.kit.ui.CeBackHeader
import com.ce.kit.ui.CeItem
import com.ce.kit.ui.EmptyState
import com.ce.kit.ui.GlassMenu
import com.ce.kit.ui.GlassMenuItem
import com.ce.kit.ui.GlassTextField
import com.ce.kit.ui.LocalMotion
import com.ce.kit.ui.PlainIconButton
import com.ce.kit.ui.SelectableChip
import com.ce.kit.ui.SoftButton
import com.ce.kit.ui.TextAction
import com.ce.kit.ui.glass.GlassIconButton
import com.ce.kit.ui.glass.GlassKind
import com.ce.kit.ui.glass.glass
import com.ce.kit.ui.glass.onBackdrop
import com.ce.kit.ui.springClickable
import com.ce.kit.ui.theme.LocalSkin
import com.cehome.app.CehomeApp
import com.cehome.app.R
import com.cehome.app.data.AppSettings
import com.cehome.app.films.BoxName
import com.cehome.app.films.Disc
import com.cehome.app.films.Film
import com.cehome.app.films.FilmFilter
import com.cehome.app.films.FilmFinder
import com.cehome.app.films.FilmFormat
import com.cehome.app.films.FilmOrder
import com.cehome.app.films.Films
import com.cehome.app.films.LanguageFinder
import com.cehome.app.films.ShelfItem
import com.cehome.app.films.ShelfView
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The shelf: the films and series César has on disc and the ones he would like to have. On a wide screen what is opened goes beside it. */
@Composable
fun FilmsScreen(app: CehomeApp, wide: Boolean, looks: AppSettings, onBack: () -> Unit, onConnections: () -> Unit) {
    val films by app.films.films.collectAsState()
    var filter by rememberSaveable { mutableStateOf(FilmFilter.ALL) }
    var format by rememberSaveable { mutableStateOf(FilmFormat.ANY) }
    var order by rememberSaveable { mutableStateOf(FilmOrder.TITLE) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    // A film by its id, or a series by its key ("tv/85937"); [within]: the series a film was opened from, to go back to it.
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var within by rememberSaveable { mutableStateOf<String?>(null) }
    val show = { id: String -> within = null; open = id }
    val sheet = LocalSheet.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val motion = LocalMotion.current
    val focus = LocalFocusManager.current
    // The keyboard of the search does not stay over the film that opens.
    LaunchedEffect(open) { if (open != null) focus.clearFocus() }
    LaunchedEffect(Unit) { prepareScanner(context); app.filmFinder.start(quietly = true) }
    // The languages of the boxes nobody has asked for yet, also of one just added.
    val unknown = films.count(LanguageFinder::lacks)
    LaunchedEffect(unknown) { if (unknown > 0) app.languageFinder.start() }
    val stopSearch = { searching = false; query = "" }
    BackHandler { if (searching) stopSearch() else onBack() }

    fun add(code: String? = null, box: BoxName? = null) {
        sheet.value = { AddFilmSheet(app, wanted = filter == FilmFilter.WANTED, code = code, onDismiss = { sheet.value = null }, onConnections = { sheet.value = null; onConnections() }, box) { show(it) } }
    }
    // [before]: the code read a moment ago, that nobody knew.
    fun scan(before: String? = null) {
        fun ask(code: String) {
            // A sheet of its own for each code: scanning one box after another, nothing is left of the one before.
            sheet.value = {
                BoxSheet(app, code, before, onDismiss = { sheet.value = null }, onOpen = { sheet.value = null; show(it) }, onAgain = { sheet.value = null; scan(it) }, onConnections = { sheet.value = null; onConnections() }) { box -> add(code, box) }
            }
        }
        scope.launch {
            when (val seen = scanBox(context)) {
                is Scan.Code -> app.films.withCode(seen.code)?.let { show(it.id) } ?: ask(seen.code)
                // Left without reading it a second time: what to do with the first one.
                Scan.Cancelled -> before?.let(::ask)
                Scan.Failed -> sheet.value = { ScanFailedDialog { sheet.value = null } }
            }
        }
    }
    val shown = remember(films, filter, format, query, order) { Films.shelf(films, ShelfView(filter, format, query, order)) }
    val picks = remember(shown) { Films.toPick(shown) }
    val space by animateDpAsState(
        if (wide && open != null && looks.detailLook != DetailLook.FLOATING.ordinal) DetailPanelWidth else 0.dp,
        if (open != null) motion.enter() else motion.exit(), label = "filmPanel",
    )
    // Nothing of the house behind it is touched through the gaps.
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } }) {
        val grid = rememberLazyGridState()
        val beside = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            .padding(start = if (looks.detailOnLeft) space else 0.dp, end = if (looks.detailOnLeft) 0.dp else space)
        CeUnderHeader(grid.canScrollBackward, header = {
            CeBackHeader(
                onBack, stringResource(R.string.back), stringResource(R.string.tab_films), beside.padding(horizontal = 12.dp),
                end = {
                    var adding by remember { mutableStateOf(false) }
                    Box {
                        GlassIconButton(Icons.Filled.Add, stringResource(R.string.film_add), { adding = true })
                        GlassMenu(adding, { adding = false }) {
                            GlassMenuItem(stringResource(R.string.film_scan), { adding = false; scan() }, BarcodeIcon)
                            GlassMenuItem(stringResource(R.string.film_box_search), { adding = false; add() }, Icons.Filled.Search)
                        }
                    }
                },
            )
        }, background = true) { top ->
            LazyVerticalGrid(
                GridCells.Adaptive(if (wide) 132.dp else 104.dp), Modifier.fillMaxSize().then(beside), state = grid,
                contentPadding = PaddingValues(12.dp, top + 8.dp, 12.dp, 16.dp + WindowInsets.navigationBars.union(WindowInsets.ime).asPaddingValues().calculateBottomPadding()),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                row("notice") { CoverNotice(app, films, onConnections) }
                if (!searching && picks.size > 1) row("pick") {
                    PickCard { show(picks.filter { it.id != open }.random().id) }
                }
                if (searching) row("search") {
                    GlassTextField(query, { query = it }, Modifier.focusRequester(rememberFocus()), placeholder = stringResource(R.string.film_search_shelf), singleLine = true, trailingIcon = { PlainIconButton(BarcodeIcon, stringResource(R.string.film_scan), { scan() }) })
                }
                row("filters") {
                    Filters(films, filter, { filter = it }, searching, { if (searching) stopSearch() else searching = true })
                }
                if (shown.isEmpty()) row("empty") {
                    when {
                        query.isNotBlank() || format != FilmFormat.ANY && films.isNotEmpty() -> EmptyState(Icons.Filled.Search, stringResource(R.string.film_none_found), "", primaryAction = stringResource(R.string.film_add) to { add() })
                        filter == FilmFilter.WANTED -> EmptyState(FilmIcon, stringResource(R.string.films_wanted_empty), stringResource(R.string.films_wanted_empty_body), primaryAction = stringResource(R.string.film_add) to { add() })
                        else -> EmptyState(FilmIcon, stringResource(R.string.films_empty), stringResource(R.string.films_empty_body), primaryAction = stringResource(R.string.film_add) to { add() })
                    }
                } else row("order") { OrderRow(shown.size, films, format, { format = it }, order, looks.filmsAsList, app.settings::setFilmsAsList) { order = it } }
                if (looks.filmsAsList) items(shown, key = { it.id }, span = { if (wide) GridItemSpan((maxLineSpan / 2).coerceAtLeast(1)) else GridItemSpan(maxLineSpan) }) { item -> CeItem { FilmRow(item) { show(item.id) } } }
                else items(shown, key = { it.id }) { item -> CeItem { FilmTile(item) { show(item.id) } } }
            }
        }
        DetailFrame(wide, looks.detailOnLeft, DetailLook.entries[looks.detailLook], open, { open = null }) { id ->
            if ('/' in id) SeriesPage(app, id, onBack = { open = null }, onOpen = { within = id; open = it }) { series ->
                sheet.value = { AddFilmSheet(app, wanted = true, code = null, onDismiss = { sheet.value = null }, onConnections = { sheet.value = null; onConnections() }, series = series) { } }
            } else FilmPage(app, id) { open = within; within = null }
        }
    }
}

/** Takes the focus (and brings the keyboard) once what it is given to has come in. */
@Composable
internal fun rememberFocus(): FocusRequester {
    val focus = remember { FocusRequester() }
    LaunchedEffect(focus) {
        delay(250)
        runCatching { focus.requestFocus() }
    }
    return focus
}

/** A row of the grid that takes its whole width. */
private fun LazyGridScope.row(key: String, content: @Composable () -> Unit) = item(key, span = { GridItemSpan(maxLineSpan) }) { CeItem(content) }

@Composable
private fun Filters(films: List<Film>, filter: FilmFilter, onFilter: (FilmFilter) -> Unit, searching: Boolean, onSearch: () -> Unit) {
    val names = mapOf(FilmFilter.ALL to R.string.films_all, FilmFilter.FILMS to R.string.films_films, FilmFilter.SERIES to R.string.films_series, FilmFilter.ANIME to R.string.films_anime, FilmFilter.WANTED to R.string.films_wanted)
    val counts = remember(films) { FilmFilter.entries.associateWith { Films.shelf(films, ShelfView(it)).size } }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SelectableChip(stringResource(R.string.film_search), searching, onSearch, leading = { Icon(Icons.Filled.Search, null, Modifier.size(18.dp)) })
        FilmFilter.entries.forEach { one ->
            val count = counts.getValue(one)
            // What he has none of is not offered.
            if (count > 0 || one == FilmFilter.ALL || one == FilmFilter.WANTED || one == filter) SelectableChip(stringResource(names.getValue(one)) + if (count > 0) " $count" else "", one == filter, { onFilter(one) })
        }
    }
}

@Composable
private fun OrderRow(count: Int, films: List<Film>, format: FilmFormat, onFormat: (FilmFormat) -> Unit, order: FilmOrder, asList: Boolean, onAsList: (Boolean) -> Unit, onOrder: (FilmOrder) -> Unit) {
    val names = mapOf(FilmOrder.TITLE to R.string.films_by_title, FilmOrder.RATING to R.string.films_by_rating, FilmOrder.YEAR to R.string.films_by_year, FilmOrder.ADDED to R.string.films_by_added)
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(pluralStringResource(R.plurals.films_count, count, count), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = onBackdrop(MaterialTheme.colorScheme.onSurfaceVariant))
        val formats = mapOf(FilmFormat.ANY to R.string.films_any_format, FilmFormat.UHD to R.string.disc_uhd_short, FilmFormat.BLURAY to R.string.disc_bluray, FilmFormat.THREE_D to R.string.disc_3d_short)
        // A kind of disc he has none of is not offered.
        val there = FilmFormat.entries.filter { one -> one == FilmFormat.ANY || one == format || films.any(one::accepts) }
        if (there.size > 2) Box {
            var choosing by remember { mutableStateOf(false) }
            TextAction(stringResource(if (format == FilmFormat.ANY) R.string.films_format else formats.getValue(format)) + " ▾", { choosing = true })
            GlassMenu(choosing, { choosing = false }) { there.forEach { one -> GlassMenuItem(stringResource(formats.getValue(one)), { onFormat(one); choosing = false }) } }
        }
        Box {
            TextAction(stringResource(names.getValue(order)) + " ▾", { menu = true })
            GlassMenu(menu, { menu = false }) { FilmOrder.entries.forEach { one -> GlassMenuItem(stringResource(names.getValue(one)), { onOrder(one); menu = false }) } }
        }
        // The same switch as the playlists of Music.
        PlainIconButton(
            if (asList) GridViewIcon else ListViewIcon, stringResource(if (asList) R.string.view_as_covers else R.string.view_as_list), { onAsList(!asList) },
            tint = onBackdrop(MaterialTheme.colorScheme.onSurfaceVariant),
        )
    }
}

/** "What do I watch today?": one of the films the shelf shows, by chance. */
@Composable
private fun PickCard(onPick: () -> Unit) {
    val shape = tileShape()
    Row(Modifier.fillMaxWidth().glass(shape, GlassKind.Card).clip(shape).padding(start = 18.dp, end = 12.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.film_pick_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.film_pick_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        SoftButton(stringResource(R.string.film_pick), onPick)
    }
}

/** Covers are missing: how to get them, or how far the search is. Nothing when there is nothing to say. */
@Composable
private fun CoverNotice(app: CehomeApp, films: List<Film>, onConnections: () -> Unit) {
    val connected by app.tmdb.connected.collectAsState()
    val progress by app.filmFinder.progress.collectAsState()
    val missing = films.count(FilmFinder::lacks)
    val running = progress?.takeIf { !it.failed }
    if (missing == 0 && running == null) return
    val shape = tileShape()
    Column(Modifier.fillMaxWidth().glass(shape, GlassKind.Card).clip(shape).padding(18.dp, 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            when {
                running != null -> stringResource(R.string.films_covers_searching, running.done, running.of)
                !connected -> stringResource(R.string.films_covers_connect)
                progress?.failed == true -> stringResource(R.string.films_covers_failed)
                else -> pluralStringResource(R.plurals.films_covers_missing, missing, missing)
            },
            style = MaterialTheme.typography.bodyMedium,
        )
        when {
            running != null -> com.ce.kit.ui.glass.GlassProgressBar(running.done / running.of.toFloat(), Modifier.fillMaxWidth())
            !connected -> AccentButton(stringResource(R.string.films_covers_connect_button), onConnections)
            else -> SoftButton(stringResource(R.string.films_covers_search), { app.filmFinder.start() })
        }
    }
}

/** A box, or a series: then its cover has others behind and says how many boxes there are. */
@Composable
private fun FilmTile(item: ShelfItem, onClick: () -> Unit) {
    val shape = LocalSkin.current.shape(RoundedCornerShape(com.ce.kit.ui.CeRadius.tile))
    val series = item.series != null
    Box(Modifier.fillMaxWidth()) {
        // Peeking out above, without making it taller than the covers beside it.
        if (series) {
            val behind = MaterialTheme.colorScheme.primary
            Box(Modifier.matchParentSize().offset(y = (-7).dp).padding(horizontal = 14.dp).clip(shape).background(behind.copy(alpha = 0.35f)))
            Box(Modifier.matchParentSize().offset(y = (-3.5).dp).padding(horizontal = 7.dp).clip(shape).background(behind.copy(alpha = 0.55f)))
        }
        Poster(item.title, item.poster, Modifier.fillMaxWidth().anchorOnPress().springClickable(shape = shape, onClick = onClick)) {
            if (series) Label(pluralStringResource(R.plurals.series_boxes, item.films.size, item.films.size), Modifier.align(Alignment.TopStart))
            discLabel(item.discs)?.let { Label(it, Modifier.align(Alignment.TopEnd)) }
            item.rating?.let { Label("★ $it", Modifier.align(Alignment.BottomStart)) }
        }
    }
}

/** A box or a series in one line, with its whole title and what does not fit on a cover. */
@Composable
private fun FilmRow(item: ShelfItem, onClick: () -> Unit) {
    val shape = tileShape()
    val colors = MaterialTheme.colorScheme
    val film = item.films.first()
    Row(
        Modifier.fillMaxWidth().anchorOnPress().glass(shape, GlassKind.Card).clip(shape).springClickable(onClick = onClick).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Poster(item.title, item.poster, Modifier.width(52.dp), small = true)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(item.title, style = MaterialTheme.typography.titleSmall)
            Text(listOfNotNull(item.year?.toString(), film.info?.directors?.take(2)?.joinToString()?.ifEmpty { null }).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            Text(listOfNotNull(discLabel(item.discs), if (item.series != null) pluralStringResource(R.plurals.series_boxes, item.films.size, item.films.size) else film.edition).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        item.rating?.let { Text("★ $it", style = MaterialTheme.typography.titleSmall, color = colors.primary) }
    }
}

/** A small label over a cover: white on a dark veil, so it reads on any picture. */
@Composable
private fun Label(text: String, modifier: Modifier) = Text(
    text, modifier.padding(6.dp).clip(LocalSkin.current.shape(RoundedCornerShape(8.dp))).background(Color.Black.copy(alpha = 0.62f)).padding(horizontal = 6.dp, vertical = 2.dp),
    style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = Color.White,
)

/** The best disc of a box, and whether there is one in 3D: "4K · 3D". */
@Composable
internal fun discLabel(discs: Set<Disc>): String? = listOfNotNull(
    when {
        Disc.UHD in discs -> stringResource(R.string.disc_uhd_short)
        Disc.BLURAY in discs -> stringResource(R.string.disc_bluray_short)
        Disc.DVD in discs -> stringResource(R.string.disc_dvd)
        else -> null
    },
    stringResource(R.string.disc_3d_short).takeIf { Disc.BLURAY_3D in discs },
).joinToString(" · ").ifEmpty { null }
