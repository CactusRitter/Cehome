package com.cehome.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.ce.kit.CeKit
import com.ce.kit.log.AppLog
import com.ce.kit.ui.AccentButton
import com.ce.kit.ui.SelectableChip
import com.ce.kit.ui.SoftButton
import com.cehome.app.CehomeApp
import com.cehome.app.R
import com.cehome.app.films.BoxCode
import com.cehome.app.films.BoxGuess
import com.cehome.app.films.BoxOption
import com.cehome.app.films.BoxName
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.io.File

/**
 * A box was scanned and its [code] is not on the shelf: which film it is, by what the shops call it and, if nobody knows
 * it, by the words on its cover. One tap saves the code, or adds the film with its edition and its discs; [onSearch] looks for it
 * by title. A code nobody knows is read again by itself, since one in five was badly read: [before] is what was read a
 * moment ago, and twice the same is right.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BoxSheet(
    app: CehomeApp, code: String, before: String?, onDismiss: () -> Unit, onOpen: (String) -> Unit, onAgain: (String?) -> Unit, onConnections: () -> Unit, replacing: String? = null, onSearch: (BoxName?) -> Unit,
) {
    val context = LocalContext.current
    val sheet = LocalSheet.current
    val scope = rememberCoroutineScope()
    val shelf by app.films.films.collectAsState()
    val connected by app.tmdb.connected.collectAsState()
    var guess by remember { mutableStateOf<BoxGuess?>(null) }
    // What it is doing, or why it has nothing to show.
    var doing by remember { mutableStateOf<Int?>(R.string.film_box_looking) }
    var wait by remember { mutableStateOf(0) }
    var problem by remember { mutableStateOf<Int?>(null) }
    var saved by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    suspend fun look(doing_: Int, failed: Int, empty: (BoxGuess) -> Int, how: suspend () -> BoxGuess) {
        doing = doing_; problem = null
        try {
            val now = how()
            AppLog.i("Films", "box $code: ${now.box?.title} → ${now.options.joinToString { (if (it.film != null) "*" else "") + it.title }}")
            // A picture says which film, and the barcode which edition: what is known of the box stays.
            guess = if (now.options.isEmpty() && guess != null) guess else now.copy(box = guess?.box?.takeIf { it.exact } ?: now.box)
            if (now.options.isEmpty()) problem = empty(now)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.e("Films", "box $code", e)
            problem = if (e is MlKitException && e.errorCode == MlKitException.UNAVAILABLE) R.string.film_box_reader_coming else failed
        }
        doing = null
    }
    LaunchedEffect(code) {
        look(R.string.film_box_looking, R.string.film_box_failed, { if (it.box != null) R.string.film_box_no_film else R.string.film_box_nobody }) { app.boxFinder.byCode(code) { wait = it } }
        wait = 0
        if (guess?.box == null && problem == R.string.film_box_nobody && code != before) {
            Toast.makeText(context, R.string.film_box_twice, Toast.LENGTH_LONG).show()
            onAgain(code)
        }
    }

    val picture = remember { File(context.cacheDir, "shared/cover.jpg") }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        if (taken) scope.launch {
            look(R.string.film_box_reading, R.string.film_box_unread, { R.string.film_box_unread }) { app.boxFinder.byWords(wordsOf(context, picture)) }
            picture.delete()
        }
    }

    FilmSheet(stringResource(if (saved != null) R.string.film_box_saved else R.string.film_box_which), onDismiss) {
        val done = saved?.let { id -> shelf.firstOrNull { it.id == id } }
        if (done != null) {
            FoundRow(done.title, done.poster, listOfNotNull(done.year?.toString(), discLabel(done.discs), done.edition, BoxCode.shown(code)).joinToString(" · ")) { onOpen(done.id) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AccentButton(stringResource(R.string.film_box_again), { onAgain(null) }, icon = BarcodeIcon)
                SoftButton(stringResource(R.string.film_box_see), { onOpen(done.id) })
            }
            return@FilmSheet
        }
        Note(BoxCode.shown(code))
        doing?.let { Note(if (wait > 0 && it == R.string.film_box_looking) stringResource(R.string.film_box_wait, wait) else stringResource(it)) }
        problem?.let { Text(stringResource(it), style = MaterialTheme.typography.bodyMedium) }
        var edition by remember(guess) { mutableStateOf(guess?.box) }
        val box = edition
        val options = guess?.options.orEmpty()
        @Composable fun other(option: BoxOption) = shelf.firstOrNull { it.code != null && it.source != null && it.source == option.found?.source }?.let { discLabel(it.discs).orEmpty() }
        fun take(option: BoxOption, wanted: Boolean = false) {
            if (busy) return
            busy = true
            scope.launch {
                try {
                    saved = app.boxFinder.keep(option, box, code, app.films, wanted)
                    // It was taken for another one: that one goes.
                    if (replacing != null && replacing != saved) app.films.delete(replacing)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLog.e("Films", "box $code", e)
                    problem = R.string.tmdb_no_answer
                } finally {
                    busy = false
                }
            }
        }
        options.firstOrNull()?.let { first ->
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Poster(first.title, first.poster, Modifier.width(96.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(first.title, style = MaterialTheme.typography.titleMedium)
                    val discs = (box?.discs.orEmpty().ifEmpty { first.film?.discs.orEmpty() }).sorted().map { stringResource(discName(it)) }
                    Note((listOfNotNull(first.year?.toString()) + discs + listOfNotNull(box?.edition)).joinToString(" · "))
                    val have = other(first)
                    if (first.film != null || have != null) Text(
                        if (first.film != null) stringResource(R.string.film_box_mine) else stringResource(R.string.film_box_other_edition, have.orEmpty()),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            val editions = guess?.editions.orEmpty()
            if (editions.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                editions.forEach { one -> SelectableChip(one.edition ?: stringResource(R.string.film_box_usual), one == box, { edition = one }) }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AccentButton(stringResource(if (first.film != null) R.string.film_box_keep else R.string.film_box_new), { take(first) }, enabled = !busy)
                if (first.film == null) SoftButton(stringResource(R.string.film_want), { take(first, wanted = true) })
            }
        }
        if (options.size > 1) {
            Text(stringResource(R.string.film_box_others), style = MaterialTheme.typography.titleSmall)
            options.drop(1).forEach { option ->
                FoundRow(option.title, option.poster, option.year?.toString().orEmpty(), if (option.film != null) stringResource(R.string.film_box_mine) else null) { take(option) }
            }
        }
        if (doing == null) {
            if (!connected) {
                Note(stringResource(R.string.films_covers_connect))
                SoftButton(stringResource(R.string.films_covers_connect_button), onConnections)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // Badly read, or nothing found: once more is the first thing to try.
                if (options.isEmpty()) AccentButton(stringResource(R.string.film_box_retry), { onAgain(null) }, icon = BarcodeIcon)
                SoftButton(stringResource(R.string.film_box_photo), {
                    runCatching {
                        picture.parentFile?.mkdirs()
                        camera.launch(FileProvider.getUriForFile(context, CeKit.fileAuthority(context), picture))
                    }.onFailure { AppLog.e("Films", "camera", it); problem = R.string.film_box_unread }
                })
                if (shelf.any { it.code == null }) SoftButton(stringResource(R.string.film_box_shelf), { sheet.value = { GiveCodeSheet(app, code, onDismiss, onOpen) } })
                SoftButton(stringResource(R.string.film_box_search), { onSearch(box) })
                // Nobody Cehome may ask knows it; a search engine nearly always does.
                if (options.isEmpty()) SoftButton(stringResource(R.string.film_code_look_up), { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=$code"))) } })
            }
        }
    }
}

/** The lines on a picture, the biggest first (a title is written large), read on the phone: the picture goes nowhere. */
private suspend fun wordsOf(context: Context, picture: File): List<String> {
    val reader = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    try {
        return reader.process(InputImage.fromFilePath(context, Uri.fromFile(picture))).await().textBlocks.flatMap { it.lines }
            .sortedByDescending { it.boundingBox?.height() ?: 0 }.map { it.text }
    } finally {
        reader.close()
    }
}
