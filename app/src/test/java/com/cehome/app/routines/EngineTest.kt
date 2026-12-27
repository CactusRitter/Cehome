package com.cehome.app.routines

import android.app.AlarmManager
import android.app.NotificationManager
import android.Manifest
import androidx.work.WorkManager
import com.cehome.app.FakeBridge
import com.cehome.app.TestApp
import com.cehome.app.googleLight
import com.cehome.app.home.LightColor
import com.cehome.app.home.Media
import com.cehome.app.home.Room
import com.cehome.app.home.Source
import com.cehome.app.onWifi
import com.cehome.app.pairWith
import com.cehome.app.testApp
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.ZonedDateTime

/** Routines run from beginning to end: with the bridge of a house, at home, and through Google Home, away. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestApp::class)
class EngineTest {
    private lateinit var app: TestApp
    private val bridge = FakeBridge()
    private val store get() = app.routines

    @Before fun atHome() {
        app = testApp()
        app.pairWith(bridge)
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    @After fun close() = bridge.close()

    private fun routine(vararg steps: Step, id: String = "r", change: Routine.() -> Routine = { this }) =
        Routine(id, "Prueba", listOf(Starter.Arrive), steps = steps.toList()).change().also(store::save)

    private fun run(id: String = "r", mode: String = "start", from: Int = 0, due: Long = System.currentTimeMillis(), cause: Cause = Cause.TIME, attempt: Int = 0) =
        runBlocking { RoutineRunner.work(app, id, mode, from, due, cause, "work-1", attempt) }

    private fun notices(): List<String> = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications.map { it.extras.getString("android.text").orEmpty() }
    private fun last() = store.history.value["r"]?.firstOrNull()
    private fun skipped() = store.skips.value.firstOrNull()?.reason

    // --- Steps ---

    @Test fun lightsGoAsTheStepSays() {
        routine(Step.Lights(listOf(DeviceRef("Salón"), DeviceRef("Dormitorio", "Mesa")), LightMode.ON, 40, LightColor.White(370), fade = 5))
        assertTrue(run())
        val order = bridge.orders.first { it.path == "light/l1" }.body
        assertTrue(order.getJSONObject("on").getBoolean("on"))
        assertEquals(40.0, order.getJSONObject("dimming").getDouble("brightness"), 0.01)
        assertEquals(370, order.getJSONObject("color_temperature").getInt("mirek"))
        assertEquals(5000, order.getJSONObject("dynamics").getInt("duration"))
        // This one cannot show whites: it only gets what it can do.
        assertFalse(bridge.orders.first { it.path == "light/l2" }.body.has("color_temperature"))
        assertTrue(bridge.touched("l3"))
        assertFalse(bridge.touched("l4"))
        assertTrue(last()!!.ok)
    }

    @Test fun atHomeTheLightsDoNotWaitForGoogleHome() {
        // The logs of 19, 20 and 26 December: 20 s in the dark on arriving, until Google Home was given up.
        app.googleHome.delay = 60_000
        routine(Step.Lights(listOf(DeviceRef("Salón")), LightMode.ON))
        val from = System.nanoTime()
        assertTrue(run())
        assertTrue((System.nanoTime() - from) / 1_000_000 < 10_000)
        assertEquals(true, bridge.on("l1"))
        assertEquals(0, app.googleHome.readings)
    }

    @Test fun aStepForASpeakerStillReadsGoogleHome() {
        app.googleHome.speakers = listOf(Media("m1", "Altavoz", "Salón", true, true, 0.4f, null))
        routine(Step.Lights(listOf(DeviceRef("Salón")), LightMode.ON), Step.Media("Altavoz", volume = 30))
        assertTrue(run())
        assertEquals(true, bridge.on("l1"))
        assertEquals(1, app.googleHome.readings)
        assertTrue(app.googleHome.orders.any { it.startsWith("volume") })
    }

    @Test fun allOffNeverTouchesAPlug() {
        routine(Step.AllOff)
        assertTrue(run())
        for (id in listOf("l1", "l2", "l3", "l4")) assertEquals(id, false, bridge.on(id))
        assertFalse(bridge.touched("p1"))
    }

    @Test fun aLightThatFailsDoesNotLeaveTheOtherRoomsOn() {
        // The log of 21 December: one light failed and the rooms after it stayed on.
        bridge.answers["/clip/v2/resource/light/l4"] = ArrayDeque(List(9) { 500 })
        routine(Step.AllOff)
        assertFalse(run())
        for (id in listOf("l1", "l2", "l3")) assertEquals(id, false, bridge.on(id))
        assertFalse(last()!!.ok)
    }

    @Test fun aSceneLeavesItsPlugAndSendsOnlyWhatTheBridgeKnows() {
        routine(Step.Scene("Despacho", "Trabajo"))
        assertTrue(run())
        assertFalse(bridge.touched("p1"))
        val white = bridge.orders.single { it.path == "light/l4" }.body.getJSONObject("color_temperature")
        assertEquals(listOf("mirek"), white.keys().asSequence().toList())
    }

    @Test fun aSceneWithoutPlugsIsRecalledWhole() {
        routine(Step.Scene("salón", "leer"))
        assertTrue(run())
        assertEquals(listOf("scene/s1"), bridge.orders.map { it.path })
    }

    @Test fun onlyAPlugStepSwitchesAPlug() {
        routine(Step.Plug(DeviceRef("Despacho", "Ordenador"), false))
        assertTrue(run())
        assertEquals(listOf("light/p1"), bridge.orders.map { it.path })
        assertEquals(false, bridge.on("p1"))
    }

    @Test fun theFirstStepThatFailsStopsTheRest() {
        routine(Step.Lights(listOf(DeviceRef("Salón")), LightMode.OFF), Step.Scene("Salón", "No existe"), Step.AllOff)
        assertFalse(run())
        assertFalse(bridge.touched("l3"))
        assertFalse(last()!!.ok)
        assertTrue(last()!!.failed!!.contains("No existe"))
        assertEquals(1, notices().size)
    }

    @Test fun aBusyBridgeIsAskedAgain() {
        // It takes some ten orders a second and refuses the rest.
        bridge.answers["/clip/v2/resource/light/l1"] = ArrayDeque(listOf(429))
        bridge.answers["/clip/v2/resource/light/l3"] = ArrayDeque(listOf(503, 503))
        routine(Step.AllOff)
        assertTrue(run())
        for (id in listOf("l1", "l2", "l3", "l4")) assertEquals(id, false, bridge.on(id))
    }

    @Test fun oneRoutineRunsAnotherButNeverItself() {
        store.save(Routine("other", "Otra", steps = listOf(Step.Lights(listOf(DeviceRef("Dormitorio")), LightMode.OFF))))
        routine(Step.Run("other", "Otra"), Step.Lights(listOf(DeviceRef("Salón")), LightMode.OFF))
        assertTrue(run())
        assertEquals(false, bridge.on("l3"))
        assertEquals(false, bridge.on("l1"))
        assertTrue(store.history.value["other"]!!.single().ok)
        routine(Step.Run("r", "Prueba"))
        assertFalse(run())
    }

    @Test fun awayGoogleHomeDoesIt() {
        app.onWifi(false)
        app.googleHome.rooms = listOf(Room("g1", "Salón", listOf(googleLight("a", "Techo"), googleLight("b", "Lejos", reachable = false), googleLight("c", "Mini PC", plug = true, level = null)), source = Source.GOOGLE))
        app.googleHome.speakers = listOf(Media("m1", "Nest Salón", "Salón", true, true, 0.4f, null))
        routine(Step.Lights(listOf(DeviceRef("Salón")), LightMode.ON, 30), Step.Media("nest salón", volume = 20), Step.AllOff)
        assertTrue(run())
        assertEquals(listOf("level a 0.3", "volume m1 0.2", "off a"), app.googleHome.orders.toList())
        assertTrue(bridge.orders.isEmpty())
    }

    @Test fun arrivingWithoutTheWifiGoogleHomeTurnsTheLightsOn() {
        app.onWifi(false)
        app.googleHome.rooms = listOf(Room("g1", "Salón", listOf(googleLight("a", "Techo")), source = Source.GOOGLE))
        routine(Step.Lights(listOf(DeviceRef("Salón")), LightMode.ON, 30))
        val start = System.currentTimeMillis()
        assertTrue(run(cause = Cause.ARRIVE))
        assertEquals(listOf("level a 0.3"), app.googleHome.orders.toList())
        assertTrue("it does not wait for the Wi‑Fi to the end", System.currentTimeMillis() - start < 2_000)
    }

    @Test fun arrivingWithoutTheWifiNorGoogleHomeTheWifiIsWaitedFor() {
        app.onWifi(false); app.googleHome.unreachable = true
        routine(Step.AllOff)
        Thread { Thread.sleep(1_000); app.onWifi(true) }.start()
        assertTrue(run(cause = Cause.ARRIVE))
        assertTrue(bridge.orders.isNotEmpty())
    }

    @Test fun onlyARoutineWithTheHubWaitsForTheWifi() {
        val lights = Routine("a", "A", emptyList(), steps = listOf(Step.AllOff))
        val hub = Routine("b", "B", emptyList(), steps = listOf(Step.Hub(on = true)))
        val both = Routine("c", "C", emptyList(), steps = listOf(Step.AllOff, Step.Run("b", "B")))
        val loop = Routine("d", "D", emptyList(), steps = listOf(Step.Run("d", "D")))
        val all = listOf(lights, hub, both, loop)
        assertEquals(listOf(false, true, true, false), all.map { RoutineRunner.needsHub(it, all) })
    }

    @Test fun withoutAHouseItFailsAndSaysSo() {
        app.onWifi(false)
        app.googleHome.unreachable = true
        routine(Step.AllOff)
        assertFalse(run())
        assertEquals(1, notices().size)
    }

    @Test fun aHouseThatIsSlowToAnswerIsAskedAgain() {
        app.onWifi(false)
        app.googleHome.rooms = listOf(Room("g1", "Salón", listOf(googleLight("a", "Techo")), source = Source.GOOGLE))
        app.googleHome.slowReadings = 2
        routine(Step.AllOff)
        assertTrue(run())
        assertTrue(app.googleHome.orders.isNotEmpty())
        assertEquals(0, notices().size)
    }

    @Test fun aDepartureTheHouseDidNotHearIsTriedAgainWhileAway() {
        app.onWifi(false); store.presence = false
        app.googleHome.rooms = listOf(Room("g1", "Salón", listOf(googleLight("a", "Techo")), source = Source.GOOGLE))
        app.googleHome.unreachable = true
        routine(Step.AllOff)
        assertFalse(run(cause = Cause.LEAVE))
        val first = store.laters.find("again:r")!!
        assertEquals(RoutineRunner.again(0, 1), first.value)
        assertFalse(run(mode = "again", from = first.value))
        assertEquals(2, app.freshStarts)
        assertEquals("a second try, and still one notice", RoutineRunner.again(0, 2), store.laters.find("again:r")!!.value)
        assertEquals(1, notices().size)
        app.googleHome.unreachable = false
        assertTrue(run(mode = "again", from = RoutineRunner.again(0, 2)))
        assertEquals(listOf("off a"), app.googleHome.orders.toList())
        assertEquals(null, store.laters.find("again:r")); assertEquals(0, notices().size)
    }

    @Test fun backHomeNothingIsTriedAgain() {
        app.onWifi(false); store.presence = true
        app.googleHome.rooms = listOf(Room("g1", "Salón", listOf(googleLight("a", "Techo")), source = Source.GOOGLE))
        routine(Step.AllOff)
        assertTrue(run(mode = "again", from = RoutineRunner.again(0, 1)))
        assertTrue(app.googleHome.orders.isEmpty())
    }

    @Test fun theTriesOfADepartureEnd() {
        app.onWifi(false); store.presence = false; app.googleHome.unreachable = true
        routine(Step.AllOff)
        assertFalse(run(mode = "again", from = RoutineRunner.again(0, 5)))
        assertEquals(0, app.freshStarts)
        assertEquals(null, store.laters.find("again:r"))
    }

    // --- Starting by itself, or not ---

    @Test fun oneThatIsOffRestingOrLateDoesNotStart() {
        val off = Step.Lights(listOf(DeviceRef("Salón")), LightMode.OFF)
        routine(off) { copy(enabled = false) }
        assertTrue(run())
        assertEquals(SKIP_OFF, skipped())
        routine(off) { copy(quiet = 60) }
        store.record("r", RunRecord(System.currentTimeMillis() - 59 * 60_000L, true))
        assertTrue(run())
        assertEquals(SKIP_RESTING, skipped())
        routine(off)
        assertTrue(run(due = System.currentTimeMillis() - 31 * 60_000L))
        assertEquals(SKIP_LATE, skipped())
        assertTrue(bridge.orders.isEmpty())
        // The one with a time says that it could not; by hand, none of that counts.
        assertEquals(1, notices().size)
        routine(off) { copy(enabled = false, quiet = 60) }
        assertTrue(run(mode = "hand", cause = Cause.HAND))
        assertEquals(false, bridge.on("l1"))
    }

    @Test fun itsConditionsAreLookedAtInTheRealHouse() {
        val off = Step.Lights(listOf(DeviceRef("Salón")), LightMode.OFF)
        routine(off) { copy(conditions = listOf(Condition.DeviceIs(DeviceRef("Dormitorio", "Mesa"), DeviceState.OFF))) }
        assertTrue(run())
        assertEquals(SKIP_CONDITION, skipped())
        assertTrue(bridge.orders.isEmpty())
        routine(off) { copy(conditions = listOf(Condition.DeviceIs(DeviceRef("Dormitorio", "Mesa"), DeviceState.BELOW, 40))) }
        assertTrue(run())
        assertEquals(false, bridge.on("l1"))
    }

    @Test fun atHomeIsWhereTheBridgeAnswers() {
        val off = Step.Lights(listOf(DeviceRef("Salón")), LightMode.OFF)
        store.presence = false
        routine(off) { copy(conditions = listOf(Condition.Presence(true))) }
        assertTrue(run())
        assertEquals(false, bridge.on("l1"))
        // On another Wi‑Fi nobody answers: what the circle said last counts.
        bridge.orders.clear(); bridge.alive = false
        assertTrue(run())
        assertEquals(SKIP_CONDITION, skipped())
    }

    // --- Waits, and going on after being stopped ---

    @Test fun aLongWaitIsLeftForLaterAndTheRestGoesOnFromThere() {
        routine(Step.Lights(listOf(DeviceRef("Salón")), LightMode.OFF), Step.Wait(600), Step.Lights(listOf(DeviceRef("Dormitorio")), LightMode.OFF))
        val before = System.currentTimeMillis()
        assertTrue(run())
        assertTrue(bridge.touched("l1"))
        assertFalse(bridge.touched("l3"))
        val rest = store.laters.find("resume:r")!!
        assertEquals(2, rest.value)
        assertTrue(rest.at - before in 600_000L..620_000L)
        assertEquals(1, shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms.size)
        // Not finished yet: nothing in its history.
        assertNull(last())
        assertTrue(run(mode = "resume", from = rest.value, due = rest.at))
        assertEquals(false, bridge.on("l3"))
        assertTrue(last()!!.ok)
    }

    @Test fun aRunThatAndroidStoppedGoesOnFromItsStepAndIsGivenUpInTheEnd() {
        routine(Step.Lights(listOf(DeviceRef("Salón")), LightMode.OFF), Step.Lights(listOf(DeviceRef("Dormitorio")), LightMode.OFF))
        val name = RoutineRunner.workName("start", "r")
        store.setProgress(name, "work-1:1")
        assertTrue(run(attempt = 1))
        assertFalse(bridge.touched("l1"))
        assertTrue(bridge.touched("l3"))
        assertNull(store.progress(name))
        // Stopped too many times.
        bridge.orders.clear()
        store.setProgress(name, "work-1:1")
        assertFalse(run(attempt = 5))
        assertTrue(bridge.orders.isEmpty())
        assertFalse(last()!!.ok)
        assertNull(store.progress(name))
    }

    @Test fun lightsTurnOffAfterAWhile() {
        routine(Step.Lights(listOf(DeviceRef("Salón")), LightMode.ON, offAfter = 10))
        assertTrue(run())
        val later = store.laters.find("off:r:0")!!
        bridge.orders.clear()
        runBlocking { RoutineRunner.turnOff(app, "r", later.value, later.at) }
        assertEquals(false, bridge.on("l1"))
        assertEquals(false, bridge.on("l2"))
        // When it cannot, it says so: they are still on.
        bridge.alive = false
        runBlocking { RoutineRunner.turnOff(app, "r", later.value, later.at) }
        assertEquals(1, notices().size)
    }

    // --- Leaving home ---

    private fun leaving() { store.presence = true; store.leaving = true; store.save(Routine("leave", "Salir", listOf(Starter.Leave), steps = listOf(Step.AllOff))) }
    private fun started(id: String) = WorkManager.getInstance(app).getWorkInfosForUniqueWork(RoutineRunner.workName("start", id)).get().size

    @Test fun aJumpOfTheLocationIsNotLeaving() {
        leaving()
        runBlocking { RoutineRunner.confirmLeave(app, 0) }
        assertEquals(true, store.presence)
        assertEquals(0, started("leave"))
        // It is looked at again later: Android will not report the real departure.
        assertTrue(store.laters.find("leave-check:")!!.at - System.currentTimeMillis() in 590_000L..600_000L)
    }

    @Test fun aRealDepartureStartsItsRoutineOnce() {
        leaving()
        app.onWifi(false)
        // Without a location it is looked at twice more before believing it.
        runBlocking { RoutineRunner.confirmLeave(app, 0) }
        assertEquals(true, store.presence)
        assertTrue(store.laters.find("leave-check:")!!.at - System.currentTimeMillis() in 20_000L..30_000L)
        runBlocking { RoutineRunner.confirmLeave(app, 2) }
        assertEquals(false, store.presence)
        assertFalse(store.leaving)
        assertEquals(1, started("leave"))
        assertNull(store.laters.find("leave-check:"))
    }

    @Test fun comingBackInTheMeantimeIsNotLeaving() {
        leaving()
        assertEquals(true, store.arrived())
        app.onWifi(false)
        runBlocking { RoutineRunner.confirmLeave(app, 2) }
        assertEquals(true, store.presence)
        assertEquals(0, started("leave"))
    }

    // --- Alarms ---

    @Test fun eachRoutineHasOneAlarmAtItsNearestTime() {
        val now = ZonedDateTime.now()
        fun inHours(h: Long) = now.plusHours(h).let { Starter.At(TimeOfDay.Clock(it.hour * 60 + it.minute)) }
        val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))
        store.save(Routine("a", "A", listOf(inHours(5), inHours(2), Starter.Arrive), steps = listOf(Step.AllOff)))
        store.save(Routine("off", "B", listOf(inHours(1)), steps = listOf(Step.AllOff), enabled = false))
        store.save(Routine("empty", "C", listOf(inHours(1))))
        RoutineRunner.syncAlarms(app)
        assertEquals(1, alarms.scheduledAlarms.size)
        assertEquals(now.plusHours(2).withSecond(0).withNano(0).toInstant().toEpochMilli(), alarms.scheduledAlarms.single().triggerAtMs)
        // Changed or deleted, the old alarm goes.
        store.save(store.routine("a")!!.copy(enabled = false))
        RoutineRunner.syncAlarms(app)
        assertTrue(alarms.scheduledAlarms.isEmpty())
    }
}
