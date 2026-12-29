package com.cehome.app.routines

import kotlin.math.roundToInt
import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.Operation
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.await
import androidx.work.workDataOf
import com.ce.kit.log.AppLog
import com.ce.kit.notify.Notifications
import com.cehome.app.CehomeApp
import com.cehome.app.MainActivity
import com.cehome.app.R
import com.cehome.app.home.HomeState
import com.cehome.app.home.Light
import com.cehome.app.home.Room
import com.cehome.app.home.Source
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/** Why a routine runs. Only [HAND] skips its conditions, its "do not repeat" time and its switch. */
enum class Cause { HAND, TIME, ARRIVE, LEAVE, DEVICE }

/**
 * Runs routines and starts them: at a time (exact alarms), on arriving or leaving home (a geofence), when a light
 * changes (while Cehome is open) or by hand. Steps go in order and the first that fails stops the routine. All of it runs in
 * WorkManager, which outlives the screen; one run waits [INLINE_WAIT] seconds at most and leaves a longer wait to an
 * exact alarm ([Later]).
 */
object RoutineRunner {
    private const val TAG = "Routines"
    const val CHANNEL = "routines"
    const val EXTRA_RUN = "run_routine"
    /** Goes with [EXTRA_RUN]: see [RunKey]. */
    const val EXTRA_KEY = "run_key"
    const val EXTRA_FROM = "run_from"

    /** Seconds one run may spend waiting: Android stops a work that lasts some minutes. */
    private const val INLINE_WAIT = 120

    /** After these minutes a start that could not happen in time (no network) is let go, and so is the rest of one that had begun. */
    private const val LATE_START = 30
    private const val LATE_REST = 120

    /**
     * Leaving home with a house that does not answer (Google Home says nothing while the phone is locked, see GoogleHome.renew), it is tried again after these minutes, each counted from the one before, while the phone is still away.
     */
    private val AGAIN = listOf(1, 2, 5, 15, 30)
    internal const val AGAIN_MODE = "again"

    /** A step and the number of the try, in the one value a [Later] has. */
    internal fun again(step: Int, attempt: Int) = attempt * 1000 + step

    /** How long, on arriving, the home Wi‑Fi is waited for: a routine for lights, and one that uses the Hub (shorter in the tests). */
    internal var arrivePatience = 45_000L..240_000L
    private const val ARRIVE_LOOK = 2_000L

    /** How many times Android may stop one run before it is given up. */
    private const val MAX_ATTEMPTS = 5

    /**
     * What a work does: starts routine [id] by itself ("start"), runs it because someone tapped it ("hand") or goes on with
     * it after a long wait ("resume"), from step [from]. True if every step worked, or there was nothing to do. [due] is when it was to
     * happen (0: not known), [work] tells this work apart and [attempt] counts the times Android stopped it before.
     */
    suspend fun work(context: Context, id: String, mode: String, from: Int, due: Long, cause: Cause, work: String, attempt: Int): Boolean {
        val store = (context.applicationContext as CehomeApp).routines
        val routine = store.routine(id) ?: return true
        if (mode == AGAIN_MODE && (!routine.enabled || presence(context.applicationContext as CehomeApp) == true)) {
            AppLog.i(TAG, "$id: no longer away, nothing to try again")
            clearFailed(context, routine)
            return true
        }
        val tries = if (mode == AGAIN_MODE) from / 1000 else 0
        if (mode == AGAIN_MODE) AppLog.i(TAG, "$id: try $tries again, Cehome ${if (MainActivity.onScreen) "on screen" else "in the background"}")
        val name = workName(mode, id)
        // Stopped before its end, a work is started again from the beginning: the routine goes on from the step it had reached.
        val reached = reached(store.progress(name), work)
        val first = reached ?: if (mode == AGAIN_MODE) from % 1000 else from
        if (mode == "start" && reached == null) {
            if (!mayStart(context, routine, cause, due)) return true
        } else if (attempt >= MAX_ATTEMPTS || late(due, System.currentTimeMillis(), LATE_REST)) {
            AppLog.i(TAG, "$id: too late or stopped too often to go on")
            store.setProgress(name, null)
            finish(context, routine, false, routine.steps.getOrNull(first)?.let { RoutineText.step(context, it).first } ?: routine.name)
            notifyFailed(context, routine, first)
            return false
        }
        val failed = runSteps(context, id, first) { store.setProgress(name, "$work:$it") }
        store.setProgress(name, null)
        if (failed == null) {
            // Done, by itself or by hand: neither a new try nor the notice that it had failed.
            store.laters.find("$AGAIN_MODE:$id")?.let { forget(context, it) }
            if (mode != "start") clearFailed(context, routine)
        } else if ((mode == AGAIN_MODE || cause == Cause.LEAVE) && tries < AGAIN.size && (context.applicationContext as CehomeApp).home.state.value.lightsFrom == null) {
            AppLog.i(TAG, "$id: trying again in ${AGAIN[tries]} min")
            doLater(context, Later(AGAIN_MODE, id, again(failed, tries + 1), System.currentTimeMillis() + AGAIN[tries] * 60_000L))
        }
        // The notice of the first failure is still there while it is tried again.
        if (mode == AGAIN_MODE) return failed == null
        // By hand and on screen, the button already says it.
        if (failed != null && !(mode == "hand" && MainActivity.onScreen)) notifyFailed(context, routine, failed)
        return failed == null
    }

