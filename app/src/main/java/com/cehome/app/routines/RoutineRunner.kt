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
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.ce.kit.log.AppLog
import com.ce.kit.notify.Notifications
import com.cehome.app.CehomeApp
import com.cehome.app.MainActivity
import com.cehome.app.R
import com.cehome.app.home.HomeState
import com.cehome.app.home.Light
import com.cehome.app.home.Room
import com.cehome.app.hub.HubLink
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/** Why a routine runs. Only [HAND] skips its conditions, its "do not repeat" time and its switch. */
enum class Cause { HAND, TIME, ARRIVE, LEAVE, DEVICE }

/**
 * Runs routines and starts them: at a time (exact alarms), on arriving or leaving home (a geofence), when a light
 * changes (while Cehome runs) or by hand. Steps go in order and the first that fails stops the routine; a wait longer
 * than [INLINE_WAIT] seconds goes on later in WorkManager.
 */
object RoutineRunner {
    private const val TAG = "Routines"
    const val CHANNEL = "routines"
    const val EXTRA_RUN = "run_routine"
    private const val INLINE_WAIT = 120

    /** Starts [id] by itself if it is on, not resting and its conditions hold; null when it did not run. */
    suspend fun start(context: Context, id: String, cause: Cause): Boolean? {
        val app = context.applicationContext as CehomeApp
        val routine = app.routines.routine(id) ?: return null
        if (routine.steps.isEmpty()) return null
        if (!routine.enabled) { app.routines.skip(id, SKIP_OFF); return null }
        val last = app.routines.lastRun(id)
        if (routine.quiet > 0 && last != null && System.currentTimeMillis() - last < routine.quiet * 60_000L) {
            AppLog.i(TAG, "$id resting"); app.routines.skip(id, SKIP_RESTING); return null
        }
        if (cause == Cause.ARRIVE && app.home.bridge.paired) {
            // The phone joins the home Wi‑Fi a little after crossing into the circle.
            for (i in 0 until 24) { if (app.home.bridgeNearby()) break; delay(10_000) }
        }
        val house = if (routine.conditions.any { it is Condition.DeviceIs }) app.home.loadNow() else app.home.state.value
        val unmet = unmetCondition(routine, ZonedDateTime.now(), app.routines.place.value, presence(app), house.rooms)
        if (unmet != null) {
            AppLog.i(TAG, "$id: conditions do not hold")
            app.routines.skip(id, SKIP_CONDITION, RoutineText.condition(context, unmet).first); return null
        }
        val ok = run(context, id)
        if (!ok) notifyFailed(context, routine)
        return ok
    }

    /** At home if the bridge answers on this network, otherwise what the circle around home said last. */
    fun presence(app: CehomeApp): Boolean? = if (app.home.bridgeNearby()) true else app.routines.presence

