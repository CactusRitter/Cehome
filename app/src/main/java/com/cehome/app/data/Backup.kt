package com.cehome.app.data

import android.net.Uri
import com.ce.kit.backup.BackupFormat
import com.ce.kit.backup.NotABackupException
import com.ce.kit.log.AppLog
import com.cehome.app.BuildConfig
import com.cehome.app.CehomeApp
import com.cehome.app.routines.RoutineRunner
import java.io.BufferedInputStream
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Cehome's backup: one .zip with `manifest.json` (the common container, see CeKit `BackupFormat`) and up to four
 * sections, each its own JSON: `hub.json` (what Cehome keeps about the Surround Hub), `routines.json` (the routines and
 * the place of home, not their history) and `settings.json` (the app's settings, favourites and the plugs treated as
 * lights) and `films.json` (the shelf of films). Nothing that is a connection goes in: the Hue bridge key, the Google Home access, Spotify and the TMDB key stay on each
 * device, so after restoring on another phone those are connected again.
 */
class Backup(private val app: CehomeApp) {
    /** What a backup file carries. */
    data class Contents(val hub: Boolean, val routines: Boolean, val settings: Boolean, val films: Boolean = false)

    /** What a restore brought back; [routines] and [films] are how many came back. */
    data class Result(val hub: Boolean, val routines: Int?, val settings: Boolean, val films: Int? = null)

    suspend fun export(uri: Uri, hub: Boolean, routines: Boolean, settings: Boolean, films: Boolean = false) = withContext(Dispatchers.IO) {
        require(hub || routines || settings || films) { "Nothing to back up" }
        val out = app.contentResolver.openOutputStream(uri, "wt") ?: error("Could not write the file")
        ZipOutputStream(out.buffered()).use { zip ->
            val contents = listOfNotNull(HUB.takeIf { hub }, ROUTINES.takeIf { routines }, SETTINGS.takeIf { settings }, FILMS.takeIf { films })
            BackupFormat.putJson(zip, BackupFormat.MANIFEST, BackupFormat.manifest(APP, BuildConfig.VERSION_NAME, contents))
            if (hub) BackupFormat.putJson(zip, "$HUB.json", JSONObject().put("app", APP).put("settings", app.hub.exportValues()))
            if (routines) BackupFormat.putJson(zip, "$ROUTINES.json", JSONObject().put("app", APP).put("data", app.routines.exportJson()))
            if (settings) BackupFormat.putJson(zip, "$SETTINGS.json", JSONObject().put("app", APP).put("settings", app.settings.exportValues()))
            if (films) BackupFormat.putJson(zip, "$FILMS.json", JSONObject().put("app", APP).put("data", app.films.exportJson()))
        }
        AppLog.i("backup", "exported hub=$hub routines=$routines settings=$settings films=$films")
    }

    /** Looks inside the file and says what it carries. Throws [NotABackupException] for anything that is not a Cehome backup. */
    suspend fun inspect(uri: Uri): Contents = withContext(Dispatchers.IO) {
        val (manifest, files) = read(uri, hub = true, routines = true, settings = true, films = true)
        BackupFormat.checkManifest(manifest, APP)
        val c = Contents(valid(files[HUB], "settings"), valid(files[ROUTINES], "data"), valid(files[SETTINGS], "settings"), valid(files[FILMS], "data"))
        if (!c.hub && !c.routines && !c.settings && !c.films) throw NotABackupException()
        c
    }

    /** Restores the chosen sections, replacing what is here; what the file does not carry is ignored. */
    suspend fun import(uri: Uri, hub: Boolean, routines: Boolean, settings: Boolean, films: Boolean = false): Result = withContext(Dispatchers.IO) {
        val (manifest, files) = read(uri, hub, routines, settings, films)
        BackupFormat.checkManifest(manifest, APP)
        var hubDone = false
        var routinesDone: Int? = null
        var settingsDone = false
        var filmsDone: Int? = null
        files[SETTINGS]?.takeIf { settings }?.optJSONObject("settings")?.let { app.settings.importValues(it); settingsDone = true }
        files[HUB]?.takeIf { hub }?.optJSONObject("settings")?.let { app.hub.restoreValues(it); hubDone = true }
        files[ROUTINES]?.takeIf { routines }?.optJSONObject("data")?.let {
            routinesDone = app.routines.restore(it)
            // Alarms, the fence around home and the light watchers follow the new routines and the new place of home.
            RoutineRunner.sync(app)
        }
        files[FILMS]?.takeIf { films }?.optJSONObject("data")?.let {
            filmsDone = app.films.restore(it)
            app.filmFinder.start()
        }
        AppLog.i("backup", "restored hub=$hubDone routines=$routinesDone settings=$settingsDone films=$filmsDone")
        Result(hubDone, routinesDone, settingsDone, filmsDone)
    }

    private fun valid(json: JSONObject?, key: String) = json != null && json.optString("app").equals(APP, ignoreCase = true) && json.optJSONObject(key) != null

    /** The manifest and the JSON of each section asked for, read in one pass over the zip. */
    private fun read(uri: Uri, hub: Boolean, routines: Boolean, settings: Boolean, films: Boolean): Pair<JSONObject?, Map<String, JSONObject>> {
        val input = BufferedInputStream(app.contentResolver.openInputStream(uri) ?: error("Could not read the file"))
        var manifest: JSONObject? = null
        val files = HashMap<String, JSONObject>()
        input.use {
            var entries = 0
            ZipInputStream(it).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    BackupFormat.checkEntryCount(++entries)
                    val wanted = when (entry.name) {
                        BackupFormat.MANIFEST -> "manifest"
                        "$HUB.json" -> HUB.takeIf { hub }
                        "$ROUTINES.json" -> ROUTINES.takeIf { routines }
                        "$SETTINGS.json" -> SETTINGS.takeIf { settings }
                        "$FILMS.json" -> FILMS.takeIf { films }
                        else -> null
                    }
                    if (!entry.isDirectory && wanted != null) {
                        val json = runCatching { JSONObject(BackupFormat.readLimited(zip).toString(Charsets.UTF_8)) }.getOrNull()
                        if (wanted == "manifest") manifest = json else if (json != null) files[wanted] = json
                    }
                    zip.closeEntry()
                }
            }
        }
        return manifest to files
    }

    companion object {
        const val APP = "Cehome"
        const val HUB = "hub"
        const val ROUTINES = "routines"
        const val SETTINGS = "settings"
        const val FILMS = "films"
    }
}
