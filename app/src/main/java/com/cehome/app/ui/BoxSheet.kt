package com.cehome.app.ui

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.ce.kit.CeKit
import com.ce.kit.log.AppLog
import com.ce.kit.ui.AccentButton
import com.ce.kit.ui.SoftButton
import com.cehome.app.CehomeApp
import com.cehome.app.R
import com.cehome.app.films.BoxCode
import com.cehome.app.films.BoxGuess
import com.cehome.app.films.BoxOption
import com.cehome.app.films.Disc
import com.cehome.app.films.Found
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
 * it, by the words on its cover. A tap on the right one saves the code (or adds the film, [onAdd]).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BoxSheet(
    app: CehomeApp, code: String, onDismiss: () -> Unit, onOpen: (String) -> Unit, onAgain: () -> Unit, onConnections: () -> Unit, onAdd: (Found?, Set<Disc>) -> Unit,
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

    suspend fun look(doing_: Int, failed: Int, empty: (BoxGuess) -> Int, how: suspend () -> BoxGuess) {
        doing = doing_; problem = null
        try {
            val now = how()
            AppLog.i("Films", "box $code: ${now.said} → ${now.options.joinToString { (if (it.film != null) "*" else "") + it.title }}")
            guess = if (now.options.isEmpty() && guess != null) guess else now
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
        look(R.string.film_box_looking, R.string.film_box_failed, { if (it.said == null) R.string.film_box_nobody else R.string.film_box_no_film }) { app.boxFinder.byCode(code) { wait = it } }
        wait = 0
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
            FoundRow(done.title, done.poster, listOfNotNull(done.year?.toString(), discLabel(done.discs), BoxCode.shown(code)).joinToString(" · ")) { onOpen(done.id) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AccentButton(stringResource(R.string.film_box_again), onAgain, icon = BarcodeIcon)
                SoftButton(stringResource(R.string.film_box_see), { onOpen(done.id) })
            }
            return@FilmSheet
        }
        Note(BoxCode.shown(code))
        guess?.said?.let { Text(stringResource(R.string.film_box_said, it), style = MaterialTheme.typography.bodyMedium) }
        doing?.let { Note(if (wait > 0 && it == R.string.film_box_looking) stringResource(R.string.film_box_wait, wait) else stringResource(it)) }
        problem?.let { Text(stringResource(it), style = MaterialTheme.typography.bodyMedium) }
        guess?.options?.forEach { option -> OptionRow(option, shelf.firstOrNull { it.code != null && it.source != null && it.source == option.found?.source }?.let { discLabel(it.discs).orEmpty() }) {
            val film = option.film
            if (film != null) { app.films.update(film.id) { it.copy(code = code) }; saved = film.id } else onAdd(option.found, guess?.discs.orEmpty())
        } }
        if (doing == null) {
            if (!connected) {
                Note(stringResource(R.string.films_covers_connect))
                SoftButton(stringResource(R.string.films_covers_connect_button), onConnections)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SoftButton(stringResource(R.string.film_box_photo), {
                    runCatching {
                        picture.parentFile?.mkdirs()
                        camera.launch(FileProvider.getUriForFile(context, CeKit.fileAuthority(context), picture))
                    }.onFailure { AppLog.e("Films", "camera", it); problem = R.string.film_box_unread }
                })
                if (shelf.any { it.code == null }) SoftButton(stringResource(R.string.film_box_shelf), { sheet.value = { GiveCodeSheet(app, code, onDismiss, onOpen) } })
                SoftButton(stringResource(R.string.film_box_search), { onAdd(null, guess?.discs.orEmpty()) })
            }
        }
    }
}

@Composable
private fun OptionRow(option: BoxOption, otherEdition: String?, onClick: () -> Unit) = FoundRow(
    option.title, option.poster, listOfNotNull(option.year?.toString(), option.film?.let { discLabel(it.discs) }).joinToString(" · "),
    when {
        option.film != null -> stringResource(R.string.film_box_mine)
        otherEdition != null -> stringResource(R.string.film_box_other_edition, otherEdition)
        else -> stringResource(R.string.film_box_new)
    },
    onClick,
)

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
