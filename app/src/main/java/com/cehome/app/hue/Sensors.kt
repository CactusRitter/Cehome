package com.cehome.app.hue

import com.cehome.app.home.Sensor
import com.cehome.app.home.SensorKind
import org.json.JSONObject

/**
 * The Hue sensors (motion, temperature, light level) that belong to the devices in [deviceIds], read from the bridge's
 * resources. A house without sensors gives an empty list and nothing is shown. The bridge reports each value either
 * directly or inside a "…_report" object, depending on its firmware: both are read.
 */
internal fun parseSensors(resources: Collection<JSONObject>, deviceIds: Set<String>): List<Sensor> {
    fun JSONObject.owner() = optJSONObject("owner")?.optString("rid")
    return resources.mapNotNull { r ->
        val device = r.owner()?.takeIf { it in deviceIds } ?: return@mapNotNull null
        val id = r.optString("id")
        when (r.optString("type")) {
            "motion" -> {
                val moving = r.optJSONObject("motion_report")?.optBoolean("motion")
                    ?: r.optJSONObject("motion")?.optBoolean("motion")
                moving?.let { Sensor(id, device, SensorKind.MOTION, if (it) 1.0 else 0.0) }
            }
            "temperature" -> {
                val c = r.optJSONObject("temperature_report")?.takeIf { it.has("temperature") }?.optDouble("temperature")
                    ?: r.optJSONObject("temperature")?.takeIf { it.optBoolean("temperature_valid", true) && it.has("temperature") }?.optDouble("temperature")
                c?.let { Sensor(id, device, SensorKind.TEMPERATURE, it) }
            }
            "light_level" -> {
                val level = r.optJSONObject("light")?.takeIf { it.has("light_level") }?.optDouble("light_level")
                    ?: r.optJSONObject("light_level_report")?.takeIf { it.has("light_level") }?.optDouble("light_level")
                level?.let { Sensor(id, device, SensorKind.LIGHT, it) }
            }
            else -> null
        }
    }
}
