package com.cehome.app.home

/**
 * What the house was before each change, for the routines a light starts. It only counts within one stretch of looking
 * at the house ([HomeState.session]): a light switched on by hand hours ago and seen now, because Cehome is opened or a
 * routine reads the house, did not change now.
 */
class HouseWatch {
    private var before: HomeState? = null

    /** The rooms as they were just before [now], or null when there is nothing to compare it with. */
    fun before(now: HomeState): List<Room>? {
        if (now.loading || now.lightsFrom == null) return null
        val old = before
        before = now
        return old?.takeIf { it.session == now.session && it.lightsFrom == now.lightsFrom }?.rooms
    }
}
