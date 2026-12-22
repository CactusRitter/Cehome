package com.cehome.app.google

import androidx.activity.ComponentActivity
import com.cehome.app.home.LightColor
import com.cehome.app.home.Media
import com.cehome.app.home.Room
import com.google.home.PermissionsState
import kotlinx.coroutines.flow.Flow

/** What Cehome asks of Google Home ([GoogleHome]); the tests put a house of their own in its place. */
interface GoogleHouse {
    /** Must be called in every onCreate of the activity that may ask for access. */
    fun attach(activity: ComponentActivity)
    val permission: Flow<PermissionsState>
    /** Shows Google's own screens (account, house, devices). Returns true once access is granted. */
    suspend fun requestAccess(): Boolean

    suspend fun load(): Pair<List<Room>, List<Media>>
    suspend fun media(): List<Media>
    suspend fun setOn(id: String, on: Boolean)
    suspend fun setLevel(id: String, level: Float)
    suspend fun setColor(id: String, color: LightColor)
    suspend fun setVolume(id: String, volume: Float)
}
