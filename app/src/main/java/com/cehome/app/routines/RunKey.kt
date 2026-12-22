package com.cehome.app.routines

import android.content.Context
import java.util.UUID

/**
 * Cehome's screen can be opened by any app, and the notification of a routine that could not finish opens it asking to run
 * that routine. This key, which only this phone's Cehome knows, goes in that notification: without it nobody else can run one.
 */
object RunKey {
    private const val PREFS = "device_only" // left out of Android's backups (data_extraction_rules.xml)
    private const val KEY = "run_key"

    @Synchronized
    fun of(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return prefs.getString(KEY, null) ?: UUID.randomUUID().toString().also { prefs.edit().putString(KEY, it).apply() }
    }
}
