package com.cehome.app

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.google.home.DeviceType
import com.google.home.DeviceTypeFactory
import com.google.home.FactoryRegistry
import com.google.home.Home
import com.google.home.HomeClient
import com.google.home.HomeConfig
import com.google.home.Trait
import com.google.home.TraitFactory
import com.google.home.google.AreaAttendanceState
import com.google.home.google.AreaPresenceState
import com.google.home.google.Assistant
import com.google.home.google.AssistantBroadcast
import com.google.home.google.AssistantFulfillment
import com.google.home.google.ExtendedApplicationLauncher
import com.google.home.google.ExtendedBasicInformation
import com.google.home.google.ExtendedColorControl
import com.google.home.google.ExtendedLevelControl
import com.google.home.google.ExtendedMediaInput
import com.google.home.google.ExtendedMediaPlayback
import com.google.home.google.GoogleDisplayDevice
import com.google.home.google.GoogleTVDevice
import com.google.home.google.LightEffects
import com.google.home.google.MediaActivityState
import com.google.home.google.Notification
import com.google.home.google.PresetMessage
import com.google.home.google.Time
import com.google.home.google.UserPresenceSettings
import com.google.home.google.VoiceStarter
import com.google.home.google.Volume
import com.google.home.matter.standard.AudioOutput
import com.google.home.matter.standard.BasicInformation
import com.google.home.matter.standard.BooleanState
import com.google.home.matter.standard.ColorControl
import com.google.home.matter.standard.ColorTemperatureLightDevice
import com.google.home.matter.standard.ContactSensorDevice
import com.google.home.matter.standard.DimmableLightDevice
import com.google.home.matter.standard.ExtendedColorLightDevice
import com.google.home.matter.standard.GenericSwitchDevice
import com.google.home.matter.standard.IlluminanceMeasurement
import com.google.home.matter.standard.LevelControl
import com.google.home.matter.standard.LightSensorDevice
import com.google.home.matter.standard.MediaInput
import com.google.home.matter.standard.MediaPlayback
import com.google.home.matter.standard.OccupancySensing
import com.google.home.matter.standard.OccupancySensorDevice
import com.google.home.matter.standard.OnOff
import com.google.home.matter.standard.OnOffLightDevice
import com.google.home.matter.standard.OnOffLightSwitchDevice
import com.google.home.matter.standard.OnOffPluginUnitDevice
import com.google.home.matter.standard.OnOffSensorDevice
import com.google.home.matter.standard.RootNodeDevice
import com.google.home.matter.standard.SpeakerDevice
import com.google.home.matter.standard.TemperatureMeasurement
import com.google.home.matter.standard.TemperatureSensorDevice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * First test of the Google Home APIs: asks for access, then writes everything the home exposes (rooms, devices, their
 * types and traits with their current values, automations) to the screen, to logcat and to files/home.txt.
 */
