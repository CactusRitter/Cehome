package com.cehome.app.hue

import com.cehome.app.home.Light
import com.cehome.app.home.Room
import com.cehome.app.home.Source
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Plugs (a mini PC and its graphics card) must never follow an order given to a whole room or scene. */
class PlugSafetyTest {
    private fun light(id: String, on: Boolean, plug: Boolean) = Light(id, id, on, if (plug) null else 0.5f, plug, true, Source.HUE)

    @Test fun roomActsOnlyOnItsLamps() {
        val room = Room("r", "Sala de juegos", listOf(light("lamp", false, false), light("pc", true, true), light("gpu", true, true)), source = Source.HUE)
        assertEquals(listOf("lamp"), room.lamps.map { it.id })
        // Plugs on and the lamp off: the room counts as off, so its button turns lights on and never "off" the plugs.
        assertFalse(room.anyOn)
        assertTrue(room.hasPlug)
    }

    @Test fun sceneLeavesPlugsOut() {
        fun res(id: String, json: String) = id to JSONObject(json).put("id", id)
        val resources = mapOf(
            res("l1", """{"type":"light","metadata":{"archetype":"ceiling_round"},"dimming":{"brightness":50}}"""),
            res("p1", """{"type":"light","metadata":{"archetype":"plug"}}"""),
            res("p2", """{"type":"light","metadata":{"archetype":"classic_bulb"}}"""),
        )
        val scene = JSONObject(
            """{"type":"scene","actions":[
              {"target":{"rid":"l1"},"action":{"on":{"on":true},"dimming":{"brightness":80}}},
              {"target":{"rid":"p1"},"action":{"on":{"on":true}}},
              {"target":{"rid":"p2"},"action":{"on":{"on":false}}}]}""",
        )
        val steps = lightSteps(scene, resources)
        assertEquals(listOf("l1"), steps.lights.map { it.first })
        assertEquals(2, steps.skipped)
        assertEquals(80.0, steps.lights.single().second.getJSONObject("dimming").getDouble("brightness"), 0.0)
    }

    @Test fun plugTreatedAsLightJoinsTheRoomAndScenes() {
        val lampPlug = light("lampPlug", false, true).copy(asLight = true)
        val room = Room("r", "Salón", listOf(light("lamp", false, false), lampPlug, light("pc", true, true)), source = Source.HUE)
        assertEquals(listOf("lamp", "lampPlug"), room.lamps.map { it.id })
        assertTrue(room.hasPlug)
        fun res(id: String, json: String) = id to JSONObject(json).put("id", id)
        val resources = mapOf(
            res("p1", """{"type":"light","metadata":{"archetype":"plug"}}"""),
            res("p2", """{"type":"light","metadata":{"archetype":"plug"}}"""),
        )
        val scene = JSONObject(
            """{"type":"scene","actions":[
              {"target":{"rid":"p1"},"action":{"on":{"on":true}}},
              {"target":{"rid":"p2"},"action":{"on":{"on":true}}}]}""",
        )
        val steps = lightSteps(scene, resources, setOf("p1"))
        assertEquals(listOf("p1"), steps.lights.map { it.first })
        assertEquals(1, steps.skipped)
    }

    @Test fun chosenSceneIsTheOnlyOneMarked() {
        fun res(id: String, json: String) = id to JSONObject(json).put("id", id)
        val resources = mapOf(
            res("a", """{"type":"scene","group":{"rid":"room"},"status":{"active":"static"}}"""),
            res("b", """{"type":"scene","group":{"rid":"room"},"status":{"active":"inactive"}}"""),
            res("c", """{"type":"scene","group":{"rid":"other"},"status":{"active":"static"}}"""),
        )
        markActive(resources, "b")
        assertEquals("inactive", resources.getValue("a").getJSONObject("status").getString("active"))
        assertEquals("static", resources.getValue("b").getJSONObject("status").getString("active"))
        assertEquals("static", resources.getValue("c").getJSONObject("status").getString("active"))
    }
}
