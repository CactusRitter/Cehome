package com.cehome.app.ui

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OnScreenTest {
    @Test fun `nothing is asked with the app off the screen, and it is asked at once on coming back`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val owner = object : LifecycleOwner {
                val registry = LifecycleRegistry.createUnsafe(this)
                override val lifecycle: Lifecycle get() = registry
            }
            owner.registry.currentState = Lifecycle.State.RESUMED
            var asked = 0
            val job = launch { owner.everyOnScreen(10_000) { asked++ } }
            advanceTimeBy(20_001); runCurrent()
            assertEquals(3, asked)
            owner.registry.currentState = Lifecycle.State.CREATED
            advanceTimeBy(3_600_000); runCurrent()
            assertEquals(3, asked)
            owner.registry.currentState = Lifecycle.State.RESUMED
            runCurrent()
            assertEquals(4, asked)
            job.cancel()
        } finally { Dispatchers.resetMain() }
    }
}
