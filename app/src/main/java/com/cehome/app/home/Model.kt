package com.cehome.app.home

/** Where a light is controlled from: the Hue Bridge on the home network, or Google Home through Google's cloud. */
/** CLOUD only says how the house was read ([HomeState.lightsFrom]): its lights are the bridge's, HUE. */
enum class Source { HUE, CLOUD, GOOGLE }

/** A colour to give a light: a white of [White.mirek] (higher is warmer) or a point of the CIE xy plane. */
sealed interface LightColor {
    data class White(val mirek: Int) : LightColor
    data class Xy(val x: Float, val y: Float) : LightColor
}

/** One light or plug. [level] is 0..1, null when it cannot be dimmed (a plug, an on/off light). */
data class Light(
    val id: String,
    val name: String,
    val on: Boolean,
    val level: Float?,
    val plug: Boolean,
    val reachable: Boolean,
    val source: Source,
    /** The bridge's archetype ("table_shade", "ceiling_round"…): chooses the icon. Empty through Google Home. */
    val kind: String = "",
    /** What the light can do (only known through the bridge) and what it shows now. */
    val whites: Boolean = false,
    val colors: Boolean = false,
    val color: LightColor? = null,
    /** A plug that feeds a lamp, chosen by hand in Settings → Plugs: it then goes with the room's lights. */
    val asLight: Boolean = false,
)

/** How a plug is remembered in Settings → Plugs: the same at home and away. */
fun plugKey(room: Room, light: Light) = room.name + "/" + light.name

/** What a Hue sensor reports: motion (1 = movement), temperature in °C, light level (Hue's log scale). */
enum class SensorKind { MOTION, TEMPERATURE, LIGHT }

data class Sensor(val id: String, val device: String, val kind: SensorKind, val value: Double)

data class Scene(val id: String, val name: String, val active: Boolean)

/** A room of the house: its lights and, with the bridge, its Hue scenes and its group (on/off of the whole room). */
data class Room(
    val id: String,
    val name: String,
    val lights: List<Light>,
    val scenes: List<Scene> = emptyList(),
    /** The Hue grouped_light of the room; null through Google Home (the room is switched light by light). */
    val groupId: String? = null,
    val source: Source,
    /** Hue sensors of the room; empty in a house without them. */
    val sensors: List<Sensor> = emptyList(),
) {
    /** °C of the first temperature sensor, if the room has one. */
    val temperature: Double? get() = sensors.firstOrNull { it.kind == SensorKind.TEMPERATURE }?.value

    /** True while a motion sensor sees movement; null without one. */
    val motion: Boolean? get() = sensors.filter { it.kind == SensorKind.MOTION }.takeIf { it.isNotEmpty() }?.any { it.value > 0.5 }

    /**
     * The lights without the plugs. Whatever acts on the whole room (its button, routines, "all off", the widget, timers,
     * brightness, colour) touches only these: a plug can feed a computer that must be switched in a set order, by hand.
     */
    val lamps: List<Light> get() = lights.filter { !it.plug || it.asLight }

    val anyOn: Boolean get() = lamps.any { it.on && it.reachable }

    /** True if a plug belongs to the room (its timer would reach it: the room has none then). */
    val hasPlug: Boolean get() = lights.any { it.plug && !it.asLight }

    /** The room's brightness: the mean of its dimmable lights that are on, null if none can be dimmed. */
    val level: Float?
        get() = lights.filter { it.level != null && it.on }.map { it.level!! }.takeIf { it.isNotEmpty() }?.average()?.toFloat()
            ?: if (lights.any { it.level != null }) 0f else null
}

/** A speaker, a TV or a projector known to Google Home. [volume] is 0..1, null when it cannot be read or set. */
data class Media(
    val id: String,
    val name: String,
    val room: String?,
    val online: Boolean,
    val on: Boolean?,
    val volume: Float?,
    val playing: Boolean?,
    /** A TV or a projector: switched off, Google Home cannot reach it. */
    val screen: Boolean = false,
)

/** What Cehome shows. */
data class HomeState(
    val rooms: List<Room> = emptyList(),
    val media: List<Media> = emptyList(),
    /** Where the lights come from right now; null while nothing is connected. */
    val lightsFrom: Source? = null,
    val loading: Boolean = true,
    /** A short reason when the house cannot be reached (no bridge on this network and no Google Home access…). */
    val problem: Problem? = null,
    /** The stretch of looking at the house this belongs to: a change only counts within one (see [HouseWatch]). */
    val session: Int = 0,
)

enum class Problem { NOT_SET_UP, UNREACHABLE }
