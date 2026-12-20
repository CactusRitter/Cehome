package com.cehome.app.ui

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ce.kit.ui.SelectableChip
import com.ce.kit.ui.SoftButton
import com.ce.kit.ui.settings.SettingsCard
import com.cehome.app.CehomeApp
import com.cehome.app.R
import com.cehome.app.hue.HueTimer
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Date

private val Minutes = listOf(15, 30, 60, 120)

/** "Turn off in…" for one light or room [target]; the timer lives in the bridge. Nothing to show if off with no timer. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TimerCard(app: CehomeApp, target: String, on: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var timer by remember(target) { mutableStateOf<HueTimer?>(null) }
    var failed by remember(target) { mutableStateOf(false) }
    LaunchedEffect(target) { timer = app.home.timer(target) }
    // Forget it once it has fired.
    LaunchedEffect(timer) {
        val running = timer ?: return@LaunchedEffect
        delay((running.endsAt - System.currentTimeMillis()).coerceAtLeast(0) + 2_000)
        timer = null
    }
    fun set(minutes: Int?) = scope.launch {
        failed = !app.home.setTimer(target, minutes)
        timer = app.home.timer(target)
    }
    com.ce.kit.ui.CeReveal(on || timer != null) { SettingsCard {
        Text(stringResource(R.string.timer_title), style = MaterialTheme.typography.titleMedium)
        com.ce.kit.ui.CeReveal(on) { FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Minutes.forEach { m ->
                SelectableChip(
                    if (m < 60) stringResource(R.string.timer_minutes, m) else stringResource(R.string.timer_hours, m / 60),
                    false,
                    { set(m) },
                )
            }
        } }
        com.ce.kit.ui.CeReveal(timer) { androidx.compose.foundation.layout.Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.timer_ends, DateFormat.getTimeFormat(context).format(Date(it.endsAt))),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            SoftButton(stringResource(R.string.timer_cancel), { set(null) })
        } }
        com.ce.kit.ui.CeReveal(failed) { Text(stringResource(R.string.command_failed), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
    } }
}
