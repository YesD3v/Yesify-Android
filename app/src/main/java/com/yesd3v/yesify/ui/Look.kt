// SPDX-FileCopyrightText: 2026 YesD3v
// SPDX-License-Identifier: GPL-3.0-only

package com.yesd3v.yesify.ui

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.yesd3v.yesify.data.Prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Yesify's two looks, as on desktop (Settings, Appearance):
 * - **Liquid glass**: translucent panels over the blurred cover, white accents.
 * - **Halftone**: near-black flat panels, one accent color (from the playing cover, or picked), a wash of
 *   the cover in that color behind the page, and the cover as dots on Home.
 *
 * Reading [halftone] or [accent] in a composable makes it follow changes.
 */
object Look {
    var halftone by mutableStateOf(false)
        internal set

    /** The accent on screen: white in liquid glass. */
    var accent by mutableStateOf(Color.White)
        internal set

    /** A cover's main color as an accent: light enough to read on black, soft rather than neon. */
    fun accentFromCover(main: Color?): Color {
        if (main == null) return Color(0xFFECECE8) // a black and white cover
        val (h, s, _) = toHsl(main)
        return fromHsl(h, (s * 1.2f).coerceIn(0.45f, 0.88f), 0.81f)
    }

    /** A picked color as an accent: as picked, unless it's too dark to read on black. */
    fun accentFromChoice(c: Color): Color {
        val (h, s, l) = toHsl(c)
        return if (l >= 0.62f) c else fromHsl(h, s, 0.62f)
    }

    fun parse(hex: String): Color? = runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrNull()

    fun hex(c: Color) = "#%06X".format(c.toArgb() and 0xFFFFFF)

    /** Hue 0..360, saturation and lightness 0..1. */
    fun toHsl(c: Color): Triple<Float, Float, Float> {
        val r = c.red; val g = c.green; val b = c.blue
        val mx = max(r, max(g, b)); val mn = min(r, min(g, b))
        val l = (mx + mn) / 2
        if (mx == mn) return Triple(0f, 0f, l)
        val d = mx - mn
        val s = if (l > 0.5f) d / (2 - mx - mn) else d / (mx + mn)
        val h = when (mx) {
            r -> (g - b) / d + (if (g < b) 6 else 0)
            g -> (b - r) / d + 2
            else -> (r - g) / d + 4
        } * 60
        return Triple(h, s, l)
    }

    fun fromHsl(h: Float, s: Float, l: Float): Color {
        val c = (1 - abs(2 * l - 1)) * s
        val hp = ((h % 360) + 360) % 360 / 60
        val x = c * (1 - abs(hp % 2 - 1))
        val (r, g, b) = when (hp.toInt()) {
            0 -> Triple(c, x, 0f); 1 -> Triple(x, c, 0f); 2 -> Triple(0f, c, x)
            3 -> Triple(0f, x, c); 4 -> Triple(x, 0f, c); else -> Triple(c, 0f, x)
        }
        val m = l - c / 2
        return Color((r + m).coerceIn(0f, 1f), (g + m).coerceIn(0f, 1f), (b + m).coerceIn(0f, 1f))
    }

    /**
     * A picture's main color: the hue most of its colorful pixels share (grey pixels don't vote), or null
     * for a black and white picture. The desktop's CoverColors.MainColor.
     */
    fun mainColor(bmp: Bitmap): Color? {
        val w = bmp.width; val h = bmp.height
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        val n = 36
        val bins = Array(n) { DoubleArray(4) }
        for (p in px) {
            val r = (p shr 16 and 0xFF).toDouble(); val g = (p shr 8 and 0xFF).toDouble(); val b = (p and 0xFF).toDouble()
            val chroma = (max(r, max(g, b)) - min(r, min(g, b))) / 255
            if (chroma < 0.12) continue
            val hue = toHsl(Color(r.toFloat() / 255, g.toFloat() / 255, b.toFloat() / 255)).first / 360
            val k = min(n - 1, (hue * n).toInt())
            val weight = chroma * chroma
            bins[k][0] += r * weight; bins[k][1] += g * weight; bins[k][2] += b * weight; bins[k][3] += weight
        }
        fun around(k: Int, c: Int) = bins[(k - 1 + n) % n][c] + bins[k][c] + bins[(k + 1) % n][c]
        val best = (0 until n).maxBy { around(it, 3) }
        val total = around(best, 3)
        if (total / max(1, w * h) < 0.003) return null
        return Color((around(best, 0) / total / 255).toFloat(), (around(best, 1) / total / 255).toFloat(), (around(best, 2) / total / 255).toFloat())
    }

    private val coverColors = object : LinkedHashMap<String, Color?>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Color?>?) = size > 60
    }

    suspend fun coverColor(context: android.content.Context, url: String?): Color? {
        if (url == null) return null
        synchronized(coverColors) { if (coverColors.containsKey(url)) return coverColors[url] }
        val bmp = loadBitmap(context, url, 48) ?: return null
        val c = withContext(Dispatchers.Default) { mainColor(bmp) }
        synchronized(coverColors) { coverColors[url] = c }
        return c
    }
}

/** A picture as a software bitmap about [size] px across, or null. */
suspend fun loadBitmap(context: android.content.Context, url: String, size: Int): Bitmap? = runCatching {
    val result = context.imageLoader.execute(ImageRequest.Builder(context).data(url).size(size).allowHardware(false).build())
    (result as? SuccessResult)?.image?.toBitmap()
}.getOrNull()

/** Keeps [Look] in step with Settings and (in Halftone) the playing song's cover. */
@Composable
fun LookSync(coverUrl: String?) {
    val look by Prefs.look.collectAsStateWithLifecycle()
    val mode by Prefs.colorMode.collectAsStateWithLifecycle()
    val color by Prefs.color.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(look, mode, color, coverUrl) {
        when {
            look != "halftone" -> { Look.halftone = false; Look.accent = Color.White }
            mode == "theme" -> {
                Look.halftone = true
                Look.accent = Look.accentFromChoice(Look.parse(color) ?: Look.parse(Prefs.DEFAULT_COLOR)!!)
            }
            else -> {
                if (!Look.halftone) Look.accent = Look.accentFromCover(null) // until the cover's color is known
                Look.halftone = true
                Look.accent = Look.accentFromCover(Look.coverColor(context, coverUrl))
            }
        }
    }
}
