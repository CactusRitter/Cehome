package com.cehome.app.ui

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/**
 * Does [block] every [millis], only while Cehome is on screen, and at once on coming back. A LaunchedEffect alone goes on
 * with the app closed: Spotify was asked every 10 seconds all day and night (César's log, 2026-12-28).
 */
suspend fun LifecycleOwner.everyOnScreen(millis: Long, block: suspend () -> Unit) = repeatOnLifecycle(Lifecycle.State.STARTED) {
    while (isActive) { block(); delay(millis) }
}
