package com.cehome.app.home

/**
 * The rooms in the order chosen in Settings (by name: the bridge and Google Home give the same room different ids).
 * Rooms not in [order] go after the others, alphabetically.
 */
fun orderRooms(rooms: List<Room>, order: List<String>): List<Room> {
    val place = order.withIndex().associate { it.value.lowercase() to it.index }
    return rooms.sortedWith(compareBy<Room> { place[it.name.lowercase()] ?: Int.MAX_VALUE }.thenBy { it.name.lowercase() })
}
