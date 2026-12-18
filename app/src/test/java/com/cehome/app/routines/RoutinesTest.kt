package com.cehome.app.routines

import com.cehome.app.home.Light
import com.cehome.app.home.LightColor
import com.cehome.app.home.Room
import com.cehome.app.home.Source
import com.cehome.app.hub.HubMode
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class RoutinesTest {
    private val graz = HomePlace(47.07, 15.44)
    private val vienna = ZoneId.of("Europe/Vienna")

    private fun light(name: String, on: Boolean = false, plug: Boolean = false, level: Float? = if (plug) null else 0.5f) =
        Light(name, name, on, level, plug, true, Source.HUE)

    private val rooms = listOf(
        Room("1", "Dormitorio", listOf(light("Mesa de noche"), light("Luz de pie", on = true, level = 0.8f)), source = Source.HUE),
        Room("2", "Sala de juegos", listOf(light("Techo"), light("Mini PC", on = true, plug = true), light("Gráfica", plug = true)), source = Source.HUE),
    )

    @Test fun everyKindSurvivesJson() {
        val r = Routine(
            "r1", "Todo",
            starters = listOf(Starter.At(TimeOfDay.Clock(435), (1..5).toSet()), Starter.At(TimeOfDay.Sun(false, -30), date = "2026-12-24"), Starter.Arrive, Starter.Leave, Starter.Changes(DeviceRef("Dormitorio", "Mesa de noche"), true)),
            conditions = listOf(
                Condition.Between(TimeOfDay.Sun(false), TimeOfDay.Sun(true, 15)), Condition.Daylight(false), Condition.Days(setOf(6, 7)),
                Condition.Dates(1224, 106), Condition.Presence(true), Condition.DeviceIs(DeviceRef("Sala de juegos", "Mini PC"), DeviceState.BELOW, 30),
            ),
            anyCondition = true,
            steps = listOf(
                Step.Lights(listOf(DeviceRef("Dormitorio"), DeviceRef("Dormitorio", "Luz de pie")), LightMode.ADJUST, 40, LightColor.Xy(0.3f, 0.4f), 60, 30),
                Step.Lights(listOf(DeviceRef("Dormitorio")), LightMode.ON, null, LightColor.White(370)),
                Step.Scene("Salón", "Leer"), Step.AllOff, Step.Plug(DeviceRef("Sala de juegos", "Gráfica"), true), Step.Wait(20),
                Step.Music("spotify:playlist:x", "Lista", "Nest"), Step.MusicPause, Step.MusicVolume(25),
                Step.Media("Proyector", on = false), Step.Media("Nest", volume = 30),
                Step.Hub(true, 2, "HDMI ARC", HubMode.DOLBY_MOVIE, 20), Step.Hub(on = false),
                Step.Notify("Hola"), Step.Run("r2", "Otra"),
            ),
            enabled = false, notify = true, quiet = 60,
        )
        val back = RoutineJson.fromJson(JSONObject(RoutineJson.toJson(r).toString()), "A", "L")
        assertEquals(r, back)
    }

    @Test fun oldRoutinesAreConverted() {
        val arrive = JSONObject("""{"trigger":"ARRIVE","id":"ARRIVE","name":"","enabled":true,"actions":[
            {"type":"room_on","room":"Salón","scene":"Leer"},{"type":"room_on","room":"Dormitorio","scene":null},{"type":"room_off","room":"Cocina"},{"type":"all_off"}]}""")
        val r = RoutineJson.fromJson(arrive, "Llegar a casa", "Salir de casa")
        assertEquals("Llegar a casa", r.name)
        assertEquals(listOf(Starter.Arrive), r.starters)
        assertTrue(r.enabled)
        assertEquals(
            listOf(Step.Scene("Salón", "Leer"), Step.Lights(listOf(DeviceRef("Dormitorio"))), Step.Lights(listOf(DeviceRef("Cocina")), LightMode.OFF), Step.AllOff),
            r.steps,
        )
        val manual = RoutineJson.fromJson(JSONObject("""{"trigger":"MANUAL","id":"m1","name":"Cine","enabled":false,"actions":[{"type":"music_pause"}]}"""), "A", "L")
        assertTrue(manual.manual)
        assertEquals("Cine", manual.name)
        assertEquals(listOf(Step.MusicPause), manual.steps)
    }

    @Test fun lightStepsNeverReachPlugs() {
        // The whole room: its lamp only.
        assertEquals(listOf("Techo"), RoutineRunner.lampsOf(listOf(DeviceRef("Sala de juegos")), rooms).map { it.name })
        // A plug named in a light step is left out.
        assertEquals(emptyList<String>(), RoutineRunner.lampsOf(listOf(DeviceRef("Sala de juegos", "Gráfica")), rooms).map { it.name })
        // Your example: three lamps at once, without repeating one named twice.
        assertEquals(
            listOf("Mesa de noche", "Luz de pie"),
            RoutineRunner.lampsOf(listOf(DeviceRef("Dormitorio", "Mesa de noche"), DeviceRef("Dormitorio", "Luz de pie"), DeviceRef("Dormitorio", "luz de pie")), rooms).map { it.name },
        )
        // A plug step finds its plug, and never a lamp.
        assertEquals("Gráfica", RoutineRunner.plugOf(DeviceRef("Sala de juegos", "Gráfica"), rooms)?.name)
        assertNull(RoutineRunner.plugOf(DeviceRef("Sala de juegos", "Techo"), rooms))
    }

    @Test fun sunInGraz() {
        // Mid-December in Graz the sun rises about 7:40 and sets about 16:15.
        val (rise, set) = RoutineTime.sun(LocalDate.of(2026, 12, 18), graz.latitude, graz.longitude, 60)!!
        assertTrue("rise $rise", rise in 7 * 60 + 30..7 * 60 + 50)
        assertTrue("set $set", set in 16 * 60 + 5..16 * 60 + 25)
        // Midsummer, with summer time: about 5:05 and 21:00.
        val (r2, s2) = RoutineTime.sun(LocalDate.of(2026, 6, 21), graz.latitude, graz.longitude, 120)!!
        assertTrue("rise $r2", r2 in 4 * 60 + 55..5 * 60 + 20)
        assertTrue("set $s2", s2 in 20 * 60 + 50..21 * 60 + 10)
    }

    @Test fun nextStart() {
        val friday = ZonedDateTime.of(2026, 12, 18, 8, 0, 0, 0, vienna)
        // Weekdays at 7:15: Friday's has passed, so Monday.
        assertEquals(ZonedDateTime.of(2026, 12, 21, 7, 15, 0, 0, vienna), RoutineTime.next(Starter.At(TimeOfDay.Clock(435), (1..5).toSet()), friday, null))
        // Sunset today, 30 minutes early.
        val sunset = RoutineTime.next(Starter.At(TimeOfDay.Sun(false, -30)), friday, graz)!!
        assertEquals(friday.toLocalDate(), sunset.toLocalDate())
        assertTrue(sunset.hour == 15)
        // The sun without a place never starts; a day that is over never again.
        assertNull(RoutineTime.next(Starter.At(TimeOfDay.Sun(false)), friday, null))
        assertNull(RoutineTime.next(Starter.At(TimeOfDay.Clock(600), date = "2026-12-17"), friday, null))
        assertEquals(ZonedDateTime.of(2026, 12, 24, 10, 0, 0, 0, vienna), RoutineTime.next(Starter.At(TimeOfDay.Clock(600), date = "2026-12-24"), friday, null))
    }

    @Test fun afterSunsetWhenArriving() {
        val example = Routine(
            "a", "Llegar a casa", listOf(Starter.Arrive),
            conditions = listOf(Condition.Between(TimeOfDay.Sun(false), TimeOfDay.Sun(true))),
            steps = listOf(Step.Lights(listOf(DeviceRef("Dormitorio", "Mesa de noche")))),
        )
        fun at(h: Int, m: Int) = ZonedDateTime.of(2026, 12, 18, h, m, 0, 0, vienna)
        assertFalse(RoutineRunner.conditionsHold(example, at(15, 0), graz, true, rooms))
        assertTrue(RoutineRunner.conditionsHold(example, at(18, 0), graz, true, rooms))
        assertTrue(RoutineRunner.conditionsHold(example, at(2, 0), graz, true, rooms))
        assertFalse(RoutineRunner.conditionsHold(example, at(9, 0), graz, true, rooms))
        // Without knowing where home is, a sun condition never holds.
        assertFalse(RoutineRunner.conditionsHold(example, at(18, 0), null, true, rooms))
    }

    @Test fun otherConditions() {
        val now = ZonedDateTime.of(2026, 12, 26, 12, 0, 0, 0, vienna) // a Saturday
        fun holds(vararg c: Condition, any: Boolean = false, presence: Boolean? = true) =
            RoutineRunner.conditionsHold(Routine("x", "x", conditions = c.toList(), anyCondition = any), now, graz, presence, rooms)
        assertTrue(holds(Condition.Days(setOf(6, 7))))
        assertFalse(holds(Condition.Days((1..5).toSet())))
        assertTrue(holds(Condition.Dates(1224, 106)))
        assertFalse(holds(Condition.Dates(201, 1130)))
        assertTrue(holds(Condition.Daylight(true)))
        assertFalse(holds(Condition.Presence(true), presence = null))
        assertTrue(holds(Condition.DeviceIs(DeviceRef("Sala de juegos", "Mini PC"), DeviceState.ON)))
        assertTrue(holds(Condition.DeviceIs(DeviceRef("Dormitorio", "Luz de pie"), DeviceState.ABOVE, 50)))
        assertFalse(holds(Condition.DeviceIs(DeviceRef("Dormitorio", "Luz de pie"), DeviceState.BELOW, 50)))
        assertTrue(holds(Condition.DeviceIs(DeviceRef("Dormitorio", "Mesa de noche"), DeviceState.OFF)))
        // All or any.
        assertFalse(holds(Condition.Days((1..5).toSet()), Condition.Presence(true)))
        assertTrue(holds(Condition.Days((1..5).toSet()), Condition.Presence(true), any = true))
    }

    @Test fun aLightTurningOnStartsItsRoutine() {
        val r = Routine("c", "Al encender", listOf(Starter.Changes(DeviceRef("Dormitorio", "Mesa de noche"), true)), steps = listOf(Step.Wait(1)))
        val after = rooms.map { room -> room.copy(lights = room.lights.map { if (it.name == "Mesa de noche") it.copy(on = true) else it }) }
        assertEquals(listOf("c"), RoutineRunner.changed(rooms, after, listOf(r)))
        assertEquals(emptyList<String>(), RoutineRunner.changed(after, rooms, listOf(r)))
        assertEquals(emptyList<String>(), RoutineRunner.changed(rooms, after, listOf(r.copy(enabled = false))))
    }
}