    /** Whether [routine] starts by itself now: it is on, not resting, in time and its conditions hold. */
    private suspend fun mayStart(context: Context, routine: Routine, cause: Cause, due: Long): Boolean {
        val app = context.applicationContext as CehomeApp
        val id = routine.id
        if (routine.steps.isEmpty()) return false
        if (!routine.enabled) { app.routines.skip(id, SKIP_OFF); return false }
        val last = app.routines.lastRun(id)
        if (routine.quiet > 0 && last != null && System.currentTimeMillis() - last < routine.quiet * 60_000L) {
            AppLog.i(TAG, "$id resting"); app.routines.skip(id, SKIP_RESTING); return false
        }
        // It may have waited long for a network. A departure is still worth it while the phone is away, and never once it is back.
        val tooLate = if (cause == Cause.LEAVE) presence(app) == true else late(due, System.currentTimeMillis(), LATE_START)
        if (tooLate) {
            AppLog.i(TAG, "$id: too late to start"); app.routines.skip(id, SKIP_LATE)
            if (cause == Cause.TIME) notifyFailed(context, routine, 0)
            return false
        }
        // The lights need no Wi‑Fi when the Philips Hue cloud answers: nothing to wait for, unless the Hub has something to do.
        val ready = cause == Cause.ARRIVE && app.home.cloud.connected && !needsHub(routine, app.routines.routines.value) &&
            app.home.loadLights().lightsFrom.let { it == Source.HUE || it == Source.CLOUD }
        if (cause == Cause.ARRIVE && app.home.bridge.paired && !ready) {
            // The phone joins the home Wi‑Fi a little after crossing into the circle. The Hub answers nowhere else; the lights can
            // go through the Hue cloud or Google Home (27 Dec: they waited the whole four minutes in the dark).
            suspend fun wifiWithin(millis: Long) = withTimeoutOrNull(millis) { while (!app.home.bridgeNearby()) delay(ARRIVE_LOOK) } != null
            if (!wifiWithin(arrivePatience.first)) {
                val wait = needsHub(routine, app.routines.routines.value) || app.home.loadLights().lightsFrom == null
                AppLog.i(TAG, "$id: no home Wi‑Fi yet, " + if (wait) "waiting for it" else "going on without it")
                if (wait) wifiWithin(arrivePatience.last - arrivePatience.first)
            }
        }
        val house = if (routine.conditions.any { it is Condition.DeviceIs }) app.home.loadLights() else app.home.state.value
        val home = if (routine.conditions.any { it is Condition.Presence }) presence(app) else null
        val unmet = unmetCondition(routine, ZonedDateTime.now(), app.routines.place.value, home, house.rooms) ?: return true
        AppLog.i(TAG, "$id: conditions do not hold")
        app.routines.skip(id, SKIP_CONDITION, RoutineText.condition(context, unmet).first)
        return false
    }

    /** At home if the bridge answers on this network (not on any Wi‑Fi), otherwise what the circle around home said last. */
    private suspend fun presence(app: CehomeApp): Boolean? = if (app.home.bridgeAnswers()) true else app.routines.presence

    /**
     * Runs [id] because someone tapped it and waits for the end; true if every step worked (or the rest waits for later).
     * Also in WorkManager: Android freezes an app soon after it leaves the screen, and the routine would go on hours later,
     * when Cehome is opened again.
     */
    suspend fun byHand(context: Context, id: String, from: Int = 0): Boolean {
        val works = WorkManager.getInstance(context)
        val name = workName("hand", id)
        // Tapped twice: the run under way stays.
        works.enqueueUniqueWork(name, ExistingWorkPolicy.KEEP, request(id, "hand", from, System.currentTimeMillis(), Cause.HAND)).await()
        val end = works.getWorkInfosForUniqueWorkFlow(name).first { list -> list.isNotEmpty() && list.all { it.state.isFinished } }
        return end.all { it.outputData.getBoolean("ok", false) }
    }

    /**
     * Runs the steps of [id] from [from]; the step that failed, or null if every step worked (or the rest waits for later).
     * [depth] counts routines run by routines; [reaching] hears each step before it is done.
     */
    private suspend fun runSteps(context: Context, id: String, from: Int = 0, depth: Int = 0, reaching: (Int) -> Unit = {}): Int? {
        val app = context.applicationContext as CehomeApp
        val routine = app.routines.routine(id) ?: return null
        if (routine.steps.isEmpty()) return null
        // At home the bridge answers at once and is all the lights need: Google Home, slow when it has just been woken up, kept
        // César 20 s in the dark on arriving (his log, 2026-12-19, 20 and 26). It is read when a step is for a speaker or a screen.
        val began = System.nanoTime()
        var house = app.home.loadLights()
        AppLog.i(TAG, "$id: from step ${from + 1}, ${surroundings(app)}; lights from ${house.lightsFrom ?: "nowhere"} after ${since(began)} ms")
        var speakers = false
        var patience = INLINE_WAIT
        for (index in from until routine.steps.size) {
            reaching(index)
            val step = routine.steps[index]
            if (step is Step.Wait) {
                if (step.seconds > patience) {
                    doLater(context, Later("resume", id, index + 1, System.currentTimeMillis() + step.seconds * 1000L))
                    AppLog.i(TAG, "$id waits ${step.seconds} s")
                    return null
                }
                // Inside another routine, short waits are always waited for here: the other one goes on after them.
                if (depth == 0) patience -= step.seconds
            }
            // Leaving home wakes Cehome up, and the first answer of Google Home may then take longer than it is given
            // (César's log, 2026-12-21 and 23: the lights stayed on until he tapped the notice). Ask again before giving up.
            var asked = 0
            while (step.needsHouse && house.lightsFrom == null && asked++ < REREADS) {
                AppLog.i(TAG, "$id: the house does not answer, asking again")
                delay(rereadPause)
                house = app.home.loadLights()
            }
            if (step is Step.Media && !speakers) { house = app.home.loadNow(); speakers = true }
            val stepBegan = System.nanoTime()
            val done = runCatching { perform(context, routine, index, step, house, depth) }.onFailure {
                // Stopped from outside (Android, or the same routine started again): that is not a step that failed.
                currentCoroutineContext().ensureActive()
                AppLog.e(TAG, "$id: step ${index + 1} failed", it)
            }.isSuccess
            if (!done) {
                finish(context, routine, false, RoutineText.step(context, step).first)
                return index
            }
            if (step !is Step.Wait) AppLog.i(TAG, "$id: step ${index + 1} (${step::class.simpleName}) done in ${since(stepBegan)} ms")
            if (step is Step.Wait) { house = app.home.loadLights(); speakers = false }
        }
        finish(context, routine, true, null)
        return null
    }

