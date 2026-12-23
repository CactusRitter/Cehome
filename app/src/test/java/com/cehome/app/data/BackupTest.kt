package com.cehome.app.data

import android.content.Context
import android.net.Uri
import com.ce.kit.backup.NotABackupException
import com.cehome.app.TestApp
import com.cehome.app.films.Disc
import com.cehome.app.films.Film
import com.cehome.app.routines.HomePlace
import com.cehome.app.routines.Routine
import com.cehome.app.routines.Step
import com.cehome.app.testApp
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.ZipFile

/** A backup made and restored, on the same phone and on one with nothing. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestApp::class)
class BackupTest {
    private val app = testApp()
    private val backup = Backup(app)
    private val file = File(app.cacheDir, "backup.zip")
    private val uri = Uri.fromFile(file)

    private fun fill() {
        app.routines.save(Routine("a", "Cine", steps = listOf(Step.Wait(3))))
        app.routines.setPlace(HomePlace(48.21, 16.37))
        app.settings.toggleFavorite("r:Salón"); app.settings.toggleFavorite("l:Salón/Techo")
        app.settings.setPlugAsLight("Despacho/Lámpara", true)
        app.settings.setRoomOrder(listOf("Salón", "Cocina"))
        app.getSharedPreferences("hue_bridge", Context.MODE_PRIVATE).edit().putString("ip", "10.0.0.2").putString("app_key", "SECRET-KEY").apply()
    }

    private fun empty() {
        app.routines.delete("a")
        app.routines.setPlace(null)
        app.settings.setRoomOrder(emptyList())
        app.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test fun everythingComesBack() {
        fill()
        runBlocking { backup.export(uri, hub = true, routines = true, settings = true) }
        empty()
        assertEquals(Backup.Contents(hub = true, routines = true, settings = true), runBlocking { backup.inspect(uri) })
        val done = runBlocking { backup.import(uri, hub = true, routines = true, settings = true) }
        assertEquals(Backup.Result(hub = true, routines = 1, settings = true), done)
        assertEquals("Cine", app.routines.routines.value.single().name)
        assertEquals(48.21, app.routines.place.value!!.latitude, 0.0)
        assertEquals(listOf("r:Salón", "l:Salón/Techo"), app.settings.state.value.favorites)
        assertEquals(setOf("Despacho/Lámpara"), app.settings.state.value.plugsAsLights)
        assertEquals(listOf("Salón", "Cocina"), app.settings.state.value.roomOrder)
    }

    @Test fun theShelfComesBackAndOldBackupsHaveNone() {
        fill()
        app.films.save(Film(id = "f", title = "Arrival", year = 2016, discs = setOf(Disc.UHD), code = "4006381333931", stars = 9))
        runBlocking { backup.export(uri, hub = false, routines = false, settings = false, films = true) }
        app.films.delete("f")
        assertEquals(Backup.Contents(hub = false, routines = false, settings = false, films = true), runBlocking { backup.inspect(uri) })
        assertEquals(1, runBlocking { backup.import(uri, hub = true, routines = true, settings = true, films = true) }.films)
        assertEquals(9, app.films.films.value.single().stars)
        // One made without them leaves the shelf as it is.
        runBlocking { backup.export(uri, hub = false, routines = true, settings = false) }
        assertFalse(runBlocking { backup.inspect(uri) }.films)
        assertNull(runBlocking { backup.import(uri, hub = false, routines = true, settings = false, films = true) }.films)
        assertEquals("Arrival", app.films.films.value.single().title)
    }

    @Test fun noKeyLeavesThePhone() {
        fill()
        runBlocking { backup.export(uri, hub = true, routines = true, settings = true) }
        val all = ZipFile(file).use { zip -> zip.entries().asSequence().joinToString { it.name + zip.getInputStream(it).readBytes().decodeToString() } }
        assertFalse("SECRET-KEY" in all || "10.0.0.2" in all)
    }

    @Test fun onlyWhatIsChosen() {
        fill()
        runBlocking { backup.export(uri, hub = false, routines = true, settings = true) }
        empty()
        assertFalse(runBlocking { backup.inspect(uri) }.hub)
        val done = runBlocking { backup.import(uri, hub = true, routines = false, settings = true) }
        assertEquals(Backup.Result(hub = false, routines = null, settings = true), done)
        assertTrue(app.routines.routines.value.isEmpty())
        assertNull(app.routines.place.value)
    }

    @Test fun anythingElseIsNotABackup() {
        fill()
        file.writeText("hello")
        assertTrue(runCatching { runBlocking { backup.inspect(uri) } }.exceptionOrNull() is NotABackupException)
        assertTrue(runCatching { runBlocking { backup.import(uri, hub = true, routines = true, settings = true) } }.isFailure)
        assertEquals("Cine", app.routines.routines.value.single().name)
    }

    @Test fun roomsThatAreNotHereNowKeepTheirPlace() {
        app.settings.setRoomOrder(listOf("Salón", "Trastero", "Cocina"))
        app.settings.setRoomOrder(listOf("cocina", "Salón"))
        assertEquals(listOf("cocina", "Salón", "Trastero"), SettingsRepository(app).state.value.roomOrder)
    }
}
