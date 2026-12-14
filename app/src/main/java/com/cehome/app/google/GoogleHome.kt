package com.cehome.app.google

import android.content.Context
import androidx.activity.ComponentActivity
import com.cehome.app.home.Light
import com.cehome.app.home.LightColor
import com.cehome.app.home.Media
import com.cehome.app.home.Room
import com.cehome.app.home.Source
import com.google.home.DeviceType
import com.google.home.DeviceTypeFactory
import com.google.home.FactoryRegistry
import com.google.home.Home
import com.google.home.HomeClient
import com.google.home.HomeConfig
import com.google.home.HomeDevice
import com.google.home.PermissionsState
import com.google.home.Trait
import com.google.home.TraitFactory
import com.google.home.google.ExtendedColorControl
import com.google.home.google.ExtendedLevelControl
import com.google.home.google.ExtendedMediaPlayback
import com.google.home.google.GoogleDisplayDevice
import com.google.home.google.GoogleTVDevice
import com.google.home.google.LightEffects
import com.google.home.google.MediaActivityState
import com.google.home.matter.standard.BasicInformation
import com.google.home.matter.standard.ColorControl
import com.google.home.matter.standard.ColorControlTrait
import com.google.home.matter.standard.ColorTemperatureLightDevice
import com.google.home.matter.standard.DimmableLightDevice
import com.google.home.matter.standard.ExtendedColorLightDevice
import com.google.home.matter.standard.LevelControl
import com.google.home.matter.standard.LevelControlTrait
import com.google.home.matter.standard.MediaPlayback
import com.google.home.matter.standard.OnOff
import com.google.home.matter.standard.OnOffLightDevice
import com.google.home.matter.standard.OnOffPluginUnitDevice
import com.google.home.matter.standard.RootNodeDevice
import com.google.home.matter.standard.SpeakerDevice
import com.google.home.ConnectivityState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout

/**
 * Google Home through Google's cloud (the Home APIs): the same lights as the bridge, reachable away from home, plus the
 * speakers, TVs and projectors. Commands also work with Cehome closed (routines, the widget,
 * Quick Settings; checked on a phone with the SDK 17.12), and Google sometimes answers one with a passing error: every
 * command is retried.
 */
class GoogleHome(context: Context) {
    private val client: HomeClient = Home.getClient(
        context,
        HomeConfig(
            coroutineContext = Dispatchers.IO,
            factoryRegistry = FactoryRegistry(types = TYPES, traits = TRAITS),
            homePlatformScope = HomeConfig.HomePlatformScope.HOME_PLATFORM_SCOPE_VERSION_1,
        ),
    )

    /** Must be called in every onCreate of the activity that may ask for access. */
    fun attach(activity: ComponentActivity) = client.registerActivityResultCallerForPermissions(activity)

    val permission: Flow<PermissionsState> get() = client.hasPermissions()

    /** Shows Google's own screens (account, house, devices). Returns true once access is granted. */
    suspend fun requestAccess(): Boolean {
        client.requestPermissions(forceLaunch = true)
        return client.hasPermissions().first() == PermissionsState.GRANTED
    }

    /** Devices by id, kept for the commands. */
    private val devices = HashMap<String, HomeDevice>()

    /** Reads the house once. Right after start the SDK may first report an empty house: wait for the real one. */
    suspend fun load(): Pair<List<Room>, List<Media>> = withTimeout(20_000) {
        val structure = client.structures().first { it.isNotEmpty() }.first()
        val roomNames = structure.rooms().first().associate { it.id to it.name }
        val all = structure.devices().first { it.isNotEmpty() }
        synchronized(devices) { devices.clear(); all.forEach { devices[it.id.id] = it } }
        val lights = mutableListOf<Pair<String?, Light>>()
        val media = mutableListOf<Media>()
        for (device in all) {
            val types = device.types().first()
            val traits = types.flatMap { it.traits() }
            val online = device.sourceConnectivity.connectivityState != ConnectivityState.OFFLINE
            val onOff = traits.filterIsInstance<OnOff>().firstOrNull()
            val level = traits.filterIsInstance<LevelControl>().firstOrNull()
            val room = device.roomId?.let { roomNames[it] }
            when {
                types.any { it is SpeakerDevice || it is GoogleTVDevice || it is GoogleDisplayDevice } -> media += Media(
                    id = device.id.id,
                    name = device.name,
                    room = room,
                    online = online,
                    on = onOff?.onOff,
                    volume = level?.currentLevel?.let { it.toInt() / 254f },
                    playing = null,
                )
                onOff != null && types.any { it is OnOffLightDevice || it is DimmableLightDevice || it is ColorTemperatureLightDevice || it is ExtendedColorLightDevice || it is OnOffPluginUnitDevice } ->
                    lights += room to Light(
                        id = device.id.id,
                        name = device.name,
                        on = onOff.onOff == true,
                        level = if (types.any { it is OnOffPluginUnitDevice }) null else level?.currentLevel?.let { it.toInt() / 254f },
                        plug = types.any { it is OnOffPluginUnitDevice },
                        reachable = online,
                        source = Source.GOOGLE,
                        whites = types.any { it is ColorTemperatureLightDevice || it is ExtendedColorLightDevice },
                        colors = types.any { it is ExtendedColorLightDevice },
                        color = traits.filterIsInstance<ColorControl>().firstOrNull()?.let(::colorOf),
                    )
            }
        }
        val rooms = lights.groupBy({ it.first }, { it.second })
            .map { (name, list) -> Room(id = "google:${name.orEmpty()}", name = name.orEmpty(), lights = list.sortedBy { it.name.lowercase() }, source = Source.GOOGLE) }
            .sortedBy { it.name.lowercase() }
        rooms to media.sortedBy { it.name.lowercase() }
    }

