// SPDX-FileCopyrightText: 2026 YesD3v
// SPDX-License-Identifier: GPL-3.0-only

package com.yesd3v.yesify.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** Spring used for presses and small UI moves: quick, with a little bounce. */
fun <T> bouncy() = spring<T>(dampingRatio = 0.5f, stiffness = 500f)

/**
 * A click that squashes the element while pressed and springs back on release, so every button
 * answers the finger. [indication] keeps Material's ripple too (for rows); buttons go without.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun Modifier.bounceClick(
    scaleDown: Float = 0.86f,
    enabled: Boolean = true,
    /** Holding down (with a buzz): a menu, usually. */
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) scaleDown else 1f, bouncy(), label = "press")
    graphicsLayer { scaleX = scale; scaleY = scale }.then(
        if (onLongClick == null) Modifier.clickable(interactionSource = source, indication = null, enabled = enabled, onClick = onClick)
        else Modifier.combinedClickable(interactionSource = source, indication = null, enabled = enabled, onLongClick = onLongClick, onClick = onClick)
    )
}

/** Squash only, for elements that handle their own clicks with [source]. */
fun Modifier.pressScale(source: MutableInteractionSource, scaleDown: Float = 0.97f): Modifier = composed {
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) scaleDown else 1f, bouncy(), label = "press")
    graphicsLayer { scaleX = scale; scaleY = scale }
}

/**
 * Fades and rises in the first time the element shows up (a list row, a tile, a section), staggered by
 * [index] for the first few so a freshly loaded list ripples in. Seen once, it stays put when
 * scrolled back to (the flag is saved with the list item).
 */
@Composable
fun Modifier.riseIn(index: Int = 0): Modifier {
    var shown by rememberSaveable { mutableStateOf(false) }
    val progress = remember { Animatable(if (shown) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!shown) {
            if (index in 1..9) delay(index * 40L)
            progress.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
            shown = true
        }
    }
    return graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * 28.dp.toPx()
    }
}

/**
 * Play ▶ morphing into pause ❚❚ and back: the triangle is cut down the middle into two pieces that
 * each stretch into one of the bars.
 */
@Composable
fun PlayPauseIcon(playing: Boolean, color: Color, modifier: Modifier) {
    val t by animateFloatAsState(if (playing) 1f else 0f, spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow), label = "playPause")
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        fun p(x: Float, y: Float) = Offset(x * w, y * h)
        fun lerp(a: Offset, b: Offset) = Offset(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
        // Play: a triangle (0.24,0.14)-(0.86,0.5)-(0.24,0.86), split at x = 0.55.
        val playLeft = listOf(p(0.24f, 0.14f), p(0.55f, 0.32f), p(0.55f, 0.68f), p(0.24f, 0.86f))
        val playRight = listOf(p(0.55f, 0.32f), p(0.86f, 0.5f), p(0.86f, 0.5f), p(0.55f, 0.68f))
        // Pause: two bars.
        val pauseLeft = listOf(p(0.22f, 0.15f), p(0.42f, 0.15f), p(0.42f, 0.85f), p(0.22f, 0.85f))
        val pauseRight = listOf(p(0.58f, 0.15f), p(0.78f, 0.15f), p(0.78f, 0.85f), p(0.58f, 0.85f))
        val stroke = Stroke(width = w * 0.07f, join = StrokeJoin.Round)
        for ((a, b) in listOf(playLeft to pauseLeft, playRight to pauseRight)) {
            val path = Path().apply {
                val pts = a.zip(b).map { (x, y) -> lerp(x, y) }
                moveTo(pts[0].x, pts[0].y)
                for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
                close()
            }
            drawPath(path, color, style = Fill)
            drawPath(path, color, style = stroke) // softens the corners
        }
    }
}
