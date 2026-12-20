package com.cehome.app.ui

import com.ce.kit.ui.CeSwap
import com.ce.kit.ui.CeOverlay
import com.ce.kit.ui.CeRadius
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ce.kit.ui.LocalMotion
import com.ce.kit.ui.glass.GlassKind
import com.ce.kit.ui.glass.glass

/** True inside the tablet's device window: the screen inside draws no background of its own and takes only the height it needs. */
val LocalInPanel = staticCompositionLocalOf { false }

/** How an open device shows on a wide screen (Settings → Appearance). */
enum class DetailLook { SIDE, FLOATING }

/** Width of the device window on a wide screen. */
val DetailPanelWidth: Dp = 440.dp

/** How clear the glass of the device window is, at least (0–1): the 75 % of the tests César liked. */
private const val WindowTransparency = 0.75f

/** Where the card that was pressed last sits (window coordinates), so the floating window can open beside it. */
object DetailAnchor { var rect: Rect? = null }

/** Marks a card that opens a device: a press notes where it is (for [DetailLook.FLOATING]) and lets the press go on. */
@Composable
fun Modifier.anchorOnPress(): Modifier {
    val bounds = remember { arrayOfNulls<Rect>(1) }
    return onGloballyPositioned { bounds[0] = it.boundsInRoot() }
        .pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                DetailAnchor.rect = bounds[0]
            }
        }
}

/**
 * Where the open device [key] goes: on a phone the whole screen, sliding in from the right. On a wide screen a rounded glass window:
 * - [DetailLook.SIDE]: on one side ([onLeft]), under the header and only as tall as what it holds, sliding in from its edge;
 * - [DetailLook.FLOATING]: next to the card that opened it, growing out of it; a tap outside closes it.
 * Both use the kit's enter/exit springs ([LocalMotion]) and keep the device they had while they leave. Their glass is clearer than
 * the rest of the app (at least [WindowTransparency]), as César chose from the tests on 2026-12-18.
 */
@Composable
fun DetailFrame(wide: Boolean, onLeft: Boolean, look: DetailLook, key: String?, onClose: () -> Unit, content: @Composable (String) -> Unit) {
    if (!wide) { CeOverlay(key, Modifier.fillMaxSize()) { content(it) }; return }
    val motion = LocalMotion.current
    var shown by remember { mutableStateOf(key) }
    if (key != null) shown = key
    val shape = RoundedCornerShape(CeRadius.sheet)
    val inside: @Composable () -> Unit = { CompositionLocalProvider(LocalInPanel provides true) { CeSwap(shown) { device -> device?.let { content(it) } } } }
    val from = { width: Int -> if (onLeft) -width else width }
    val slideIn = if (motion.reduced) fadeIn(motion.fade()) else fadeIn(motion.enter()) + slideInHorizontally(motion.enter(), from)
    val slideOut = if (motion.reduced) fadeOut(motion.fade()) else fadeOut(motion.exit()) + slideOutHorizontally(motion.exit(), from)
    // The veil behind the floating window covers the whole screen, status bar included.
    if (look == DetailLook.FLOATING) AnimatedVisibility(key != null, Modifier.fillMaxSize(), fadeIn(motion.fade()), fadeOut(motion.fade())) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.18f)).clickable(interactionSource = null, indication = null, onClick = onClose))
    }
    val glass = com.ce.kit.ui.theme.LocalGlass.current
    CompositionLocalProvider(com.ce.kit.ui.theme.LocalGlass provides glass.copy(transparency = maxOf(glass.transparency, WindowTransparency))) {
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        when (look) {
            DetailLook.SIDE -> AnimatedVisibility(key != null, Modifier.align(if (onLeft) Alignment.TopStart else Alignment.TopEnd), slideIn, slideOut) {
                Box(
                    Modifier.padding(start = 12.dp, end = 12.dp, top = 76.dp, bottom = 12.dp).width(DetailPanelWidth - 24.dp)
                        .glass(shape, GlassKind.Card, elevation = 12.dp).clip(shape),
                ) { inside() }
            }
            DetailLook.FLOATING -> Floating(key != null, shape, onClose, inside)
        }
        }
    }
}

/** The floating window: beside the pressed card (on whichever side has room), never past the screen's edges. */
@Composable
private fun Floating(visible: Boolean, shape: RoundedCornerShape, onClose: () -> Unit, inside: @Composable () -> Unit) {
    val motion = LocalMotion.current
    val density = LocalDensity.current
    var origin by remember { mutableStateOf(Offset.Zero) }
    // Taken when it opens, so it does not jump if the cards behind move.
    val anchor = remember(visible) { DetailAnchor.rect }
    var onRightOfCard by remember { mutableStateOf(true) }
    Box(
        Modifier.fillMaxSize()
            .onGloballyPositioned { origin = it.positionInRoot() }
            .layout { measurable, constraints ->
                val gap = with(density) { 16.dp.roundToPx() }
                val width = with(density) { DetailPanelWidth.roundToPx() }.coerceAtMost(constraints.maxWidth - 2 * gap)
                val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0, maxWidth = width, maxHeight = (constraints.maxHeight * 0.86f).toInt()))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    val card = anchor?.translate(-origin.x, -origin.y)
                    val x: Int
                    val y: Int
                    if (card == null) {
                        x = (constraints.maxWidth - placeable.width) / 2
                        y = (constraints.maxHeight - placeable.height) / 2
                    } else {
                        val right = card.right.toInt() + gap
                        onRightOfCard = right + placeable.width <= constraints.maxWidth - gap
                        x = if (onRightOfCard) right else (card.left.toInt() - gap - placeable.width).coerceAtLeast(gap)
                        y = (card.top.toInt() - gap * 2).coerceIn(gap, (constraints.maxHeight - placeable.height - gap).coerceAtLeast(gap))
                    }
                    placeable.place(x, y)
                }
            },
    ) {
        AnimatedVisibility(
            visible,
            enter = if (motion.reduced) fadeIn(motion.fade()) else fadeIn(motion.enter()) + scaleIn(motion.enter(), 0.85f, TransformOrigin(if (onRightOfCard) 0f else 1f, 0.15f)),
            exit = if (motion.reduced) fadeOut(motion.fade()) else fadeOut(motion.exit()) + scaleOut(motion.exit(), 0.9f, TransformOrigin(if (onRightOfCard) 0f else 1f, 0.15f)),
        ) {
            Box(Modifier.heightIn(min = 120.dp).glass(shape, GlassKind.Card, elevation = 16.dp).clip(shape)) { inside() }
        }
    }
}