    /**
     * Runs the steps of [id] from [from]; true if every step worked (or the rest waits for later). [depth] counts
     * routines run by routines.
     */
    suspend fun run(context: Context, id: String, from: Int = 0, depth: Int = 0): Boolean {
        val app = context.applicationContext as CehomeApp
        val routine = app.routines.routine(id) ?: return true
        if (routine.steps.isEmpty()) return true
        var house = app.home.loadNow()
        for (index in from until routine.steps.size) {
            val step = routine.steps[index]
            if (step is Step.Wait && step.seconds > INLINE_WAIT) {
                enqueue(context, id, "resume", index + 1, delaySeconds = step.seconds.toLong())
                AppLog.i(TAG, "$id waits ${step.seconds} s")
                return true
            }
            val done = runCatching { perform(context, routine, index, step, house, depth) }
                .onFailure { AppLog.e(TAG, "$id: step ${index + 1} failed", it) }.isSuccess
            if (!done) {
                finish(context, routine, false, RoutineText.step(context, step).first)
                return false
            }
            if (step is Step.Wait) house = app.home.loadNow()
        }
        finish(context, routine, true, null)
        return true
    }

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
                if (on != false && step.offAfter != null) enqueue(context, routine.id, "off", index, delaySeconds = step.offAfter * 60L)
            }
            is Step.Scene -> {
                reachable()
                val room = house.rooms.firstOrNull { it.name.equals(step.room, true) } ?: error("no room ${step.room}")
                val scene = room.scenes.firstOrNull { it.name.equals(step.scene, true) } ?: error("no scene ${step.scene}")
                home.recallScene(scene)
            }
            Step.AllOff -> { reachable(); house.rooms.forEach { home.switchRoom(it, false) } }
            is Step.Plug -> {
                reachable()
                home.switchLight(plugOf(step.device, house.rooms) ?: error("no plug ${step.device}"), step.on)
            }
            is Step.Wait -> delay(step.seconds * 1000L)
            is Step.Music -> app.spotify.playContext(step.uri, app.spotify.deviceNamed(step.device))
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
                check(run(context, step.id, depth = depth + 1)) { "${step.name} failed" }
            }
        }
    }

    /** The Hub only answers at home; a routine that runs with Cehome closed connects for the step and leaves again. */
    private suspend fun hub(app: CehomeApp, step: Step.Hub) {
        val hub = app.hub
        check(hub.enabled) { "hub off" }
        val connectedBefore = hub.state.value.link == HubLink.CONNECTED
        if (!connectedBefore) {
            hub.start()
            if (withTimeoutOrNull(20_000) { hub.state.first { it.link == HubLink.CONNECTED } } == null) {
                if (!MainActivity.onScreen) hub.stop()
                error("hub unreachable")
            }
        }
        try {
            step.on?.let { on -> check(hub.setPower(on)) { "power" }; if (on) delay(2_000) }
            if (step.on == false) return
            step.source?.let { index -> check(hub.choose(hub.state.value.sources.firstOrNull { it.index == index } ?: error("no input $index"))) { "input" } }
            step.mode?.let { check(hub.setMode(it)) { "mode" } }
            step.volume?.let { check(hub.setVolume(it.coerceAtMost(hub.state.value.limit))) { "volume" } }
        } finally {
            if (!connectedBefore && !MainActivity.onScreen) hub.stop()
        }
    }

    /** "Turn off after…" of a light step. */
    suspend fun turnOff(context: Context, id: String, index: Int) {
        val app = context.applicationContext as CehomeApp
        val step = app.routines.routine(id)?.steps?.getOrNull(index) as? Step.Lights ?: return
        val house = app.home.loadNow()
        runCatching { app.home.applyLights(lampsOf(step.targets, house.rooms), false, null, null, 0) }
            .onFailure { AppLog.e(TAG, "$id: could not turn off after ${step.offAfter} min", it) }
    }

    // --- Notifications ---

    @SuppressLint("MissingPermission")
    private fun post(context: Context, routine: Routine, base: Int, text: String, retry: Boolean = false) {
        if (!Notifications.permissionGranted(context)) return
        Notifications.ensureChannel(context, CHANNEL, context.getString(R.string.routines_channel))
        val open = PendingIntent.getActivity(
            context, routine.id.hashCode(),
            Intent(context, MainActivity::class.java).apply { if (retry) putExtra(EXTRA_RUN, routine.id) }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        NotificationManagerCompat.from(context).notify(
            base * 1000 + (routine.id.hashCode() and 0x3ff),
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

    /** "Could not finish: tap to do it": opens Cehome, which runs it on screen (Google Home takes orders from the front). */
    private fun notifyFailed(context: Context, routine: Routine) = post(context, routine, 100, context.getString(R.string.routine_failed_tap), retry = true)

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
        syncFence(context)
    }

    private fun fencePending(context: Context) = PendingIntent.getBroadcast(
        context, 0, Intent(context, HomeFenceReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
    )

    /** The circle already being watched by this process: asking again for the same one would only report "arrived" again. */
    private var watched: List<Double>? = null

    @SuppressLint("MissingPermission")
    private suspend fun syncFence(context: Context) {
        val app = context.applicationContext as CehomeApp
        val client = LocationServices.getGeofencingClient(context)
        val place = app.routines.place.value
        val wanted = app.routines.routines.value.filter { it.enabled && it.steps.isNotEmpty() && needsPlace(it) }
        val circle = place?.let { listOf(it.latitude, it.longitude, it.radius.toDouble()) }
        if (circle != null && wanted.isNotEmpty() && circle == watched) return
        watched = null
        runCatching { client.removeGeofences(fencePending(context)).await() }
        if (place == null || wanted.isEmpty() || !locationAllowed(context, background = true)) return
        val fence = Geofence.Builder()
            .setRequestId("home")
            .setCircularRegion(place.latitude, place.longitude, place.radius)
            .setExpirationDuration(Geofence.NEVER_EXPIRE)
            .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER or Geofence.GEOFENCE_TRANSITION_EXIT)
            .setNotificationResponsiveness(60_000)
            .build()
        // The first report says where the phone is now, so "at home" is known from the start.
        runCatching { client.addGeofences(GeofencingRequest.Builder().setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_ENTER).addGeofence(fence).build(), fencePending(context)).await() }
            .onSuccess { watched = circle; AppLog.i(TAG, "watching home") }
            .onFailure { AppLog.e(TAG, "could not watch home", it) }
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
            val millis = at.toInstant().toEpochMilli()
            if (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pending)
            else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pending)
            set += r.id
            AppLog.i(TAG, "${r.id} next at $at")
        }
        prefs.edit().putStringSet("alarms", set).apply()
    }

    /** Starts every routine that is on and has [starter]. */
    fun startAll(context: Context, starter: Starter, cause: Cause) {
        val app = context.applicationContext as CehomeApp
        app.routines.routines.value.filter { it.enabled && starter in it.starters }.forEach { enqueue(context, it.id, "start", cause = cause) }
    }

    private const val LEAVE_CHECK = "home:leave-check"

    /** Seconds after "left the circle" to see whether the bridge still answers: by then a phone really leaving has lost the home Wi‑Fi. */
    private const val LEAVE_CHECK_DELAY = 90L

    fun enqueueLeaveCheck(context: Context) {
        val request = OneTimeWorkRequestBuilder<RoutineWorker>()
            .setInputData(workDataOf("id" to "", "mode" to "leave-check"))
            .setInitialDelay(LEAVE_CHECK_DELAY, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(LEAVE_CHECK, ExistingWorkPolicy.KEEP, request)
    }

    fun cancelLeaveCheck(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(LEAVE_CHECK)
    }

    /** The phone left the circle a little ago: a departure only if the bridge no longer answers. */
    suspend fun confirmLeave(context: Context) {
        val app = context.applicationContext as CehomeApp
        if (app.home.bridgeAnswers()) {
            AppLog.i(TAG, "left the circle but the bridge still answers: still at home")
            return
        }
        AppLog.i(TAG, "left home")
        app.routines.presence = false
        startAll(context, Starter.Leave, Cause.LEAVE)
    }

    /** Starts a routine in WorkManager: it may wait minutes for the Wi‑Fi or a step, longer than a receiver may run. */
    fun enqueue(context: Context, id: String, mode: String, value: Int = 0, delaySeconds: Long = 0, cause: Cause = Cause.TIME) {
        val request = OneTimeWorkRequestBuilder<RoutineWorker>()
            .setInputData(workDataOf("id" to id, "mode" to mode, "value" to value, "cause" to cause.name))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .apply { if (delaySeconds > 0) setInitialDelay(delaySeconds, TimeUnit.SECONDS) else setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST) }
            .build()
        val name = "routine:$mode:$id" + if (mode == "off") ":$value" else ""
        WorkManager.getInstance(context).enqueueUniqueWork(name, ExistingWorkPolicy.REPLACE, request)
    }

    // --- Pure parts (tested) ---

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
        when (inputData.getString("mode")) {
            "leave-check" -> RoutineRunner.confirmLeave(applicationContext)
            "start" -> RoutineRunner.start(applicationContext, id, runCatching { Cause.valueOf(inputData.getString("cause")!!) }.getOrDefault(Cause.TIME))
            "resume" -> RoutineRunner.run(applicationContext, id, from = inputData.getInt("value", 0))
            "off" -> RoutineRunner.turnOff(applicationContext, id, inputData.getInt("value", 0))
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
        if (event.hasError()) { AppLog.i("Routines", "geofence error ${event.errorCode}"); return }
        val app = context.applicationContext as CehomeApp
        val (cause, starter) = when (event.geofenceTransition) {
            Geofence.GEOFENCE_TRANSITION_ENTER -> Cause.ARRIVE to Starter.Arrive
            Geofence.GEOFENCE_TRANSITION_EXIT -> Cause.LEAVE to Starter.Leave
            else -> return
        }
        val was = app.routines.presence
        AppLog.i("Routines", "crossed home: $cause (was ${was ?: "unknown"})")
        if (cause == Cause.ARRIVE) RoutineRunner.cancelLeaveCheck(context)
        // Indoors the location sometimes jumps out of the circle (the log of 22 Dec: "left" at 00:14, the Hub answering
        // at 00:15): with the bridge paired, a departure counts only once the bridge stops answering.
        if (cause == Cause.LEAVE && was == true && app.home.bridge.paired) {
            RoutineRunner.enqueueLeaveCheck(context)
            return
        }
        app.routines.presence = cause == Cause.ARRIVE
        // The first report after watching starts only says where the phone is: nobody arrived.
        if (was == null || was == (cause == Cause.ARRIVE)) return
        RoutineRunner.startAll(context, starter, cause)
    }
}

/** A routine's time came: start it, and set its next time. */
class RoutineAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra("id") ?: return
        AppLog.i("Routines", "$id: its time came")
        RoutineRunner.enqueue(context, id, "start", cause = Cause.TIME)
        // A little later, so "now" is past this time and the next one is chosen.
        val result = goAsync()
        (context.applicationContext as CehomeApp).appScope.launch {
            try { delay(1_500); RoutineRunner.syncAlarms(context) } finally { result.finish() }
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
