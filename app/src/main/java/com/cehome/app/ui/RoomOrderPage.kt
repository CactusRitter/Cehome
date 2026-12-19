package com.cehome.app.ui

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.ce.kit.ui.glass.onBackdrop
import com.cehome.app.CehomeApp
import com.cehome.app.R
import kotlin.math.roundToInt

/** Settings → Room order: every room with a handle (≡) to drag it to another place. */
@Composable
fun RoomOrderPage(app: CehomeApp) {
    val house by app.home.state.collectAsState()
    val rooms = house.rooms.map { it.name }
    val colors = MaterialTheme.colorScheme
    Text(stringResource(R.string.room_order_intro), Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.bodyMedium, color = onBackdrop(colors.onSurfaceVariant))
    if (rooms.isEmpty()) {
        Text(stringResource(R.string.room_order_none), Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.bodyMedium, color = onBackdrop(colors.onSurface))
        return
    }
    var list by remember(rooms) { mutableStateOf(rooms) }
    var dragging by remember { mutableIntStateOf(-1) }
    var offset by remember { mutableFloatStateOf(0f) }
    var rowHeight by remember { mutableFloatStateOf(1f) }
    // The gesture outlives the recompositions a move causes: it reads the latest rooms.
    val saved by rememberUpdatedState(rooms)
    list.forEachIndexed { i, name ->
        val moving = i == dragging
        Column(
            Modifier
                .onSizeChanged { rowHeight = it.height.toFloat().coerceAtLeast(1f) }
                .zIndex(if (moving) 1f else 0f)
                .graphicsLayer { translationY = if (moving) offset else 0f },
        ) {
            com.ce.kit.ui.settings.SettingsCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    Icon(
                        Icons.Filled.Menu, stringResource(R.string.room_order_move, name),
                        Modifier.size(40.dp).pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { dragging = i; offset = 0f },
                                onDragEnd = { dragging = -1; offset = 0f; if (list != saved) app.settings.setRoomOrder(list) },
                                onDragCancel = { dragging = -1; offset = 0f; list = saved },
                            ) { change, amount ->
                                change.consume()
                                offset += amount.y
                                val from = dragging
                                val to = (from + (offset / rowHeight).roundToInt()).coerceIn(0, list.lastIndex)
                                if (from >= 0 && to != from) {
                                    list = list.toMutableList().apply { add(to, removeAt(from)) }
                                    offset -= (to - from) * rowHeight
                                    dragging = to
                                }
                            }
                        }.padding(8.dp),
                        tint = colors.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