    private fun since(nanos: Long) = (System.nanoTime() - nanos) / 1_000_000

    /** How the phone is when a routine runs, for Settings → Diagnostics: a locked phone gets no answer from Google Home. */
    private fun surroundings(app: CehomeApp): String {
        val locked = app.getSystemService(android.app.KeyguardManager::class.java).isDeviceLocked
        val net = app.getSystemService(android.net.ConnectivityManager::class.java).let { it.getNetworkCapabilities(it.activeNetwork) }
        val by = when {
            net == null -> "no network"
            net.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) -> "Wi‑Fi"
            net.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) -> "mobile data"
            else -> "other network"
        }
        return "phone ${if (locked) "locked" else "unlocked"}, $by, Hue cloud ${app.home.cloud.status}"
    }

    private val Step.needsHouse get() = this is Step.Lights || this is Step.Scene || this is Step.Plug || this == Step.AllOff

    /** How many more times the house is read before a step that needs it fails, and the pause before each (shorter in the tests). */
    private const val REREADS = 2
    internal var rereadPause = 5_000L

    private fun finish(context: Context, routine: Routine, ok: Boolean, failed: String?) {
        val app = context.applicationContext as CehomeApp
        app.routines.record(routine.id, RunRecord(System.currentTimeMillis(), ok, failed))
        AppLog.i(TAG, "${routine.id} ${if (ok) "done" else "stopped at $failed"}")
        if (routine.notify) post(
            context, routine, 300,
            if (ok) context.getString(R.string.routine_done) else context.getString(R.string.routine_failed_at, failed),
        )
    }

    private suspend fun perform(context: Context, routine: Routine, index: Int, step: Step, house: HomeState, depth: Int) {
        val app = context.applicationContext as CehomeApp
        val home = app.home
        fun reachable() = check(house.lightsFrom != null) { "house unreachable" }
        when (step) {
            is Step.Lights -> {
                reachable()
                val lamps = lampsOf(step.targets, house.rooms)
                check(lamps.isNotEmpty()) { "no lights" }
                val on = when (step.mode) { LightMode.ON -> true; LightMode.OFF -> false; LightMode.ADJUST -> null }
                home.applyLights(lamps, on, step.level?.let { it / 100f }, step.color, step.fade * 1000)
                if (on != false && step.offAfter != null) doLater(context, Later("off", routine.id, index, System.currentTimeMillis() + step.offAfter * 60_000L))
            }
            is Step.Scene -> {
                reachable()
                val room = house.rooms.firstOrNull { it.name.equals(step.room, true) } ?: error("no room ${step.room}")
                val scene = room.scenes.firstOrNull { it.name.equals(step.scene, true) } ?: error("no scene ${step.scene}")
                home.recallScene(scene)
            }
            Step.AllOff -> { reachable(); home.allOff(house.rooms) }
            is Step.Plug -> {
                reachable()
                home.switchLight(plugOf(step.device, house.rooms) ?: error("no plug ${step.device}"), step.on)
            }
            is Step.Wait -> delay(step.seconds * 1000L)
            // Without the speaker, Spotify would play wherever it played last.
            is Step.Music -> app.spotify.playContext(step.uri, app.spotify.deviceNamed(step.device) ?: error("Spotify does not list ${step.device}"))
            Step.MusicPause -> app.spotify.pause()
            is Step.MusicVolume -> app.spotify.volume(step.percent)
            is Step.Media -> {
                val media = house.media.firstOrNull { it.name.equals(step.name, true) } ?: error("no ${step.name}")
                step.on?.let { on -> home.switcher(media)?.let { check(it(on)) } ?: home.switchMediaNow(media, on) }
                step.volume?.let { home.setVolumeNow(media, it / 100f) }
            }
            is Step.Hub -> hub(app, step)
            is Step.Notify -> post(context, routine, 400 + index, step.text)
            is Step.Run -> {
                check(depth < 3 && step.id != routine.id) { "loop" }
                check(runSteps(context, step.id, depth = depth + 1) == null) { "${step.name} failed" }
            }
        }
    }

    /** The Hub only answers at home; a routine that runs with Cehome closed connects for the step and leaves again. */
    private suspend fun hub(app: CehomeApp, step: Step.Hub) {
        val hub = app.hub
        check(hub.enabled) { "hub off" }
        hub.inUse = true
        try {
            check(hub.connected || hub.connect()) { "hub unreachable" }
            step.on?.let { on -> check(hub.setPower(on)) { "power" }; if (on) delay(2_000) }
            if (step.on == false) return
            step.source?.let { index ->
                hub.known { it.sources.isNotEmpty() }
                check(hub.choose(hub.state.value.sources.firstOrNull { it.index == index } ?: error("no input $index"))) { "input" }
            }
            step.mode?.let { check(hub.setMode(it)) { "mode" } }
            step.volume?.let {
                hub.known { state -> state.volume != null }
                check(hub.setVolume(it.coerceAtMost(hub.state.value.limit))) { "volume" }
            }
        } finally {
            hub.inUse = false
            if (!MainActivity.onScreen) hub.stop()
        }
    }

    /** "Turn off after…" of a light step. When it cannot, a notification says so: the lights are still on. */
    suspend fun turnOff(context: Context, id: String, index: Int, due: Long) {
        val app = context.applicationContext as CehomeApp
        val routine = app.routines.routine(id) ?: return
        val step = routine.steps.getOrNull(index) as? Step.Lights ?: return
        runCatching {
            check(!late(due, System.currentTimeMillis(), LATE_REST)) { "too late" }
            app.home.applyLights(lampsOf(step.targets, app.home.loadLights().rooms), false, null, null, 0)
        }.onFailure {
            currentCoroutineContext().ensureActive()
            AppLog.e(TAG, "$id: could not turn off after ${step.offAfter} min", it)
            post(context, routine, 200, context.getString(R.string.routine_off_failed, RoutineText.duration((step.offAfter ?: 0) * 60)))
        }
    }

    // --- Notifications ---

    @SuppressLint("MissingPermission")
    private fun post(context: Context, routine: Routine, base: Int, text: String, retryFrom: Int? = null) {
        if (!Notifications.permissionGranted(context)) return
        Notifications.ensureChannel(context, CHANNEL, context.getString(R.string.routines_channel))
        val open = PendingIntent.getActivity(
            // A number of its own for the one that runs the routine: otherwise the others of this routine would run it too.
            context, routine.id.hashCode() + if (retryFrom != null) 1 else 0,
            Intent(context, MainActivity::class.java).apply { if (retryFrom != null) putExtra(EXTRA_RUN, routine.id).putExtra(EXTRA_FROM, retryFrom).putExtra(EXTRA_KEY, RunKey.of(context)) }
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        NotificationManagerCompat.from(context).notify(
            noticeId(base, routine),
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(routine.name)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build(),
        )
    }

    /** "Could not finish: tap to do it": opens Cehome, which goes on from step [from] on screen (Google Home takes orders from the front). */
    private fun notifyFailed(context: Context, routine: Routine, from: Int) = post(context, routine, 100, context.getString(R.string.routine_failed_tap), retryFrom = from)

    /** The notice that it could not finish is no longer true. */
    private fun clearFailed(context: Context, routine: Routine) = NotificationManagerCompat.from(context).cancel(noticeId(100, routine))

    private fun noticeId(base: Int, routine: Routine) = base * 1000 + (routine.id.hashCode() and 0x3ff)

    /** Whether Android lets Cehome use the network with the phone asleep; without it, leaving home may find the house deaf. */
    fun freeOfBattery(context: Context): Boolean = context.getSystemService(android.os.PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

    // --- Starting by itself ---

    fun locationAllowed(context: Context, background: Boolean): Boolean {
        fun has(p: String) = ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED
        val fg = has(Manifest.permission.ACCESS_FINE_LOCATION) || has(Manifest.permission.ACCESS_COARSE_LOCATION)
        return if (background) fg && has(Manifest.permission.ACCESS_BACKGROUND_LOCATION) else fg
    }

    /** Whether a routine needs the circle around home: arriving, leaving or "at home" as a condition. */
    fun needsPlace(r: Routine): Boolean =
        r.starters.any { it == Starter.Arrive || it == Starter.Leave } || r.conditions.any { it is Condition.Presence }

    /** Whether a routine needs to know where home is for the sun. */
    fun needsSun(r: Routine): Boolean =
        r.starters.any { it is Starter.At && it.time is TimeOfDay.Sun } ||
            r.conditions.any { it is Condition.Daylight || (it is Condition.Between && (it.from is TimeOfDay.Sun || it.to is TimeOfDay.Sun)) }

    /** Watches the circle around home and sets the alarms of the routines that are on. Call after any change. */
    suspend fun sync(context: Context) {
        syncAlarms(context)
        syncLater(context)
        if (!watchHome(context)) watchHomeLater(context)
    }

    private fun fencePending(context: Context) = PendingIntent.getBroadcast(
        context, 0, Intent(context, HomeFenceReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
    )

    /** The circle already being watched by this process: asking again for the same one would only report "arrived" again. */
    @Volatile private var watched: List<Double>? = null
    private val watching = Mutex()
    /** How long Google Play services may take to answer, in milliseconds (less in the tests, where there are none). */
    internal var playPatience = 20_000L

    /** Watches the circle around home, if it is not watched already and a routine needs it. False if Android did not take it (the location is off). */
    suspend fun watchHome(context: Context): Boolean = watching.withLock { askForCircle(context) }

    @SuppressLint("MissingPermission")
    private suspend fun askForCircle(context: Context): Boolean {
        val app = context.applicationContext as CehomeApp
        val client = LocationServices.getGeofencingClient(context)
        val place = app.routines.place.value
        val wanted = app.routines.routines.value.filter { it.enabled && it.steps.isNotEmpty() && needsPlace(it) }
        val circle = place?.let { listOf(it.latitude, it.longitude, it.radius.toDouble()) }
        if (circle != null && wanted.isNotEmpty() && circle == watched) return true
        watched = null
        // Never for ever: whoever waits here (a restart, a restored backup) would wait too.
        withTimeoutOrNull(playPatience) { runCatching { client.removeGeofences(fencePending(context)).await() } }
        if (place == null || wanted.isEmpty() || !locationAllowed(context, background = true)) {
            // From here on nobody sees the phone come and go: what is known now will be old when the circle is watched again.
            cancelLeaveCheck(context)
            app.routines.forgetPresence()
            return true
        }
        val fence = Geofence.Builder()
            .setRequestId("home")
            .setCircularRegion(place.latitude, place.longitude, place.radius)
            .setExpirationDuration(Geofence.NEVER_EXPIRE)
            .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER or Geofence.GEOFENCE_TRANSITION_EXIT)
            .setNotificationResponsiveness(60_000)
            .build()
        // The first report says where the phone is now, so "at home" is known from the start. Outside too: a phone that was
        // off, or being updated, when it left home would otherwise count as at home until the next time it leaves.
        val first = GeofencingRequest.INITIAL_TRIGGER_ENTER or GeofencingRequest.INITIAL_TRIGGER_EXIT
        return runCatching { withTimeout(playPatience) { client.addGeofences(GeofencingRequest.Builder().setInitialTrigger(first).addGeofence(fence).build(), fencePending(context)).await() } }
            .onSuccess { watched = circle; AppLog.i(TAG, "watching home") }
            .onFailure { AppLog.e(TAG, "could not watch home", it) }.isSuccess
    }

    /** Google Play services dropped the circle (the location was switched off): it is asked for again until it is taken. */
    fun homeLost(context: Context) {
        watched = null
        watchHomeLater(context)
    }

    private fun watchHomeLater(context: Context) {
        val request = OneTimeWorkRequestBuilder<RoutineWorker>()
            .setInputData(workDataOf("id" to "", "mode" to "watch-home"))
            .setInitialDelay(15, TimeUnit.MINUTES)
            .setBackoffCriteria(BackoffPolicy.LINEAR, 15, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("home:watch", ExistingWorkPolicy.KEEP, request)
    }

    private fun alarmIntent(context: Context, id: String, flags: Int): PendingIntent? = PendingIntent.getBroadcast(
        context, 0,
        Intent(context, RoutineAlarmReceiver::class.java).setData(Uri.parse("cehome://routine/" + Uri.encode(id))).putExtra("id", id),
        flags or PendingIntent.FLAG_IMMUTABLE,
    )

    /** One exact alarm per routine with a time, at the nearest of its times. */
    @SuppressLint("MissingPermission")
    fun syncAlarms(context: Context) {
        val app = context.applicationContext as CehomeApp
        val alarms = context.getSystemService(AlarmManager::class.java)
        val prefs = context.getSharedPreferences("routines", Context.MODE_PRIVATE)
        prefs.getStringSet("alarms", emptySet())!!.forEach { id -> alarmIntent(context, id, PendingIntent.FLAG_NO_CREATE)?.let { alarms.cancel(it); it.cancel() } }
        val now = ZonedDateTime.now()
        val place = app.routines.place.value
        val set = mutableSetOf<String>()
        for (r in app.routines.routines.value) {
            if (!r.enabled || r.steps.isEmpty()) continue
            val at = r.starters.filterIsInstance<Starter.At>().mapNotNull { RoutineTime.next(it, now, place) }.minOrNull() ?: continue
            val pending = alarmIntent(context, r.id, PendingIntent.FLAG_UPDATE_CURRENT) ?: continue
            setAlarm(alarms, at.toInstant().toEpochMilli(), pending)
            set += r.id
            AppLog.i(TAG, "${r.id} next at $at")
        }
        prefs.edit().putStringSet("alarms", set).apply()
    }

    @SuppressLint("MissingPermission")
    private fun setAlarm(alarms: AlarmManager, at: Long, pending: PendingIntent) {
        if (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
    }

    /** Starts every routine that is on and has [starter]. */
    fun startAll(context: Context, starter: Starter, cause: Cause): List<Operation> {
        val app = context.applicationContext as CehomeApp
        return app.routines.routines.value.filter { it.enabled && starter in it.starters }.map { start(context, it.id, cause) }
    }

    // --- Leaving home ---

    /** Seconds after "left the circle" to see whether the phone is still at home: by then one really leaving has lost the home Wi‑Fi. */
    private const val LEAVE_CHECK = 90L
    /** Seconds between two looks while it is not clear. */
    private const val LEAVE_RETRY = 30L
    /** Seconds to look again after a departure that was none (see [confirmLeave]). */
    private const val LEAVE_RECHECK = 600L
    private const val LEAVE_TRIES = 3
    private const val LEAVE_MODE = "leave-check"

    /** The phone was reported out of the circle: whether it left home is seen a little later. */
    fun leftCircle(context: Context) {
        (context.applicationContext as CehomeApp).routines.leaving = true
        checkLeaveIn(context, LEAVE_CHECK, 0)
    }

    private fun checkLeaveIn(context: Context, seconds: Long, attempt: Int) {
        val now = System.currentTimeMillis()
        val at = now + seconds * 1000
        // One that comes sooner is enough, but not the one whose time has just come: it is this very look.
        val waiting = (context.applicationContext as CehomeApp).routines.laters.find("$LEAVE_MODE:")
        if (waiting == null || waiting.at <= now || waiting.at > at) doLater(context, Later(LEAVE_MODE, "", attempt, at))
    }

    fun cancelLeaveCheck(context: Context) {
        (context.applicationContext as CehomeApp).routines.laters.find("$LEAVE_MODE:")?.let { forget(context, it) }
        WorkManager.getInstance(context).cancelUniqueWork(workName(LEAVE_MODE, ""))
    }

    /**
     * The phone was reported out of the circle a little ago. Indoors the location sometimes jumps: it left home only if
     * neither the bridge nor a new reading of the location say that it is still there. When it was a jump, Google Play services
     * already believe the phone is out and will not report the real departure, so it is looked at again until they see it back in.
     */
    suspend fun confirmLeave(context: Context, attempt: Int) {
        val app = context.applicationContext as CehomeApp
        val store = app.routines
        if (!store.leaving) return
        // Whatever happens to this look, there is another one: a real departure is never lost.
        checkLeaveIn(context, LEAVE_RECHECK, 0)
        // Already seen that it left, if this work was stopped before starting the routines.
        if (store.presence != false) {
            val home = if (app.home.bridgeAnswers(search = true)) true else insideCircle(context, store.place.value)
            when (leaving(home, app.home.onLocalNetwork(), attempt)) {
                Leaving.HOME -> {
                    AppLog.i(TAG, "left the circle but still at home")
                    return
                }
                Leaving.UNCLEAR -> {
                    AppLog.i(TAG, "left the circle, not clear yet whether home too")
                    return checkLeaveIn(context, LEAVE_RETRY, attempt + 1)
                }
                Leaving.LEFT -> if (!store.left()) return
            }
            AppLog.i(TAG, "left home")
        }
        startAll(context, Starter.Leave, Cause.LEAVE).forEach { it.await() }
        store.leaving = false
        store.laters.find("$LEAVE_MODE:")?.let { forget(context, it) }
    }

    /** Whether a fresh reading of the location puts the phone in the circle; null when it does not know. */
    @SuppressLint("MissingPermission") // checked by locationAllowed()
    private suspend fun insideCircle(context: Context, place: HomePlace?): Boolean? {
        if (place == null || !locationAllowed(context, background = true)) return null
        val request = CurrentLocationRequest.Builder().setPriority(Priority.PRIORITY_HIGH_ACCURACY)
            .setMaxUpdateAgeMillis(30_000).setDurationMillis(20_000).build()
        val at: Location = withTimeoutOrNull(25_000) {
            runCatching { LocationServices.getFusedLocationProviderClient(context).getCurrentLocation(request, null).await() }.getOrNull()
        } ?: return null
        val metres = FloatArray(1).also { Location.distanceBetween(place.latitude, place.longitude, at.latitude, at.longitude, it) }[0]
        return inside(metres, at.accuracy, place.radius)
    }

    // --- In WorkManager, now or later ---

    internal fun workName(mode: String, id: String, value: Int = 0): String = "routine:$mode:$id" + if (mode == "off") ":$value" else ""

    private fun request(id: String, mode: String, value: Int, due: Long, cause: Cause) = OneTimeWorkRequestBuilder<RoutineWorker>()
        .setInputData(workDataOf("id" to id, "mode" to mode, "value" to value, "due" to due, "cause" to cause.name))
        // Not for what someone tapped (it fails at once and says so), a light just seen to change, or to know whether the phone is at home.
        .apply {
            if (mode != "hand" && mode != LEAVE_MODE && cause != Cause.DEVICE) setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
        }
        .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        .build()

    /** Starts [id] by itself, in WorkManager: it may wait minutes for the Wi‑Fi or a step, longer than a receiver may run. [due]: when it was to start. */
    fun start(context: Context, id: String, cause: Cause, due: Long = System.currentTimeMillis()): Operation =
        WorkManager.getInstance(context).enqueueUniqueWork(workName("start", id), ExistingWorkPolicy.REPLACE, request(id, "start", 0, due, cause))

    /** Does [later] at its time, also if Cehome is closed or the phone restarts before. */
    private fun doLater(context: Context, later: Later) {
        (context.applicationContext as CehomeApp).routines.laters.put(later)
        setLater(context, later, later.at)
    }

    private fun setLater(context: Context, later: Later, at: Long) =
        laterIntent(context, later, PendingIntent.FLAG_UPDATE_CURRENT)?.let { setAlarm(context.getSystemService(AlarmManager::class.java), at, it) }

    private fun laterIntent(context: Context, later: Later, flags: Int): PendingIntent? = PendingIntent.getBroadcast(
        context, 0,
        Intent(context, RoutineAlarmReceiver::class.java).setData(Uri.parse("cehome://later/" + Uri.encode(later.key))).putExtra("later", later.key),
        flags or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun forget(context: Context, later: Later) {
        (context.applicationContext as CehomeApp).routines.laters.remove(later)
        laterIntent(context, later, PendingIntent.FLAG_NO_CREATE)?.let { context.getSystemService(AlarmManager::class.java).cancel(it); it.cancel() }
    }

    /**
     * Sets again the alarms of what waits for its time (a restart forgets them). What is overdue goes in a few seconds: the alarm that
     * has just woken Cehome up may be dealing with it.
     */
    private fun syncLater(context: Context) {
        val soon = System.currentTimeMillis() + 10_000
        (context.applicationContext as CehomeApp).routines.laters.all().forEach { setLater(context, it, maxOf(it.at, soon)) }
    }

    /** The time of [key] came. It is forgotten only once WorkManager has it. */
    suspend fun laterCame(context: Context, key: String) {
        val laters = (context.applicationContext as CehomeApp).routines.laters
        val later = laters.find(key) ?: return
        // An older alarm with the same name: this one has yet to come.
        if (later.at > System.currentTimeMillis() + 1_000) { setLater(context, later, later.at); return }
        WorkManager.getInstance(context)
            .enqueueUniqueWork(workName(later.mode, later.id, later.value), ExistingWorkPolicy.KEEP, request(later.id, later.mode, later.value, later.at, Cause.TIME))
            .await()
        laters.remove(later)
    }

    // --- Pure parts (tested) ---

    /** Whether [routine] has a step for the Hub, its own or of a routine it runs. */
    internal fun needsHub(routine: Routine, all: List<Routine>, depth: Int = 0): Boolean = routine.steps.any { step ->
        step is Step.Hub || (step is Step.Run && depth < 3 && all.firstOrNull { it.id == step.id }?.let { needsHub(it, all, depth + 1) } == true)
    }

    /** Whether something that was to happen at [due] (0: not known) is more than [minutes] late. */
    internal fun late(due: Long, now: Long, minutes: Int): Boolean = due > 0 && now - due > minutes * 60_000L

    /** The step the work [work] had reached before it was stopped, from what was noted ("work:step"); null if that is another work's, or nothing. */
    internal fun reached(noted: String?, work: String): Int? =
        noted?.takeIf { it.substringBeforeLast(':') == work }?.substringAfterLast(':')?.toIntOrNull()

    internal enum class Leaving { HOME, UNCLEAR, LEFT }

    /**
     * What to think of a phone reported out of the circle. [home]: the bridge or the location say that it is there (true) or the
     * location that it is not (false); null, nobody knows. On a Wi‑Fi (it may be home's, with the bridge busy) or without knowing, it is
     * looked at [LEAVE_TRIES] times before believing that it left.
     */
    internal fun leaving(home: Boolean?, onWifi: Boolean, attempt: Int): Leaving = when {
        home == true -> Leaving.HOME
        home == false && !onWifi -> Leaving.LEFT
        attempt < LEAVE_TRIES - 1 -> Leaving.UNCLEAR
        else -> Leaving.LEFT
    }

    /** Whether a reading [metres] from home, give or take [accuracy], is inside the circle; null when it could be either. */
    internal fun inside(metres: Float, accuracy: Float, radius: Float): Boolean? = when {
        metres - accuracy > radius -> false
        metres <= radius && accuracy <= radius -> true
        else -> null
    }

    /** The lamps a light step reaches: a room's lamps or the named lights, never a plug (unless it is treated as a light). */
    internal fun lampsOf(targets: List<DeviceRef>, rooms: List<Room>): List<Light> = targets.flatMap { t ->
        val room = rooms.firstOrNull { it.name.equals(t.room, true) } ?: error("no room ${t.room}")
        if (t.name == null) room.lamps else room.lamps.filter { it.name.equals(t.name, true) }
    }.distinctBy { it.id }

    /** The plug a plug step switches. */
    internal fun plugOf(ref: DeviceRef, rooms: List<Room>): Light? =
        rooms.firstOrNull { it.name.equals(ref.room, true) }?.lights?.firstOrNull { it.plug && it.name.equals(ref.name, true) }

    /** What a device (a light, a plug, a room's lamps) is now: on, and its brightness 0..100 (null if it has none). */
    internal fun stateOf(ref: DeviceRef, rooms: List<Room>): Pair<Boolean, Int?>? {
        val room = rooms.firstOrNull { it.name.equals(ref.room, true) } ?: return null
        val lights = if (ref.name == null) room.lamps else room.lights.filter { it.name.equals(ref.name, true) }
        if (lights.isEmpty()) return null
        val on = lights.any { it.on && it.reachable }
        val level = lights.filter { it.on && it.level != null }.maxOfOrNull { it.level!! }?.let { (it * 100).roundToInt() } ?: if (lights.any { it.level != null }) 0 else null
        return on to level
    }

    internal fun conditionsHold(r: Routine, now: ZonedDateTime, place: HomePlace?, presence: Boolean?, rooms: List<Room>): Boolean =
        unmetCondition(r, now, place, presence, rooms) == null

    /** The condition that stops [r] (the first that fails; with "any", the first one when none holds), or null when it may go on. */
    internal fun unmetCondition(r: Routine, now: ZonedDateTime, place: HomePlace?, presence: Boolean?, rooms: List<Room>): Condition? {
        if (r.conditions.isEmpty()) return null
        val results = r.conditions.map { c ->
            c to when (c) {
                is Condition.Presence -> presence == c.home
                is Condition.DeviceIs -> stateOf(c.device, rooms)?.let { (on, level) ->
                    when (c.state) {
                        DeviceState.ON -> on
                        DeviceState.OFF -> !on
                        DeviceState.ABOVE -> on && (level ?: 100) > c.level
                        DeviceState.BELOW -> !on || (level ?: 0) < c.level
                    }
                } ?: false
                else -> RoutineTime.holds(c, now, place) ?: false
            }
        }
        return if (r.anyCondition) (if (results.any { it.second }) null else results.first().first) else results.firstOrNull { !it.second }?.first
    }

    /** The routines a change of the house starts: a light or plug went on or off. */
    internal fun changed(before: List<Room>, after: List<Room>, routines: List<Routine>): List<String> = routines.filter { r ->
        r.enabled && r.starters.any { s ->
            s is Starter.Changes && stateOf(s.device, before)?.first == !s.on && stateOf(s.device, after)?.first == s.on
        }
    }.map { it.id }
}

class RoutineWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val id = inputData.getString("id") ?: return Result.success()
        val mode = inputData.getString("mode") ?: return Result.success()
        val value = inputData.getInt("value", 0)
        val due = inputData.getLong("due", 0)
        when (mode) {
            "leave-check" -> RoutineRunner.confirmLeave(applicationContext, value)
            "watch-home" -> if (!RoutineRunner.watchHome(applicationContext)) return Result.retry()
            "off" -> RoutineRunner.turnOff(applicationContext, id, value, due)
            else -> {
                val cause = runCatching { Cause.valueOf(inputData.getString("cause")!!) }.getOrDefault(Cause.TIME)
                val cloud = (applicationContext as CehomeApp).home.cloud
                cloud.network = network
                return Result.success(workDataOf("ok" to RoutineRunner.work(applicationContext, id, mode, value, due, cause, this.id.toString(), runAttemptCount)))
            }
        }
        return Result.success()
    }

    /** Only used before Android 12, where expedited work runs as a short foreground service. */
    override suspend fun getForegroundInfo(): androidx.work.ForegroundInfo {
        Notifications.ensureChannel(applicationContext, RoutineRunner.CHANNEL, applicationContext.getString(R.string.routines_channel))
        return androidx.work.ForegroundInfo(
            99,
            NotificationCompat.Builder(applicationContext, RoutineRunner.CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(applicationContext.getString(R.string.routines_running))
                .build(),
        )
    }
}

/** The phone crossed the circle around home. */
class HomeFenceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val event = GeofencingEvent.fromIntent(intent) ?: return
        if (event.hasError()) {
            AppLog.i("Routines", "geofence error ${event.errorCode}")
            RoutineRunner.homeLost(context)
            return
        }
        val routines = (context.applicationContext as CehomeApp).routines
        when (event.geofenceTransition) {
            Geofence.GEOFENCE_TRANSITION_ENTER -> {
                val was = routines.arrived()
                AppLog.i("Routines", "crossed home: ARRIVE (was ${was ?: "unknown"})")
                RoutineRunner.cancelLeaveCheck(context)
                // The first report after watching starts only says where the phone is: nobody arrived.
                if (was == false) RoutineRunner.startAll(context, Starter.Arrive, Cause.ARRIVE)
            }
            Geofence.GEOFENCE_TRANSITION_EXIT -> {
                val was = routines.presence
                AppLog.i("Routines", "crossed home: LEAVE (was ${was ?: "unknown"})")
                // Indoors the location sometimes jumps out of the circle (the log of 22 Dec: "left" at 00:14, the Hub answering
                // at 00:15): a departure counts only once it is confirmed.
                if (was == true) RoutineRunner.leftCircle(context) else routines.presence = false
            }
        }
    }
}

/** A routine's time came: start it, and set its next time. Or that of something left for [Later]. */
class RoutineAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val later = intent.getStringExtra("later")
        val id = intent.getStringExtra("id")
        if (later == null) {
            if (id == null) return
            AppLog.i("Routines", "$id: its time came")
            RoutineRunner.start(context, id, Cause.TIME)
        }
        val result = goAsync()
        (context.applicationContext as CehomeApp).appScope.launch {
            try {
                if (later != null) RoutineRunner.laterCame(context, later)
                // A little later, so "now" is past this time and the next one is chosen.
                else { delay(1_500); RoutineRunner.syncAlarms(context) }
            } finally { result.finish() }
        }
    }
}

/** After a restart, an update or a change of time or zone the phone forgets the circle and the alarms: set them again. */
class RoutineBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as CehomeApp
        val result = goAsync()
        app.appScope.launch { try { RoutineRunner.sync(context) } finally { result.finish() } }
    }
}

/** Waits for a Google Play services task without blocking (as in Cenotes). */
internal suspend fun <T> com.google.android.gms.tasks.Task<T>.await(): T =
    kotlinx.coroutines.suspendCancellableCoroutine { cont ->
        addOnSuccessListener { cont.resumeWith(kotlin.Result.success(it)) }
        addOnFailureListener { cont.resumeWith(kotlin.Result.failure(it)) }
        addOnCanceledListener { cont.cancel() }
    }