class MainActivity : ComponentActivity() {
    private lateinit var client: HomeClient
    private var report by mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val types: List<DeviceTypeFactory<out DeviceType>> = listOf(
            ColorTemperatureLightDevice, ContactSensorDevice, DimmableLightDevice, ExtendedColorLightDevice, GenericSwitchDevice,
            GoogleDisplayDevice, GoogleTVDevice, LightSensorDevice, OccupancySensorDevice, OnOffLightDevice, OnOffLightSwitchDevice,
            OnOffPluginUnitDevice, OnOffSensorDevice, RootNodeDevice, SpeakerDevice, TemperatureSensorDevice,
        )
        val traits: List<TraitFactory<out Trait>> = listOf(
            AreaAttendanceState, AreaPresenceState, UserPresenceSettings, Assistant, AssistantBroadcast, AssistantFulfillment, AudioOutput,
            BasicInformation, BooleanState, ColorControl, ExtendedApplicationLauncher, ExtendedBasicInformation, ExtendedColorControl,
            ExtendedLevelControl, ExtendedMediaInput, ExtendedMediaPlayback, IlluminanceMeasurement, LevelControl, LightEffects,
            MediaActivityState, MediaInput, MediaPlayback, Notification, OccupancySensing, OnOff, PresetMessage, TemperatureMeasurement,
            Time, VoiceStarter, Volume,
        )
        client = Home.getClient(
            this,
            HomeConfig(
                coroutineContext = Dispatchers.IO,
                factoryRegistry = FactoryRegistry(types = types, traits = traits),
                homePlatformScope = HomeConfig.HomePlatformScope.HOME_PLATFORM_SCOPE_VERSION_1,
            ),
        )
        client.registerActivityResultCallerForPermissions(this)
        blinkFrom(intent)
        setContent {
            MaterialTheme {
                Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState())) {
                    Button({ lifecycleScope.launch { log("permissions: " + runCatching { client.requestPermissions(forceLaunch = true) }.fold({ "${it.status} ${it.errorMessage}" }, { it.toString() })); dump() } }) {
                        Text(stringResource(R.string.grant))
                    }
                    Button({ lifecycleScope.launch(Dispatchers.IO) { dump() } }) { Text(stringResource(R.string.read)) }
                    Text(report, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        blinkFrom(intent)
    }

    /** Test of a command: `am start -e blink "<device>" -e room "<room>"` turns that light on, waits, and turns it off. */
    private fun blinkFrom(intent: android.content.Intent?) {
        intent?.getStringExtra("set")?.let { name ->
            val on = intent.getBooleanExtra("on", false)
            val room = intent.getStringExtra("room")
            intent.removeExtra("set")
            lifecycleScope.launch(Dispatchers.IO) { set(name, room, on) }
            return
        }
        val name = intent?.getStringExtra("blink") ?: return
        val room = intent.getStringExtra("room")
        intent.removeExtra("blink")
        lifecycleScope.launch(Dispatchers.IO) { blink(name, room, intent.getIntExtra("hold", 5)) }
    }

    private suspend fun blink(name: String, room: String?, hold: Int) {
        try {
            val structure = client.structures().first { it.isNotEmpty() }.first()
            val rooms = structure.rooms().first { it.isNotEmpty() }.associate { it.id to it.name }
            val device = structure.devices().first { all -> all.any { it.name == name } }.first { it.name == name && (room == null || rooms[it.roomId] == room) }
            val onOff = device.types().first().flatMap { it.traits() }.filterIsInstance<OnOff>().first()
            log("blink: '$name' is on=${onOff.onOff}")
            var t = System.currentTimeMillis()
            onOff.on()
            log("blink: on() sent in ${System.currentTimeMillis() - t} ms")
            kotlinx.coroutines.delay(4_000)
            val mid = structure.devices().first().first { it.id == device.id }.types().first().flatMap { it.traits() }.filterIsInstance<OnOff>().first()
            log("blink: after on, on=${mid.onOff}")
            kotlinx.coroutines.delay(hold * 1000L)
            t = System.currentTimeMillis()
            onOff.off()
            log("blink: off() sent in ${System.currentTimeMillis() - t} ms")
            kotlinx.coroutines.delay(2_000)
            val now = device.types().first().flatMap { it.traits() }.filterIsInstance<OnOff>().first()
            log("blink: now on=${now.onOff}")
        } catch (e: com.google.home.HomeException) {
            log("blink ERROR $e " + e.subErrors.entries.joinToString { (k, v) -> k.takeLast(60) + " -> " + v.toString() + " " + runCatching { v.javaClass.declaredFields.joinToString { f -> f.isAccessible = true; f.name + "=" + f.get(v) } }.getOrDefault("") })
        } catch (e: Throwable) {
            log("blink ERROR $e")
        }
    }

    /** `am start -e set "<device>" -e room "<room>" --ez on true|false`: one command, then the state Google reports. */
    private suspend fun set(name: String, room: String?, on: Boolean) {
        try {
            val structure = client.structures().first { it.isNotEmpty() }.first()
            val rooms = structure.rooms().first { it.isNotEmpty() }.associate { it.id to it.name }
            val device = structure.devices().first { all -> all.any { it.name == name } }.first { it.name == name && (room == null || rooms[it.roomId] == room) }
            val onOff = device.types().first().flatMap { it.traits() }.filterIsInstance<OnOff>().first()
            log("set: '$name' is on=${onOff.onOff}, sending on=$on")
            if (on) onOff.on() else onOff.off()
            kotlinx.coroutines.delay(3_000)
            val now = structure.devices().first().first { it.id == device.id }.types().first().flatMap { it.traits() }.filterIsInstance<OnOff>().first()
            log("set: done, now on=${now.onOff}")
        } catch (e: Throwable) {
            log("set ERROR $e")
        }
    }

    private fun log(line: String) {
        Log.i("Cehome", line)
        report += line + "\n"
        java.io.File(filesDir, "home.txt").appendText(line + "\n")
    }

    private suspend fun dump() {
        java.io.File(filesDir, "home.txt").delete()
        report = ""
        try {
            log("permissions state: " + withTimeoutOrNull(10_000) { client.hasPermissions().first() })
            val structures = client.structures().first()
            log("structures: ${structures.size}")
            for (structure in structures) {
                log("== STRUCTURE ${structure.name}")
                val rooms = structure.rooms().first().associate { it.id to it.name }
                log("rooms: ${rooms.values}")
                for (device in structure.devices().first()) {
                    log("=== DEVICE '${device.name}' room=${rooms[device.roomId]} matter=${device.isMatterDevice} conn=${device.sourceConnectivity}")
                    val deviceTypes = withTimeoutOrNull(10_000) { device.types().first() }.orEmpty()
                    for (type in deviceTypes) {
                        log("  type ${type.factory} primary=${type.metadata.isPrimaryType} conn=${type.metadata.sourceConnectivity}")
                        for (trait in type.traits()) {
                            log("    trait ${trait.factory}: " + trait.toString().replace("\n", " ").take(1500))
                        }
                    }
                }
                runCatching {
                    val automations = structure.automations().first()
                    log("automations: " + automations.map { it.name })
                }.onFailure { log("automations: $it") }
            }
            log("DONE")
        } catch (e: Throwable) {
            log("ERROR $e")
        }
    }
}
