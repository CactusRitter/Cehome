package com.cehome.app.routines

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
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
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Runs a routine: arriving home waits (up to a few minutes) for the home Wi‑Fi so the lights go through the bridge;
 * leaving home goes through Google Home. If the house cannot be reached (Google Home only takes orders from an app on
 * screen), a notification offers to run it with one tap.
 */
object RoutineRunner {
    private const val TAG = "Routines"
    const val CHANNEL = "routines"
    const val EXTRA_RUN = "run_routine"

    /** Runs the routine [id] now; returns true if every step worked. */
    suspend fun run(context: Context, id: String, waitForHome: Boolean): Boolean {
        val app = context.applicationContext as CehomeApp
        val routine = app.routines.routine(id) ?: return true
        if (routine.actions.isEmpty()) return true
        if (waitForHome && app.home.bridge.paired) {
            // The phone joins the home Wi‑Fi a little after crossing into the circle.
            repeat(24) { if (app.home.bridgeNearby()) return@repeat; delay(10_000) }
        }
        val house = app.home.loadNow()
        var ok = house.lightsFrom != null || routine.actions.all { it is Action.Music || it is Action.MusicPause }
        for (action in routine.actions) {
            val done = runCatching {
                when (action) {
                    Action.AllOff -> house.rooms.forEach { app.home.switchRoom(it, false) }
                    is Action.RoomOff -> house.rooms.firstOrNull { it.name.equals(action.room, true) }?.let { app.home.switchRoom(it, false) } ?: error("no room ${action.room}")
                    is Action.RoomOn -> {
                        val room = house.rooms.firstOrNull { it.name.equals(action.room, true) } ?: error("no room ${action.room}")
                        val scene = action.scene?.let { name -> room.scenes.firstOrNull { it.name.equals(name, true) } }
                        if (scene != null) app.home.recallScene(scene) else app.home.switchRoom(room, true)
                    }
                    is Action.Music -> app.spotify.playContext(action.uri, app.spotify.deviceNamed(action.device))
                    Action.MusicPause -> app.spotify.pause()
                }
            }.onFailure { AppLog.e(TAG, "$id: $action failed", it) }.isSuccess
            ok = ok && done
        }
        AppLog.i(TAG, "$id routine ${if (ok) "done" else "incomplete"}")
        return ok
    }

    /** "Could not finish arriving/leaving home: tap to do it" — opens Cehome, which runs it on screen. */
    @SuppressLint("MissingPermission")
    fun notifyFailed(context: Context, trigger: Trigger) {
        if (!Notifications.permissionGranted(context)) return
        Notifications.ensureChannel(context, CHANNEL, context.getString(R.string.routines_channel))
        val open = PendingIntent.getActivity(
            context, trigger.ordinal,
            Intent(context, MainActivity::class.java).putExtra(EXTRA_RUN, trigger.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val title = context.getString(if (trigger == Trigger.ARRIVE) R.string.routine_arrive else R.string.routine_leave)
        NotificationManagerCompat.from(context).notify(
            100 + trigger.ordinal,
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(context.getString(R.string.routine_failed_tap))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build(),
        )
    }

    // --- The circle around home (Google Play's geofences, watched by the phone even while Cehome is closed) ---

    fun locationAllowed(context: Context, background: Boolean): Boolean {
        fun has(p: String) = ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED
        val fg = has(Manifest.permission.ACCESS_FINE_LOCATION) || has(Manifest.permission.ACCESS_COARSE_LOCATION)
        return if (background) fg && has(Manifest.permission.ACCESS_BACKGROUND_LOCATION) else fg
    }

    private fun pending(context: Context) = PendingIntent.getBroadcast(
        context, 0, Intent(context, HomeFenceReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
    )

    /** Watches the circle around home while a routine is on (and nothing otherwise). Call after any change. */
    @SuppressLint("MissingPermission")
    suspend fun sync(context: Context) {
        val app = context.applicationContext as CehomeApp
        val client = LocationServices.getGeofencingClient(context)
        runCatching { client.removeGeofences(pending(context)).await() }
        val place = app.routines.place.value
        val wanted = app.routines.routines.value.filter { it.trigger != Trigger.MANUAL && it.enabled && it.actions.isNotEmpty() }
        if (place == null || wanted.isEmpty() || !locationAllowed(context, background = true)) return
        val fence = Geofence.Builder()
            .setRequestId("home")
            .setCircularRegion(place.latitude, place.longitude, place.radius)
            .setExpirationDuration(Geofence.NEVER_EXPIRE)
            .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER or Geofence.GEOFENCE_TRANSITION_EXIT)
            .setNotificationResponsiveness(60_000)
            .build()
        runCatching { client.addGeofences(GeofencingRequest.Builder().setInitialTrigger(0).addGeofence(fence).build(), pending(context)).await() }
            .onSuccess { AppLog.i(TAG, "watching home") }
            .onFailure { AppLog.e(TAG, "could not watch home", it) }
    }

    /** Queues the routine in WorkManager (it may wait minutes for the Wi‑Fi: longer than a receiver may run). */
    fun enqueue(context: Context, trigger: Trigger) {
        val request = OneTimeWorkRequestBuilder<RoutineWorker>()
            .setInputData(workDataOf("trigger" to trigger.name))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("routine", ExistingWorkPolicy.REPLACE, request)
    }
}

class RoutineWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val trigger = runCatching { Trigger.valueOf(inputData.getString("trigger").orEmpty()) }.getOrNull() ?: return Result.success()
        val app = applicationContext as CehomeApp
        if (app.routines.routine(trigger.name)?.enabled != true) return Result.success()
        if (!RoutineRunner.run(applicationContext, trigger.name, waitForHome = trigger == Trigger.ARRIVE)) RoutineRunner.notifyFailed(applicationContext, trigger)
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
        val trigger = when (event.geofenceTransition) {
            Geofence.GEOFENCE_TRANSITION_ENTER -> Trigger.ARRIVE
            Geofence.GEOFENCE_TRANSITION_EXIT -> Trigger.LEAVE
            else -> return
        }
        AppLog.i("Routines", "crossed home: $trigger")
        RoutineRunner.enqueue(context, trigger)
    }
}

/** After a restart or an update the phone forgets the circle: watch it again. */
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
