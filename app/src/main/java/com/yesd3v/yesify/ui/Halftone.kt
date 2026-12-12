// SPDX-FileCopyrightText: 2026 YesD3v
// SPDX-License-Identifier: GPL-3.0-only

package com.yesd3v.yesify.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.sin

/** How many dots across [HalftoneDots] draws a cover with. */
private const val DOTS = 26

/**
 * A cover drawn as dots in the accent color, a dot's size the brightness under it, like the desktop's
 * Halftone wave: the dots breathe in a slow wave, livelier while music plays.
 */
@Composable
fun HalftoneDots(coverUrl: String?, playing: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val levels by produceState<FloatArray?>(null, coverUrl) {
        value = coverUrl?.let { url ->
            withContext(Dispatchers.Default) {
                val bmp = loadBitmap(context, url, DOTS) ?: return@withContext null
                val s = android.graphics.Bitmap.createScaledBitmap(bmp, DOTS, DOTS, true)
                val px = IntArray(DOTS * DOTS).also { s.getPixels(it, 0, DOTS, 0, 0, DOTS, DOTS) }
                val grey = FloatArray(px.size) { i ->
                    val c = px[i]
                    (0.299f * (c shr 16 and 255) + 0.587f * (c shr 8 and 255) + 0.114f * (c and 255)) / 255f
                }
                // Stretch the contrast so a dark or a pale cover still has a shape.
                val lo = grey.min(); val hi = grey.max()
                if (hi - lo < 0.05f) grey else FloatArray(grey.size) { (grey[it] - lo) / (hi - lo) }
            }
        }
    }
    val wave = rememberInfiniteTransition(label = "dots")
    val phase by wave.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(if (playing) 2600 else 7000, easing = LinearEasing), RepeatMode.Restart), label = "phase")
    val accent = Glass.Accent
    Canvas(modifier) {
        val cell = size.width / DOTS
        val rows = (size.height / cell).toInt().coerceAtMost(DOTS)
        val top = (size.height - rows * cell) / 2
        val swing = if (playing) 0.22f else 0.1f
        val l = levels
        for (y in 0 until rows) for (x in 0 until DOTS) {
            val v = l?.get(y * DOTS + x) ?: run {
                // No cover yet: a soft round glow.
                val dx = (x - DOTS / 2f) / DOTS; val dy = (y - rows / 2f) / DOTS
                (1f - 2.2f * kotlin.math.sqrt(dx * dx + dy * dy)).coerceIn(0f, 1f)
            }
            val breathe = 1f + swing * sin(phase - (x + y) * 0.35f)
            val r = cell * 0.5f * (v * breathe).coerceIn(0f, 1.05f)
            if (r > 0.4f) drawCircle(accent, r, Offset(x * cell + cell / 2, top + y * cell + cell / 2), alpha = 0.35f + 0.65f * v)
        }
    }
}

/**
 * Home's hero, as on the desktop: "My Mix", every mix of yours shuffled together, with the playing (or
 * last played) cover beside it: as dots in Halftone, as the cover in Liquid glass.
 */
@Composable
fun MyMixHero(coverUrl: String?, playing: Boolean, onPlay: () -> Unit) {
    Row(
        Modifier.riseIn().padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().height(150.dp).glass(24.dp).clip(RoundedCornerShape(24.dp)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(start = 20.dp, top = 14.dp, bottom = 14.dp).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
            Text("My", fontWeight = FontWeight.Black, fontSize = 22.sp, lineHeight = 24.sp)
            Text("Mix", fontWeight = FontWeight.Black, fontSize = 38.sp, lineHeight = 40.sp, color = if (Look.halftone) Glass.Accent else Color.White)
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.bounceClick(0.9f, onClick = onPlay).clip(CircleShape).background(if (Look.halftone) Glass.Accent else Color.White)
                    .padding(start = 12.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.PlayArrow, null, tint = Color.Black, modifier = Modifier.size(20.dp))
                Text("Play", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
        }
        Box(Modifier.fillMaxHeight().aspectRatio(1f).padding(10.dp)) {
            if (Look.halftone) HalftoneDots(coverUrl, playing, Modifier.fillMaxSize())
            else if (coverUrl != null) Cover(coverUrl, 130.dp, 16.dp)
        }
    }
}
