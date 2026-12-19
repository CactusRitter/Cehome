package com.cehome.app.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity

/**
 * A row that scrolls sideways inside a screen that also changes page sideways (the scenes of a room, inside the pager of
 * rooms): a drag that starts on the row belongs to the row, even at its end, so reaching the last scene never jumps to the
 * next room. Rooms change by swiping anywhere else. A row whose items all fit does not scroll, so it lets the drag through.
 */
@Composable
fun Modifier.ownsHorizontalDrags(state: LazyListState): Modifier {
    val connection = remember(state) {
        object : NestedScrollConnection {
            private val scrolls get() = state.canScrollForward || state.canScrollBackward
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
                if (scrolls) Offset(available.x, 0f) else Offset.Zero

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity =
                if (scrolls) Velocity(available.x, 0f) else Velocity.Zero
        }
    }
    return nestedScroll(connection)
}
