package com.cehome.app.routines

import android.content.Context
import com.cehome.app.TestApp
import com.cehome.app.testApp
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What is kept of the routines, read again as after closing Cehome. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestApp::class)
class RoutineStoreTest {
    private val app = testApp()
    private val store = RoutineStore(app)
    private fun again() = RoutineStore(app)
    private fun routine(id: String, vararg steps: Step = arrayOf(Step.AllOff)) = Routine(id, id.uppercase(), listOf(Starter.Arrive), steps = steps.toList())

    @Test fun routinesAreSavedInTheirOrderAndDeletedWithTheirHistory() {
        listOf("a", "b", "c").forEach { store.save(routine(it)) }
        store.save(routine("b").copy(name = "Otra"))
        store.record("b", RunRecord(5, false, "Paso"))
        store.skip("b", SKIP_OFF, at = 6)
        assertEquals(listOf("A", "Otra", "C"), again().routines.value.map { it.name })
        assertEquals(RunRecord(5, false, "Paso"), again().history.value["b"]!!.single())
        assertEquals(SkipRecord("b", 6, SKIP_OFF), again().skips.value.single())
        store.delete("b")
        assertEquals(listOf("a", "c"), again().routines.value.map { it.id })
        assertTrue(again().history.value.isEmpty())
        assertTrue(again().skips.value.isEmpty())
    }

    @Test fun theHistoryAndTheListOfSkipsStayShort() {
        store.save(routine("a"))
        repeat(25) { store.record("a", RunRecord(it.toLong(), true)) }
        assertEquals((24L downTo 15L).toList(), again().history.value["a"]!!.map { it.at })
        repeat(60) { store.skip("r$it", SKIP_LATE, at = it.toLong()) }
        assertEquals(RoutineStore.SKIPS, again().skips.value.size)
        assertEquals("r59", again().skips.value.first().id)
    }

    @Test fun theSameReasonIsNotedOnceInAWhile() {
        val minute = 60_000L
        store.skip("a", SKIP_CONDITION, "De noche", at = 0)
        store.skip("a", SKIP_CONDITION, "De noche", at = 29 * minute)
        assertEquals(1, store.skips.value.size)
        store.skip("a", SKIP_CONDITION, "En casa", at = 29 * minute)
        store.skip("a", SKIP_CONDITION, "En casa", at = 60 * minute)
        assertEquals(3, store.skips.value.size)
    }

    @Test fun anotherHomeForgetsWhereThePhoneWas() {
        assertNull(store.presence)
        store.setPlace(HomePlace(48.21, 16.37))
        store.presence = true
        store.setPlace(HomePlace(48.21, 16.37, radius = 300f, address = "Aquí"))
        assertEquals(true, again().presence)
        assertEquals("Aquí", again().place.value!!.address)
        store.setPlace(HomePlace(40.42, -3.70))
        assertNull(again().presence)
        store.setPlace(null)
        assertNull(again().place.value)
    }

    @Test fun aDepartureIsUndoneByComingBack() {
        store.presence = true
        store.leaving = true
        assertEquals(true, store.arrived())
        assertFalse(store.left())
        assertEquals(true, again().presence)
        store.leaving = true
        assertTrue(store.left())
        assertEquals(false, again().presence)
    }

    @Test fun aBackupBringsBackTheRoutinesAndHome() {
        store.save(routine("a", Step.Wait(5), Step.Notify("Hola")))
        store.setPlace(HomePlace(48.21, 16.37, 200f, "Casa"))
        val backup = JSONObject(store.exportJson().toString())
        store.save(routine("b"))
        store.record("b", RunRecord(1, true))
        store.delete("a")
        store.setPlace(null)
        assertEquals(1, store.restore(backup))
        assertEquals(listOf(Step.Wait(5), Step.Notify("Hola")), again().routines.value.single().steps)
        assertEquals(HomePlace(48.21, 16.37, 200f, "Casa"), again().place.value)
        assertTrue(again().history.value.isEmpty())
    }

    @Test fun aBackupWithoutRoutinesDoesNotEmptyTheOnesHere() {
        store.save(routine("a"))
        store.setPlace(HomePlace(48.21, 16.37))
        runCatching { store.restore(JSONObject("""{"something":"else"}""")) }
        assertEquals(1, again().routines.value.size)
        assertEquals(48.21, again().place.value!!.latitude, 0.0)
    }

    /** "Only if nobody is home" lost on the way would leave a routine that always runs. */
    @Test fun aRoutineWithSomethingThatCannotBeReadIsLeftOff() {
        val json = RoutineJson.toJson(routine("a").copy(conditions = listOf(Condition.Presence(false), Condition.Days(setOf(1)))))
        fun read(change: JSONObject.() -> Unit) = RoutineJson.fromJson(JSONObject(json.toString()).apply(change), "", "")
        assertTrue(read {}.enabled)
        val condition = read { getJSONArray("conditions").put(0, JSONObject().put("type", "weather")) }
        assertFalse(condition.enabled)
        assertEquals(listOf(Condition.Days(setOf(1))), condition.conditions)
        assertFalse(read { getJSONArray("steps").put(JSONObject().put("type", "coffee")) }.enabled)
        assertFalse(read { put("starters", JSONArray().put(JSONObject().put("type", "at"))) }.enabled)
    }

    @Test fun theRoutinesOfTheFirstVersionAreConvertedOnceAndKept() {
        val old = """[{"trigger":"ARRIVE","id":"ARRIVE","name":"","enabled":true,"actions":[{"type":"all_off"}]},{"trigger":"LEAVE","id":"LEAVE","name":"","enabled":false,"actions":[]}]"""
        val prefs = app.getSharedPreferences("routines", Context.MODE_PRIVATE)
        prefs.edit().putString("routines", old).commit()
        assertEquals(listOf("ARRIVE"), again().routines.value.map { it.id })
        assertEquals(JSONArray(old).toString(), JSONArray(prefs.getString("routines_v1", null)).toString())
        assertFalse(prefs.getString("routines", "")!!.contains("trigger"))
    }

    @Test fun damagedDataIsNotAReasonToCrash() {
        app.getSharedPreferences("routines", Context.MODE_PRIVATE).edit()
            .putString("routines", "{oops").putString("history", "[]").putString("skips", "?").putString("home_place", "{}").putString("later", "x").commit()
        val s = again()
        assertTrue(s.routines.value.isEmpty() && s.history.value.isEmpty() && s.skips.value.isEmpty() && s.laters.all().isEmpty())
        assertNull(s.place.value)
    }
}
