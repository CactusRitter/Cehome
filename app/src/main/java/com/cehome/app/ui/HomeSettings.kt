package com.cehome.app.ui

import android.Manifest
import android.annotation.SuppressLint
import android.location.Geocoder
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ce.kit.ui.AccentButton
import com.ce.kit.ui.GlassDialog
import com.ce.kit.ui.GlassTextField
import com.ce.kit.ui.PlaceIcon
import com.ce.kit.ui.SoftButton
import com.ce.kit.ui.settings.IconBubble
import com.ce.kit.ui.settings.SettingsCard
import com.cehome.app.CehomeApp
import com.cehome.app.R
import com.cehome.app.routines.HomePlace
import com.cehome.app.routines.RoutineRunner
import com.cehome.app.routines.await
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Settings → Home: where home is, written as an address and shown as one. It is set rarely (only when moving), so it lives here
 * and not among the routines, and every change is confirmed before it is saved.
 */
@Composable
fun HomePage(app: CehomeApp) {
    val context = LocalContext.current
    val store = app.routines
    val place by store.place.collectAsState()
    val scope = rememberCoroutineScope()
    val hint = MaterialTheme.typography.bodySmall
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    var typed by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var proposal by remember { mutableStateOf<HomePlace?>(null) }
    var allowedBackground by remember { mutableStateOf(RoutineRunner.locationAllowed(context, background = true)) }

    var free by remember { mutableStateOf(RoutineRunner.freeOfBattery(context)) }
    val battery = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { free = RoutineRunner.freeOfBattery(context) }

    fun changed() = app.appScope.launch { RoutineRunner.sync(context) }

    suspend fun addressOf(lat: Double, lng: Double): String = withContext(Dispatchers.IO) {
        if (!Geocoder.isPresent()) return@withContext ""
        @Suppress("DEPRECATION")
        runCatching { Geocoder(context).getFromLocation(lat, lng, 1)?.firstOrNull()?.getAddressLine(0).orEmpty() }.getOrDefault("")
    }

    fun search() = scope.launch {
        keyboard?.hide()
        busy = true; failed = false
        val found = withContext(Dispatchers.IO) {
            if (!Geocoder.isPresent()) return@withContext null
            @Suppress("DEPRECATION")
            runCatching { Geocoder(context).getFromLocationName(typed.trim(), 1)?.firstOrNull() }.getOrNull()
        }
        if (found == null) failed = true
        else proposal = HomePlace(found.latitude, found.longitude, address = found.getAddressLine(0) ?: typed.trim())
        busy = false
    }

    @SuppressLint("MissingPermission")
    fun useHere() = scope.launch {
        busy = true; failed = false
        val here = runCatching {
            LocationServices.getFusedLocationProviderClient(context).getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null).await()
        }.getOrNull()
        if (here == null) failed = true
        else proposal = HomePlace(here.latitude, here.longitude, address = addressOf(here.latitude, here.longitude))
        busy = false
    }
    val background = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowedBackground = it; changed() }
    val foreground = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted -> if (granted.values.any { it }) useHere() }

    // The address of an old place, saved before addresses existed, is looked up once.
    var shown by remember(place) { mutableStateOf(place?.address.orEmpty()) }
    androidx.compose.runtime.LaunchedEffect(place) {
        val p = place
        if (p != null && p.address.isBlank()) {
            val a = addressOf(p.latitude, p.longitude)
            if (a.isNotBlank()) { shown = a; store.setPlace(p.copy(address = a)) }
        }
    }

    SettingsCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBubble(40.dp) { Icon(PlaceIcon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.home_place_title), style = MaterialTheme.typography.titleSmall)
                val p = place
                Text(
                    when {
                        p == null -> stringResource(R.string.home_place_none)
                        shown.isNotBlank() -> shown
                        else -> "%.5f, %.5f".format(p.latitude, p.longitude)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (p != null) Text(stringResource(R.string.home_place_set), style = hint, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    SettingsCard {
        Text(stringResource(R.string.home_address_change), style = MaterialTheme.typography.titleSmall)
        GlassTextField(typed, { typed = it; failed = false }, placeholder = stringResource(R.string.home_address_hint), singleLine = true)
        if (failed) Text(stringResource(R.string.home_address_failed), style = hint, color = MaterialTheme.colorScheme.error)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AccentButton(stringResource(if (busy) R.string.loading else R.string.home_address_search), { if (!busy && typed.isNotBlank()) search() })
            SoftButton(stringResource(R.string.home_place_here), {
                if (busy) return@SoftButton
                if (RoutineRunner.locationAllowed(context, background = false)) useHere()
                else foreground.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            })
        }
    }
    if (place != null && !allowedBackground && app.routines.routines.collectAsState().value.any(RoutineRunner::needsPlace)) {
        SettingsCard {
            Text(stringResource(R.string.location_background_body), style = hint, color = MaterialTheme.colorScheme.error)
            AccentButton(stringResource(R.string.location_background_allow), { background.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION) })
        }
    }
    if (place != null && !free && app.routines.routines.collectAsState().value.any(RoutineRunner::needsPlace)) {
        SettingsCard {
            Text(stringResource(R.string.battery_title), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.battery_body), style = hint, color = MaterialTheme.colorScheme.onSurfaceVariant)
            AccentButton(stringResource(R.string.battery_allow), {
                @SuppressLint("BatteryLife") // Cehome is not in Play, and its routines are what this exists for.
                val ask = android.content.Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, android.net.Uri.parse("package:" + context.packageName))
                runCatching { battery.launch(ask) }
            })
        }
    }
    val pending = proposal
    GlassDialog(
        visible = pending != null,
        title = stringResource(R.string.home_confirm_title),
        message = stringResource(R.string.home_confirm_body, pending?.address?.takeIf { it.isNotBlank() } ?: "%.5f, %.5f".format(pending?.latitude ?: 0.0, pending?.longitude ?: 0.0)),
        confirmLabel = stringResource(R.string.home_confirm_yes),
        onConfirm = { pending?.let { store.setPlace(it); shown = it.address; typed = ""; app.routines.presence = null; changed() }; proposal = null },
        onDismiss = { proposal = null },
    )
}
