package com.cehome.app.routines

import com.cehome.app.TestApp
import com.cehome.app.home.LightColor
import com.cehome.app.hub.HubMode
import com.cehome.app.testApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The words of every kind of routine, in the three languages. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestApp::class)
class RoutineTextTest {
    private val room = DeviceRef("Salón")
    private val lamp = DeviceRef("Salón", "Techo")
    private val steps = listOf(
        Step.Lights(listOf(room, lamp), LightMode.ON, 40, LightColor.White(300), 90, 30), Step.Lights(listOf(lamp), LightMode.OFF), Step.Lights(listOf(lamp), LightMode.ADJUST, 5),
        Step.Scene("Salón", "Leer"), Step.AllOff, Step.Plug(lamp, true), Step.Plug(lamp, false), Step.Wait(5400), Step.Music("u", "Lista", "Nest"), Step.MusicPause, Step.MusicVolume(20),
        Step.Media("Nest", on = true, volume = 30), Step.Hub(true, 2, "Blu-ray", HubMode.DIRECT, 20), Step.Notify("Hola"), Step.Run("x", "Otra"),
    ) + HubMode.entries.map { Step.Hub(mode = it) }
    private val starters = listOf(
        Starter.At(TimeOfDay.Clock(435), setOf(1, 3)), Starter.At(TimeOfDay.Sun(true, -30)), Starter.At(TimeOfDay.Sun(false, 15), (1..5).toSet()), Starter.At(TimeOfDay.Clock(0), date = "2026-12-24"),
        Starter.Arrive, Starter.Leave, Starter.Changes(room, true), Starter.Changes(lamp, false),
    )
    private val conditions = listOf(
        Condition.Between(TimeOfDay.Sun(false), TimeOfDay.Clock(60)), Condition.Daylight(true), Condition.Daylight(false), Condition.Days(setOf(6, 7)), Condition.Dates(1224, 229),
        Condition.Presence(true), Condition.Presence(false),
    ) + DeviceState.entries.map { Condition.DeviceIs(lamp, it, 30) }

    @Test fun everythingHasItsWordsInEveryLanguage() {
        for (language in listOf("en", "es", "de")) {
            RuntimeEnvironment.setQualifiers(language)
            val app = testApp()
            val words = steps.map { RoutineText.step(app, it).toList() } + starters.map { RoutineText.starter(app, it).toList() } + conditions.map { RoutineText.condition(app, it).toList() } +
                listOf(listOf(RoutineText.summary(app, Routine("a", "A"))), listOf(RoutineText.summary(app, Routine("a", "A", steps = steps))),
                    listOf(RoutineText.summary(app, Routine("a", "A", starters, conditions, steps = steps))))
            for (w in words) {
                assertFalse("$language $w", w.first().isBlank())
                // A forgotten "%1$s" or a null in a sentence.
                for (text in w) assertFalse("$language: $text", '$' in text || "%s" in text || "null" in text)
            }
        }
    }

    @Test fun spanishAsItIsRead() {
        RuntimeEnvironment.setQualifiers("es")
        val app = testApp()
        assertEquals("Techo, Mesa y Flexo", RoutineText.list(app, listOf("Techo", "Mesa", "Flexo")))
        assertTrue(RoutineText.at(app, TimeOfDay.Clock(435)).contains("07:15"))
        assertTrue(RoutineText.at(app, TimeOfDay.Sun(true, -30)).startsWith("30 min antes"))
        assertTrue(RoutineText.dayOfYear(app, 229).startsWith("29 "))
    }

    @Test fun howLong() {
        assertEquals(listOf("0 s", "59 s", "1 min", "1 min 30 s", "90 min", "1 h", "2 h"), listOf(0, 59, 60, 90, 5400, 3600, 7200).map(RoutineText::duration))
    }
}
