package com.cehome.app.ui

import kotlin.math.roundToInt
import com.ce.kit.ui.CeRadius
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ce.kit.ui.glass.GlassKind
import com.ce.kit.ui.glass.glass
import com.ce.kit.ui.glass.glassSpring
import com.ce.kit.ui.glass.onBackdrop
import com.ce.kit.ui.settings.IconBubble
import com.ce.kit.ui.theme.LocalSkin

/** The card shape of the family (Cenotes' note cards), adapted by the chosen look. */
@Composable
fun tileShape() = LocalSkin.current.shape(RoundedCornerShape(CeRadius.panel))

/**
 * A section title drawn straight on the background, readable in every look (white on the teal of Retro 98). In a list with
 * the 12 dp margin of every screen it starts 20 dp from the edge, as the section titles of the other Ce apps.
 */
@Composable
fun BackdropTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        modifier.padding(horizontal = 8.dp, vertical = 8.dp),
        style = MaterialTheme.typography.labelMedium,
        color = onBackdrop(MaterialTheme.colorScheme.onSurfaceVariant),
    )
}

/**
 * One light, plug, speaker or room, as in Google Home: tap switches it, sliding sideways sets its brightness (or volume),
 * shown as a fill growing behind the content, and a long press opens all its controls.
 */
@Composable
fun ControlTile(
    icon: ImageVector,
    name: String,
    status: String,
    on: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    /** 0..1 when it can be dimmed; null hides the fill and turns off sliding. */
    level: Float? = null,
    onToggle: () -> Unit,
    onLevel: ((Float) -> Unit)? = null,
    onDetails: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    height: androidx.compose.ui.unit.Dp = 76.dp,
) {
    val shape = tileShape()
    val haptics = LocalHapticFeedback.current
    var dragLevel by remember { mutableStateOf<Float?>(null) }
    val shownLevel by animateFloatAsState(if (on || dragLevel != null) (dragLevel ?: level ?: 0f) else 0f, glassSpring(), label = "fill")
    val toggle by rememberUpdatedState(onToggle)
    val details by rememberUpdatedState(onDetails)
    val setLevel by rememberUpdatedState(onLevel)
    val colors = MaterialTheme.colorScheme
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .glass(shape, GlassKind.Card)
            .clip(shape)
            .semantics {
                role = Role.Switch
                contentDescription = name
                stateDescription = status
            }
            .pointerInput(enabled) {
                if (enabled) detectTapGestures(
                    onTap = { toggle() },
                    onLongPress = { details?.let { haptics.performHapticFeedback(HapticFeedbackType.LongPress); it() } },
                )
            }
            .pointerInput(enabled, level != null) {
                if (enabled && level != null) detectHorizontalDragGestures(
                    onDragStart = { dragLevel = (it.x / size.width).coerceIn(0f, 1f) },
                    onDragEnd = { dragLevel?.let { l -> setLevel?.invoke(l) }; dragLevel = null },
                    onDragCancel = { dragLevel = null },
                ) { change, _ ->
                    val l = (change.position.x / size.width).coerceIn(0f, 1f)
                    dragLevel = l
                    setLevel?.invoke(l)
                }
            },
    ) {
        if (level != null && shownLevel > 0f) Box(Modifier.fillMaxHeight().fillMaxWidth(shownLevel).background(colors.primary.copy(alpha = 0.16f)))
        Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBubble(size = 40.dp, background = if (on && enabled) colors.primaryContainer else colors.surfaceVariant.copy(alpha = 0.6f)) {
                Icon(icon, null, Modifier.size(22.dp), tint = if (on && enabled) colors.onPrimaryContainer else colors.onSurfaceVariant)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (dragLevel != null) "${(dragLevel!! * 100).roundToInt()} %" else status,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (enabled) colors.onSurfaceVariant else colors.error,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            trailing?.invoke()
        }
    }
}
