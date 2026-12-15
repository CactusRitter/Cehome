package com.cehome.app.hue

import com.cehome.app.home.SensorKind
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SensorsTest {
    private fun r(json: String) = JSONObject(json)

    @Test
    fun readsTemperatureMotionAndLightOfTheRoomsDevices() {
        val resources = listOf(
            r("""{"id":"t1","type":"temperature","owner":{"rid":"d1"},"temperature":{"temperature":21.4,"temperature_valid":true}}"""),
            r("""{"id":"m1","type":"motion","owner":{"rid":"d1"},"motion":{"motion":true,"motion_valid":true}}"""),
            r("""{"id":"l1","type":"light_level","owner":{"rid":"d1"},"light":{"light_level":12000,"light_level_valid":true}}"""),
            r("""{"id":"t2","type":"temperature","owner":{"rid":"other"},"temperature":{"temperature":5.0}}"""),
        )
        val sensors = parseSensors(resources, setOf("d1"))
        assertEquals(listOf(SensorKind.TEMPERATURE, SensorKind.MOTION, SensorKind.LIGHT), sensors.map { it.kind })
        assertEquals(21.4, sensors[0].value, 0.001)
        assertEquals(1.0, sensors[1].value, 0.0)
    }

    @Test
    fun readsTheNewerReportFormat() {
        val resources = listOf(
            r("""{"id":"t1","type":"temperature","owner":{"rid":"d1"},"temperature":{"temperature_report":{"temperature":19.5}}}"""),
            r("""{"id":"t3","type":"temperature","owner":{"rid":"d1"},"temperature_report":{"changed":"x","temperature":19.5}}"""),
            r("""{"id":"m1","type":"motion","owner":{"rid":"d1"},"motion_report":{"motion":false}}"""),
        )
        val sensors = parseSensors(resources, setOf("d1"))
        assertEquals(listOf(SensorKind.TEMPERATURE, SensorKind.MOTION), sensors.map { it.kind })
        assertEquals(0.0, sensors[1].value, 0.0)
    }

    @Test
    fun aHouseWithoutSensorsGivesNothing() {
        val lights = listOf(r("""{"id":"x","type":"light","owner":{"rid":"d1"}}"""))
        assertTrue(parseSensors(lights, setOf("d1")).isEmpty())
    }
}
