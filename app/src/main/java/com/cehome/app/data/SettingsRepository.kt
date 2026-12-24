package com.cehome.app.data

import android.content.Context
import com.ce.kit.backup.PrefsBackup
import com.ce.kit.settings.CommonKeys
import com.ce.kit.settings.CommonSettings
import com.ce.kit.ui.theme.Accent
import com.ce.kit.ui.theme.AccentPalette
import com.ce.kit.ui.theme.CeAppearance
import com.ce.kit.ui.theme.Skin
import com.ce.kit.ui.theme.ThemeMode
import com.ce.kit.ui.theme.ThemeStyle
import com.ce.kit.ui.theme.customPalette
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AppSettings(
    override val accent: Accent = Accent.INDIGO,
    override val customHue: Float? = null,
    override val themeMode: ThemeMode = ThemeMode.SYSTEM,
    override val themeStyle: ThemeStyle = ThemeStyle.AURORA,
    override val skin: Skin = Skin.GLASS,
    override val depth3d: Boolean = false,
    override val transparency: Int = 65,
    /** Ask GitHub once or twice a day whether there is a newer Cehome. */
    val checkUpdates: Boolean = true,
    /** Devices shown on "Inicio", in the order chosen ("l:", "r:" or "m:" + id). */
    val favorites: List<String> = emptyList(),
    /** Your playlists as rows (true) or as covers side by side. */
    val playlistsAsList: Boolean = false,
    val filmsAsList: Boolean = false,
    /** "Room/plug" of the plugs to treat as lights (Settings → Plugs, each one confirmed). */
    val plugsAsLights: Set<String> = emptySet(),
    /** Where Settings sits on a wide screen (-1 left, 0 centre, 1 right), as in every Ce app. */
    val settingsDock: Int = 0,
    /** On a wide screen an open device sits in a panel beside the rooms: on the right (default) or on the left. */
    val detailOnLeft: Boolean = false,
    /** How an open device shows on a wide screen: 0 side window, 1 floating beside its card (ui.DetailLook). */
    val detailLook: Int = 0,
    /** Room names in the order chosen (Settings → Room order); empty = alphabetical. */
    val roomOrder: List<String> = emptyList(),
) : CeAppearance {
    override val accentPalette: AccentPalette
        get() = customHue?.let { customPalette(it) } ?: accent.palette
}

/** Small app preferences (the same keys as Cenotes and Cemail), kept in SharedPreferences and exposed as a StateFlow. */
class SettingsRepository(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(read())
    val state: StateFlow<AppSettings> = _state.asStateFlow()

    private fun read(): AppSettings {
        val c = CommonSettings.read(prefs, CommonKeys())
        return AppSettings(c.accent, c.customHue, c.themeMode, c.themeStyle, c.skin, c.depth3d, c.transparency, c.checkUpdates,
            prefs.getString(KEY_FAVORITES, "").orEmpty().split("\n").filter { it.isNotEmpty() },
            prefs.getBoolean(KEY_PLAYLISTS_LIST, false),
            prefs.getBoolean(KEY_FILMS_LIST, false),
            prefs.getString(KEY_PLUGS_AS_LIGHTS, "").orEmpty().split("\n").filter { it.isNotEmpty() }.toSet(),
            c.settingsDock,
            prefs.getBoolean(KEY_DETAIL_LEFT, false),
            prefs.getInt(KEY_DETAIL_LOOK, 0).coerceIn(0, 1),
            prefs.getString(KEY_ROOM_ORDER, "").orEmpty().split("\n").filter { it.isNotEmpty() })
    }

    private fun save(edit: android.content.SharedPreferences.Editor.() -> Unit) {
        prefs.edit().apply(edit).apply()
        _state.value = read()
    }

    fun setAccent(accent: Accent) = save { putString(KEY_ACCENT, accent.name); remove(KEY_HUE) }
    fun setCustomHue(hue: Float) = save { putFloat(KEY_HUE, hue) }
    fun setThemeMode(mode: ThemeMode) = save { putString(KEY_THEME, mode.name) }
    fun setThemeStyle(style: ThemeStyle) = save { putString(KEY_STYLE, style.name) }
    fun setSkin(skin: Skin) = save { putString(KEY_SKIN, skin.name) }
    fun setDepth3d(value: Boolean) = save { putBoolean(KEY_DEPTH, value) }
    fun setTransparency(value: Int) = save { putInt(KEY_TRANSPARENCY, value) }
    fun setCheckUpdates(value: Boolean) = save { putBoolean(KEY_UPDATES, value) }
    fun setSettingsDock(value: Int) = save { putInt(CommonKeys().settingsDock, value.coerceIn(-1, 1)) }
    fun setDetailOnLeft(value: Boolean) = save { putBoolean(KEY_DETAIL_LEFT, value) }
    fun setDetailLook(value: Int) = save { putInt(KEY_DETAIL_LOOK, value.coerceIn(0, 1)) }
    fun setPlaylistsAsList(value: Boolean) = save { putBoolean(KEY_PLAYLISTS_LIST, value) }
    fun setFilmsAsList(value: Boolean) = save { putBoolean(KEY_FILMS_LIST, value) }
    /** Rooms that are not in the house right now keep their place at the end of the list. */
    fun setRoomOrder(names: List<String>) {
        val absent = _state.value.roomOrder.filter { old -> names.none { it.equals(old, true) } }
        save { putString(KEY_ROOM_ORDER, (names + absent).joinToString("\n")) }
    }
    fun setPlugAsLight(key: String, asLight: Boolean) {
        val now = _state.value.plugsAsLights
        save { putString(KEY_PLUGS_AS_LIGHTS, (if (asLight) now + key else now - key).joinToString("\n")) }
    }
    fun toggleFavorite(key: String) {
        val now = _state.value.favorites
        save { putString(KEY_FAVORITES, (if (key in now) now - key else now + key).joinToString("\n")) }
    }

    /** The settings as typed JSON; keys that look like secrets are never included. */
    fun exportValues(): org.json.JSONObject = PrefsBackup.export(prefs)

    /** Puts the settings of a backup over these (keys it lacks stay) and tells whoever is watching. */
    fun importValues(values: org.json.JSONObject) {
        PrefsBackup.importChecked(prefs, values) { read() }
        _state.value = read()
    }

    companion object {
        private const val KEY_ACCENT = "accent"
        private const val KEY_HUE = "accent_hue"
        private const val KEY_THEME = "theme_mode"
        private const val KEY_STYLE = "theme_style"
        private const val KEY_SKIN = "skin"
        private const val KEY_DEPTH = "depth_3d"
        private const val KEY_TRANSPARENCY = "transparency"
        private const val KEY_UPDATES = "check_updates"
        private const val KEY_FAVORITES = "favorites"
        private const val KEY_PLAYLISTS_LIST = "playlists_list"
        private const val KEY_FILMS_LIST = "films_as_list"
        private const val KEY_PLUGS_AS_LIGHTS = "plugs_as_lights"
        private const val KEY_DETAIL_LEFT = "detail_on_left"
        private const val KEY_DETAIL_LOOK = "detail_look"
        private const val KEY_ROOM_ORDER = "room_order"
    }
}