    private fun colorOf(control: ColorControl): LightColor? = runCatching {
        if (control.colorMode == ColorControlTrait.ColorModeEnum.ColorTemperatureMireds) {
            control.colorTemperatureMireds?.let { LightColor.White(it.toInt()) }
        } else {
            val x = control.currentX
            val y = control.currentY
            if (x == null || y == null) null else LightColor.Xy(x.toInt() / 65536f, y.toInt() / 65536f)
        }
    }.getOrNull()

    /** A white or a colour, as the bridge takes them (mireds, or a CIE xy point as Matter counts it). The light must be on. */
    suspend fun setColor(id: String, color: LightColor) = retry {
        val control = trait(id).filterIsInstance<ColorControl>().first()
        val none = ColorControlTrait.OptionsBitmap()
        when (color) {
            is LightColor.White -> control.moveToColorTemperature(color.mirek.toUShort(), 4u, none, none)
            is LightColor.Xy -> control.moveToColor(matter(color.x), matter(color.y), 4u, none, none)
        }
    }

    private fun matter(value: Float): UShort = (value * 65536f).toInt().coerceIn(0, 65279).toUShort()

    /** Google's passing errors come now and then: an order is tried up to four times. */
    private suspend fun <T> retry(block: suspend () -> T): T {
        repeat(3) { attempt ->
            try {
                return block()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                delay(600L * (attempt + 1))
            }
        }
        return block()
    }

    private suspend fun trait(id: String): List<Trait> {
        val device = synchronized(devices) { devices[id] } ?: error("Unknown Google Home device")
        return device.types().first().flatMap { it.traits() }
    }

    suspend fun setOn(id: String, on: Boolean) = retry {
        val onOff = trait(id).filterIsInstance<OnOff>().first()
        if (on) onOff.on() else onOff.off()
    }

    /** Brightness of a light (0..1; 0 turns it off). */
    suspend fun setLevel(id: String, level: Float) = retry {
        val control = trait(id).filterIsInstance<LevelControl>().first()
        control.moveToLevelWithOnOff((level * 254).toInt().coerceIn(0, 254).toUByte(), null, LevelControlTrait.OptionsBitmap(), LevelControlTrait.OptionsBitmap())
    }

    /** Volume of a speaker (0..1). */
    suspend fun setVolume(id: String, volume: Float) = retry {
        val control = trait(id).filterIsInstance<LevelControl>().first()
        control.moveToLevel((volume * 254).toInt().coerceIn(0, 254).toUByte(), null, LevelControlTrait.OptionsBitmap(), LevelControlTrait.OptionsBitmap())
    }

    companion object {
        private val TYPES: List<DeviceTypeFactory<out DeviceType>> = listOf(
            ColorTemperatureLightDevice, DimmableLightDevice, ExtendedColorLightDevice, OnOffLightDevice, OnOffPluginUnitDevice,
            GoogleDisplayDevice, GoogleTVDevice, SpeakerDevice, RootNodeDevice,
        )
        private val TRAITS: List<TraitFactory<out Trait>> = listOf(
            BasicInformation, ColorControl, ExtendedColorControl, ExtendedLevelControl, ExtendedMediaPlayback, LevelControl, LightEffects,
            MediaActivityState, MediaPlayback, OnOff,
        )
    }
}
