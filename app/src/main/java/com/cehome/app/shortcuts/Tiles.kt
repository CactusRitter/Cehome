package com.cehome.app.shortcuts

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.cehome.app.CehomeApp
import com.cehome.app.MainActivity
import com.cehome.app.R
import kotlinx.coroutines.launch

/** A Quick Settings tile that switches something of the house without opening Cehome. */
abstract class ShortcutTile : TileService() {
    /** What a tap switches; null if there is nothing yet (the tap then opens Cehome). */
    protected abstract fun key(): String?
    protected abstract fun name(): String
    protected abstract fun on(): Boolean
    /** A plug may have anything on it (a fridge): with the phone locked it asks for the lock first. */
    protected open fun needsUnlock(): Boolean = false

    override fun onStartListening() = render()

    private fun render() {
        val tile = qsTile ?: return
        val key = key()
        tile.label = name()
        tile.state = if (key != null && on()) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.subtitle = getString(
            when {
                key == null -> R.string.tile_no_favorite
                key in Shortcuts.busy.value -> R.string.shortcut_busy
                key in Shortcuts.failed.value -> R.string.shortcut_failed
                on() -> R.string.state_on
                else -> R.string.state_off
            },
        )
        tile.updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated") // the Intent form is only used before Android 14
    override fun onClick() {
        val key = key()
        if (key == null) {
            val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE))
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
            return
        }
        if (isLocked && needsUnlock()) unlockAndRun { tap(key) } else tap(key)
    }

    private fun tap(key: String) {
        val app = application as CehomeApp
        app.appScope.launch(kotlinx.coroutines.Dispatchers.Main) {
            val job = launch { Shortcuts.tap(app, key) }
            render()
            job.join()
            render()
        }
    }
}

class AllOffTile : ShortcutTile() {
    override fun key() = Shortcuts.ALL_OFF
    override fun name() = getString(R.string.tile_all_off)
    override fun on() = Shortcuts.anyLightOn(this)
}

/** The first, second and third favourite of "Inicio". */
abstract class FavoriteTile(private val index: Int) : ShortcutTile() {
    private val item get() = Shortcuts.favorite(this, index)
    override fun key() = item?.key
    override fun name() = item?.name ?: getString(R.string.tile_favorite, index + 1)
    override fun on() = item?.on == true
    override fun needsUnlock() = item?.plug == true
}

class Favorite1Tile : FavoriteTile(0)
class Favorite2Tile : FavoriteTile(1)
class Favorite3Tile : FavoriteTile(2)

/** A Quick Settings tile for the music: it plays or pauses, and shows what plays. */
class MusicTile : TileService() {
    override fun onStartListening() = render()

    private fun render() {
        val tile = qsTile ?: return
        val now = MusicShortcuts.snapshot(this)
        tile.label = now.title.ifEmpty { getString(R.string.tile_music) }
        tile.state = if (now.playing) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.subtitle = when {
            !now.signedIn -> getString(R.string.tile_music_connect)
            MusicShortcuts.busy.value -> getString(R.string.shortcut_busy)
            MusicShortcuts.failed.value -> getString(R.string.shortcut_failed)
            now.artist.isNotEmpty() -> now.artist
            else -> getString(if (now.playing) R.string.music_playing_here else R.string.music_play)
        }
        tile.updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        if (!MusicShortcuts.snapshot(this).signedIn) {
            val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE))
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
            return
        }
        val app = application as CehomeApp
        app.appScope.launch(kotlinx.coroutines.Dispatchers.Main) {
            val job = launch { MusicShortcuts.act(app, MusicShortcuts.TOGGLE) }
            render()
            job.join()
            render()
        }
    }
}

/** A Quick Settings tile that skips to the next song. */
class MusicNextTile : TileService() {
    override fun onStartListening() {
        val tile = qsTile ?: return
        tile.label = getString(R.string.music_next)
        tile.state = Tile.STATE_INACTIVE
        tile.subtitle = MusicShortcuts.snapshot(this).title.takeIf { it.isNotEmpty() }
        tile.updateTile()
    }

    override fun onClick() {
        val app = application as CehomeApp
        app.appScope.launch { MusicShortcuts.act(app, MusicShortcuts.NEXT) }
    }
}
