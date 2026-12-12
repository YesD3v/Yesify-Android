// SPDX-FileCopyrightText: 2026 YesD3v
// SPDX-License-Identifier: GPL-3.0-only

package com.yesd3v.yesify.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import com.yesd3v.yesify.data.CoverUrls
import com.yesd3v.yesify.data.YouTubeMusic
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** A cover Yesify draws itself ([CoverUrls]): drawn the first time it's shown, then kept. */
@Composable
fun DotCoverImage(url: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val bmp by produceState<ImageBitmap?>(DotCovers.cached(url)?.asImageBitmap(), url) {
        if (value == null) value = DotCovers.get(context, url)?.asImageBitmap()
    }
    bmp?.let { Image(it, null, modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
}

/**
 * The desktop app's MixCovers and GenreCards, drawn with Android's canvas: a picture as a grid of dots in
 * one color, the Yesify mark in the corner, and a name in big wide letters. Kept in memory and as files in
 * the cache folder, so each is drawn once.
 */
object DotCovers {
    private const val VERSION = 1 // goes up when the drawing changes
    private const val DOTS = 36 // per side of a mix cover
    private const val SIZE = 360 // px of a mix cover (the desktop draws 480; its measures are scaled)
    private const val CARD_COLUMNS = 48
    private const val CARD_ROWS = 30
    private const val CARD_CELL = 8

    /** Hues for pictures without a color of their own. */
    private val HUES = doubleArrayOf(198.0, 52.0, 232.0, 342.0, 152.0, 28.0, 276.0, 8.0, 96.0, 310.0, 176.0, 72.0)

    private val memory = object : LruCache<String, Bitmap>(24 shl 20) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val making = ConcurrentHashMap<String, CompletableDeferred<Bitmap?>>()
    private val gate = Semaphore(2)
    private val music by lazy { YouTubeMusic() }

    fun cached(url: String): Bitmap? = memory.get(url)

    suspend fun get(context: Context, url: String): Bitmap? {
        memory.get(url)?.let { return it }
        val mine = CompletableDeferred<Bitmap?>()
        val other = making.putIfAbsent(url, mine)
        if (other != null) return other.await()
        val bmp = try {
            gate.withPermit { load(context, url) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            mine.complete(null); making.remove(url); throw e
        } catch (_: Exception) { null }
        bmp?.let { memory.put(url, it) }
        mine.complete(bmp)
        making.remove(url)
        return bmp
    }

    private suspend fun load(context: Context, url: String): Bitmap? {
        val (kind, v) = CoverUrls.parse(url)
        // A chart shows one of today's top songs, so it's drawn again each day.
        val day = if (kind == "chart") SimpleDateFormat("yyyyMMdd", Locale.US).format(Date()) else ""
        val dir = File(context.cacheDir, "dotcovers").apply { mkdirs() }
        val file = File(dir, sha1("$VERSION|$url|$day").take(20) + ".png")
        withContext(Dispatchers.IO) { android.graphics.BitmapFactory.decodeFile(file.path) }?.let { return it }

        val bmp = when (kind) {
            "genre" -> withContext(Dispatchers.Default) { drawGenre(v["t"].orEmpty()) }
            "mix" -> {
                val picture = v["s"]?.let { picture(context, it) } ?: Picture()
                val hue = picture.hue ?: if (picture.hasImage) -1.0 else HUES[(v["h"]?.toIntOrNull() ?: v["t"].hashCode()).mod(HUES.size)]
                withContext(Dispatchers.Default) { draw(picture, hue, v["t"].orEmpty()) }
            }
            else -> {
                val id = v["id"].orEmpty()
                val chart = kind == "chart"
                val seed = MessageDigest.getInstance("SHA-1").digest(id.toByteArray())
                val art = if (chart) chartPicture(context, id, (seed[0].toInt() and 0xFF) % 3) else null
                val picture = art?.takeIf { it.hasImage } ?: Picture.pattern(if (chart) Picture.BARS else (seed[1].toInt() and 0xFF) % 6, seed)
                val hue = (((seed[2].toInt() and 0xFF) * 256 + (seed[3].toInt() and 0xFF)) % 360).toDouble()
                withContext(Dispatchers.Default) { draw(picture, hue, coverLines(v["t"].orEmpty(), chart)) }
            }
        }
        withContext(Dispatchers.IO) {
            runCatching {
                val tmp = File(dir, file.name + ".tmp")
                tmp.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                tmp.renameTo(file)
            }
            // Covers of days ago.
            dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 7 * 86_400_000L }?.forEach { it.delete() }
        }
        return bmp
    }

    private suspend fun picture(context: Context, url: String): Picture? =
        loadBitmap(context, url, DOTS * 6)?.let { withContext(Dispatchers.Default) { Picture.from(it, DOTS) } }

    private suspend fun chartPicture(context: Context, id: String, rank: Int): Picture? = runCatching {
        val songs = music.playlist(id, max = 1).songs
        val url = (songs.drop(rank) + songs).firstNotNullOfOrNull { it.imageUrl } ?: return null
        picture(context, url)
    }.getOrNull()

    private fun sha1(s: String) = MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    // ---------------------------------------------------------------- drawing

    private fun draw(picture: Picture, hue: Double, text: String): Bitmap {
        val bmp = paint(picture::at, DOTS, DOTS, SIZE, SIZE, hue,
            dim = { _, v -> 1 - 0.62 * ((v - 0.6) / 0.25).coerceIn(0.0, 1.0) }, // the dots step back behind the letters
            shade = { _, v -> 0.55 * ((v - 0.5) / 0.5).coerceIn(0.0, 1.0) })   // and there's a little more depth under them
        val canvas = Canvas(bmp)
        canvas.scale(SIZE / 480f, SIZE / 480f) // the desktop's measures
        drawMark(canvas)
        drawText(canvas, text)
        return bmp
    }

    /**
     * A picture made of dots in one color ([hue]; below 0 is grey), as bright and big as [light] says.
     * [dim] fades the dots and [shade] darkens everything, by where (0..1 across, 0..1 down).
     */
    private fun paint(light: (Int, Int) -> Double, columns: Int, rows: Int, width: Int, height: Int, hue: Double,
                      dim: (Double, Double) -> Double, shade: (Double, Double) -> Double): Bitmap {
        val grey = hue < 0
        fun tone(s: Double, l: Double) = Look.fromHsl(if (grey) 0f else hue.toFloat(), if (grey) 0f else s.toFloat(), l.toFloat()).toArgb()

        val cell = width.toDouble() / columns
        val radius = DoubleArray(columns * rows); val alpha = DoubleArray(columns * rows)
        val dark = DoubleArray(columns * rows); val color = IntArray(columns * rows)
        for (y in 0 until rows) for (x in 0 until columns) {
            val lum = light(x, y)
            val u = (x + 0.5) / columns; val v = (y + 0.5) / rows
            val i = y * columns + x
            radius[i] = cell * 0.5 * (0.30 + 0.64 * sqrt(lum))
            alpha[i] = dim(u, v) * (0.45 + 0.55 * lum)
            dark[i] = shade(u, v)
            color[i] = tone(0.62 + 0.2 * lum, (if (grey) 0.28 else 0.30) + (if (grey) 0.42 else 0.35) * lum)
        }
        val top = tone(0.72, if (grey) 0.16 else 0.22); val bottom = tone(0.78, if (grey) 0.07 else 0.12); val deep = tone(0.8, 0.06)
        val px = IntArray(width * height)
        for (y in 0 until height) {
            val t = (y + 0.5) / height
            val backR = ch(top, 16) + (ch(bottom, 16) - ch(top, 16)) * t
            val backG = ch(top, 8) + (ch(bottom, 8) - ch(top, 8)) * t
            val backB = ch(top, 0) + (ch(bottom, 0) - ch(top, 0)) * t
            val row = min(rows - 1, (y / cell).toInt())
            val dy = y + 0.5 - (row + 0.5) * cell
            for (x in 0 until width) {
                val column = min(columns - 1, (x / cell).toInt())
                val dx = x + 0.5 - (column + 0.5) * cell
                val i = row * columns + column
                val on = alpha[i] * (radius[i] - sqrt(dx * dx + dy * dy) + 0.5).coerceIn(0.0, 1.0)
                val d = dark[i]; val c = color[i]
                fun blend(under: Double, shift: Int): Int {
                    val v = under + (ch(c, shift) - under) * on
                    return (v + (ch(deep, shift) - v) * d).toInt().coerceIn(0, 255)
                }
                px[y * width + x] = (0xFF shl 24) or (blend(backR, 16) shl 16) or (blend(backG, 8) shl 8) or blend(backB, 0)
            }
        }
        return Bitmap.createBitmap(px, width, height, Bitmap.Config.ARGB_8888).copy(Bitmap.Config.ARGB_8888, true)
    }

    private fun ch(argb: Int, shift: Int) = (argb shr shift and 0xFF).toDouble()

    private val markPath: Path by lazy { parsePath(MARK) }

    private fun drawMark(canvas: Canvas) {
        val scale = 58f / 100f
        canvas.save()
        canvas.translate(31f, 31f)
        canvas.scale(scale, scale)
        canvas.drawPath(markPath, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE })
        canvas.restore()
    }

    private val bold: Typeface by lazy {
        if (Build.VERSION.SDK_INT >= 28) Typeface.create(Typeface.DEFAULT, 800, false) else Typeface.DEFAULT_BOLD
    }

    /** Text as a shape with its baseline at 0, widened by [stretch]. */
    private fun letters(text: String, size: Float, stretch: Float): Pair<Path, RectF> {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = bold; textSize = size; textScaleX = stretch }
        val path = Path()
        paint.getTextPath(text, 0, text.length, 0f, 0f, path)
        val bounds = RectF()
        path.computeBounds(bounds, true)
        return path to bounds
    }

    private val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE }

    /** "MIX|1": one line, the parts at the left and right edges. "KANYE\nWEST": lines from the left, as big as fits. */
    private fun drawText(canvas: Canvas, text: String) {
        val left = 33f; val right = 480f - 33f; val bottom = 480f - 35f; val stretch = 1.3f
        val lines = text.split('\n')
        val widest = lines.maxOf { letters(it.replace('|', ' '), 100f, stretch).second.width() }
        val size = min(if (lines.size > 2) 78f else if (lines.size > 1) 96f else 115f, 100 * (right - left) / max(1f, widest))
        val cap = letters("H", size, stretch).second.height()
        var y = bottom
        for (line in lines.reversed()) {
            val parts = line.split('|')
            parts.forEachIndexed { i, part ->
                val (path, b) = letters(part, size, stretch)
                val x = if (i == 0) left - b.left else right - b.right
                canvas.save(); canvas.translate(x, y); canvas.drawPath(path, white); canvas.restore()
            }
            y -= cap * 1.24f
        }
    }

    /** A playlist's title as the letters on its cover: on as many lines as makes them biggest. */
    private fun coverLines(title: String, chart: Boolean): String {
        var t = title.uppercase().replace('\n', ' ')
        if (chart) t = t.replace("LIVE PERFORMANCES", "LIVE").replace("MUSIC VIDEOS", "VIDEOS").replace(" - ", " ")
        return breakLines(t, 4) { lines -> min(min(128.0, 760.0 / lines.maxOf { it.length }), 420.0 / lines.size) }
    }

    /** Breaks a title's first seven words into lines, whichever way lets the letters be biggest. */
    private fun breakLines(title: String, most: Int, sizeOf: (List<String>) -> Double): String {
        val words = title.replace("& ", "& ").split(' ').filter { it.isNotEmpty() }.take(7)
        if (words.isEmpty()) return title
        var best = words.joinToString(" ")
        var bestSize = 0.0
        for (breaks in 0 until (1 shl (words.size - 1))) {
            val lines = mutableListOf(words[0])
            for (i in 1 until words.size) {
                if ((breaks shr (i - 1) and 1) == 1) lines += words[i] else lines[lines.lastIndex] = lines.last() + " " + words[i]
            }
            if (lines.size > most) continue
            val size = sizeOf(lines)
            if (size <= bestSize + 0.5) continue
            best = lines.joinToString("\n"); bestSize = size
        }
        return best
    }

    // ---------------------------------------------------------------- genre cards

    /** What each genre looks like: words its name may contain, pictures (the first this phone has), and its hue (-1 grey). */
    private val GENRES: List<Triple<List<String>, List<String>, Double>> = listOf(
        // moods and moments
        Triple(listOf("chill", "relax"), listOf("🌊"), 180.0),
        Triple(listOf("christmas", "holiday"), listOf("🎄"), 135.0),
        Triple(listOf("commute", "travel", "road trip", "drive"), listOf("🚗"), 208.0),
        Triple(listOf("energize", "energy", "boost"), listOf("⚡"), 48.0),
        Triple(listOf("feel good", "happy"), listOf("🌞"), 24.0),
        Triple(listOf("focus", "study"), listOf("🎯"), 190.0),
        Triple(listOf("gaming", "game"), listOf("🎮"), 268.0),
        Triple(listOf("halloween"), listOf("🎃"), 30.0),
        Triple(listOf("hanukkah"), listOf("🕎"), 222.0),
        Triple(listOf("party"), listOf("🪩", "🎉"), 312.0),
        Triple(listOf("romance", "love", "valentine"), listOf("❤"), 345.0),
        Triple(listOf("sad", "rainy"), listOf("🌧"), 214.0),
        Triple(listOf("sleep", "bedtime"), listOf("🌙"), 246.0),
        Triple(listOf("workout", "fitness"), listOf("🏋", "💪"), 8.0),
        Triple(listOf("summer", "beach"), listOf("🏖"), 42.0),
        Triple(listOf("pride"), listOf("🌈"), 300.0),
        Triple(listOf("new year"), listOf("🎆"), 265.0),
        Triple(listOf("thanksgiving"), listOf("🦃"), 26.0),
        // genres
        Triple(listOf("african", "afro"), listOf("🪘", "🥁"), 32.0),
        Triple(listOf("arabic"), listOf("✴"), 162.0),
        Triple(listOf("bollywood", "indian", "desi"), listOf("🪷", "🌺"), 328.0),
        Triple(listOf("blues"), listOf("🎸"), 226.0),
        Triple(listOf("brazil", "samba"), listOf("🦜"), 112.0),
        Triple(listOf("christian", "gospel"), listOf("🕊"), 204.0),
        Triple(listOf("classical"), listOf("🎻"), 36.0),
        Triple(listOf("country", "americana"), listOf("🐎"), 20.0),
        Triple(listOf("dance", "electronic", "edm", "house"), listOf("🎛"), 286.0),
        Triple(listOf("decades", "0s"), listOf("📼"), 302.0),
        Triple(listOf("family", "kids", "children"), listOf("🧸"), 40.0),
        Triple(listOf("folk", "acoustic"), listOf("🪕", "🍂"), 84.0),
        Triple(listOf("franco", "french"), listOf("🗼"), 232.0),
        Triple(listOf("hip-hop", "hip hop", "rap"), listOf("🎤"), 14.0),
        Triple(listOf("indie", "alternative"), listOf("📻"), 172.0),
        Triple(listOf("j-pop", "japan", "anime"), listOf("🌸"), 338.0),
        Triple(listOf("k-pop", "korea"), listOf("🫰", "💜"), 290.0),
        Triple(listOf("jazz"), listOf("🎷"), 256.0),
        Triple(listOf("latin", "reggaeton", "salsa"), listOf("🪇", "💃"), 4.0),
        Triple(listOf("mando", "canto", "c-pop"), listOf("🏮"), 0.0),
        Triple(listOf("metal"), listOf("💀"), -1.0),
        Triple(listOf("r&b", "soul"), listOf("🎙"), 274.0),
        Triple(listOf("reggae", "caribbean"), listOf("🌴"), 122.0),
        Triple(listOf("rock", "punk"), listOf("🤘"), 356.0),
        Triple(listOf("songwriter", "producer"), listOf("🎹"), 196.0),
        Triple(listOf("soundtrack", "musical", "film"), listOf("🎭"), 50.0),
        Triple(listOf("pop"), listOf("🎈"), 320.0), // last: K-Pop, J-Pop... are above
        Triple(listOf("new release"), listOf("🚀"), 200.0),
        Triple(listOf("chart"), listOf("👑"), 46.0),
        Triple(listOf("podcast"), listOf("🎙"), 150.0),
    )

    private fun drawGenre(title: String): Bitmap {
        val name = title.lowercase()
        val match = GENRES.firstOrNull { g -> g.first.any { it in name } }
        // One it doesn't know: a record, in a color of its own.
        val pictures = match?.second ?: listOf("💿")
        val hue = match?.third ?: (name.fold(17) { h, c -> (h * 31 + c.code) and 0xFFFF } % 360).toDouble()
        val light = pictureLight(pictures)
        val w = CARD_COLUMNS * CARD_CELL; val h = CARD_ROWS * CARD_CELL
        val bmp = paint({ x, y -> light[y * CARD_COLUMNS + x] }, CARD_COLUMNS, CARD_ROWS, w, h, hue,
            // The dots step back behind the letters, less so under the picture on the right.
            dim = { u, v -> 1 - 0.5 * ((v - 0.5) / 0.3).coerceIn(0.0, 1.0) * (1 - 0.65 * ((u - 0.5) / 0.3).coerceIn(0.0, 1.0)) },
            shade = { u, v -> 0.6 * ((v - 0.4) / 0.6).coerceIn(0.0, 1.0) * (1 - 0.45 * ((u - 0.45) / 0.4).coerceIn(0.0, 1.0)) })
        // The desktop's card is 528 x 330.
        val canvas = Canvas(bmp)
        canvas.scale(w / 528f, h / 330f)
        val lines = breakLines(title.uppercase(), 3) { l -> min(min(60.0, 500.0 / l.maxOf { it.length }), 168.0 / l.size) }.split('\n')
        val left = 34f; val stretch = 1.3f
        val widest = lines.maxOf { letters(it, 100f, stretch).second.width() }
        val size = min(60f, 100 * (528f - 2 * left) / max(1f, widest))
        var y = 330f - 36f
        for (line in lines.reversed()) {
            val (path, b) = letters(line, size, stretch)
            canvas.save(); canvas.translate(left - b.left, y); canvas.drawPath(path, white); canvas.restore()
            y -= size * 0.9f
        }
        return bmp
    }

    /** How bright each dot of a card is: the picture's edges bright, its inside half bright, with a soft glow behind it. */
    private fun pictureLight(pictures: List<String>): DoubleArray {
        val fine = 8 // each dot is averaged from 8 x 8 pixels
        val w = CARD_COLUMNS * fine; val h = CARD_ROWS * fine
        val glyph = emoji(pictures)
        val ink = FloatArray(w * h)
        if (glyph != null) {
            val card = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(card)
            val scale = min(h * 0.82f / glyph.height, w * 0.56f / glyph.width)
            c.translate(w * 0.71f, h * 0.44f)
            c.rotate(-7f)
            c.scale(scale, scale)
            c.drawBitmap(glyph, -glyph.width / 2f, -glyph.height / 2f, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
            val px = IntArray(w * h)
            card.getPixels(px, 0, w, 0, 0, w, h)
            // Brightness inside the picture, stretched over the whole range.
            val lum = FloatArray(w * h) { i -> val p = px[i]; ((p shr 16 and 0xFF) * 0.299f + (p shr 8 and 0xFF) * 0.587f + (p and 0xFF) * 0.114f) / 255 }
            val inside = px.indices.filter { (px[it] ushr 24) > 128 }.map { lum[it] }.sorted()
            val lo = inside.getOrNull((inside.size * 0.05).toInt()) ?: 0f
            val hi = inside.getOrNull((inside.size * 0.95).toInt()) ?: 1f
            for (y in 0 until h) for (x in 0 until w) {
                val i = y * w + x
                val a = (px[i] ushr 24) / 255f
                if (a == 0f) continue
                // An edge: ink here, little ink two pixels away.
                var least = 1f
                for ((ox, oy) in EDGE_PROBES) {
                    val xx = x + ox; val yy = y + oy
                    least = min(least, if (xx in 0 until w && yy in 0 until h) (px[yy * w + xx] ushr 24) / 255f else 0f)
                }
                val edge = (a - least).coerceIn(0f, 1f)
                val l = if (hi > lo) ((lum[i] - lo) / (hi - lo)).coerceIn(0f, 1f) else 0.5f
                ink[i] = a * max(edge, 0.34f + 0.3f * l)
            }
        }
        val light = DoubleArray(CARD_COLUMNS * CARD_ROWS)
        for (y in 0 until CARD_ROWS) for (x in 0 until CARD_COLUMNS) {
            var sum = 0.0
            for (j in 0 until fine) for (i in 0 until fine) sum += ink[(y * fine + j) * w + x * fine + i]
            val dx = (x + 0.5) / CARD_COLUMNS - 0.71; val dy = ((y + 0.5) / CARD_ROWS - 0.44) * 0.62
            val glow = 0.17 * exp(-(dx * dx + dy * dy) / 0.09)
            light[y * CARD_COLUMNS + x] = (0.03 + glow + sum / (fine * fine)).coerceIn(0.0, 1.0)
        }
        return light
    }

    private val EDGE_PROBES = listOf(2 to 0, -2 to 0, 0 to 2, 0 to -2, 2 to 2, -2 to -2, 2 to -2, -2 to 2)

    /** The first of [pictures] this phone's emoji font has, cut to its own size. */
    private fun emoji(pictures: List<String>): Bitmap? {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 200f }
        val text = pictures.firstOrNull { paint.hasGlyph(it) } ?: pictures.last()
        val side = 280
        val bmp = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val fm = paint.fontMetrics
        Canvas(bmp).drawText(text, (side - paint.measureText(text)) / 2, (side - fm.ascent - fm.descent) / 2, paint)
        val px = IntArray(side * side)
        bmp.getPixels(px, 0, side, 0, 0, side, side)
        var x0 = side; var y0 = side; var x1 = -1; var y1 = -1
        for (y in 0 until side) for (x in 0 until side) if ((px[y * side + x] ushr 24) > 24) {
            x0 = min(x0, x); x1 = max(x1, x); y0 = min(y0, y); y1 = max(y1, y)
        }
        if (x1 < x0) return null
        return Bitmap.createBitmap(bmp, x0, y0, x1 - x0 + 1, y1 - y0 + 1)
    }

    // ---------------------------------------------------------------- pictures

    /** A picture boiled down to one brightness per dot (stretched to use the whole range) and its main hue. */
    class Picture {
        private var lum: DoubleArray? = null
        private var n = DOTS
        private var pattern: ((Double, Double) -> Double)? = null
        var hue: Double? = null
            private set
        val hasImage get() = lum != null

        /** Brightness at a dot; without a picture, a soft glow. */
        fun at(x: Int, y: Int): Double {
            lum?.let { return it[y * n + x] }
            pattern?.let { return it((x + 0.5) / DOTS, (y + 0.5) / DOTS).coerceIn(0.04, 1.0) }
            val u = (x + 0.5) / DOTS - 0.5; val v = (y + 0.5) / DOTS - 0.4
            return (0.85 - 1.7 * sqrt(u * u + v * v)).coerceIn(0.04, 1.0)
        }

        companion object {
            const val BARS = 6

            fun from(bmp: Bitmap, n: Int): Picture {
                val p = Picture().also { it.n = n }
                val w = bmp.width; val h = bmp.height
                val px = IntArray(w * h)
                bmp.getPixels(px, 0, w, 0, 0, w, h)
                p.hue = Look.mainColor(bmp)?.let { Look.toHsl(it).first.toDouble() }
                // A square out of it: the middle, a little above center in a tall photo (that's where faces are).
                val side = min(w, h)
                val x0 = (w - side) / 2; val y0 = (h - side) / 4
                val lum = DoubleArray(n * n)
                for (y in 0 until n) for (x in 0 until n) {
                    val ax = x0 + x * side / n; val bx = max(ax + 1, x0 + (x + 1) * side / n)
                    val ay = y0 + y * side / n; val by = max(ay + 1, y0 + (y + 1) * side / n)
                    var sum = 0.0
                    for (j in ay until by) for (i in ax until bx) {
                        val c = px[j * w + i]
                        sum += 0.114 * (c and 0xFF) + 0.587 * (c shr 8 and 0xFF) + 0.299 * (c shr 16 and 0xFF)
                    }
                    lum[y * n + x] = sum / ((bx - ax) * (by - ay)) / 255
                }
                if (stretch(lum)) p.lum = lum // else one flat color: nothing to draw
                return p
            }

            private fun stretch(lum: DoubleArray): Boolean {
                val sorted = lum.sorted()
                val lo = sorted[(sorted.size * 0.03).toInt()]; val hi = sorted[(sorted.size * 0.97).toInt()]
                if (hi - lo < 0.05) return false
                for (i in lum.indices) lum[i] = ((lum[i] - lo) / (hi - lo)).coerceIn(0.0, 1.0)
                return true
            }

            /** Something abstract, the same every time for the same seed. */
            fun pattern(kind: Int, seed: ByteArray): Picture {
                fun s(i: Int) = (seed[i % seed.size].toInt() and 0xFF) / 255.0
                val cx = 0.25 + 0.5 * s(4); val cy = 0.18 + 0.3 * s(5); val turn = s(6) * 2 * PI
                fun away(x: Double, y: Double) = sqrt((x - cx) * (x - cx) + (y - cy) * (y - cy))
                return Picture().also {
                    it.pattern = when (kind) {
                        // rings spreading from a point
                        0 -> { x, y -> (0.5 + 0.5 * sin(away(x, y) * (20 + 14 * s(7)) - turn)) * (1.05 - 0.6 * away(x, y)) }
                        // rolling waves
                        1 -> { x, y -> 0.5 + 0.5 * sin(y * (13 + 8 * s(7)) + sin(x * (4 + 4 * s(8)) + turn) * 1.7) }
                        // a sun behind bands that get wider on the way down
                        2 -> { x, y ->
                            if (away(x, y) < 0.24 + 0.08 * s(7)) { if (y > cy && sin(y * y * 150) > 0.35) 0.16 else 1 - 0.55 * (y - cy + 0.3) }
                            else 0.22 - 0.2 * y
                        }
                        // a spiral
                        3 -> { x, y -> 0.5 + 0.5 * sin(atan2(y - cy, x - cx) * (2 + (seed[7].toInt() and 0xFF) % 3) + away(x, y) * 15 + turn) }
                        // drops melting into each other
                        4 -> { x, y ->
                            var sum = 0.0
                            for (i in 0 until 5) {
                                val dx = x - s(8 + 2 * i); val dy = y - 0.8 * s(9 + 2 * i)
                                sum += 0.013 / (dx * dx + dy * dy + 0.004)
                            }
                            if (sum < 0.55) sum * 0.35 else 0.35 + 0.4 * min(1.6, sum)
                        }
                        // hills under a moon
                        5 -> { x, y ->
                            if (away(x, y) < 0.13) 1.0
                            else (0 until 3).firstOrNull { i -> y <= 0.42 + 0.14 * i + 0.09 * sin(x * (5 + 3 * s(7 + i)) + 6 * s(10 + i)) }
                                ?.let { i -> if (i == 0) 0.10 else 0.30 + 0.2 * i } ?: 0.9
                        }
                        // a chart: bars
                        else -> { x, y ->
                            val bar = (x * 7).toInt()
                            val tall = 0.25 + 0.09 * bar + 0.2 * s(8 + bar)
                            if (x * 7 - bar > 0.78) 0.06 else if (1 - y < tall + 0.15) 0.55 + 0.45 * (1 - y) else 0.10
                        }
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- the Yesify mark

    /** The Yesify mark, traced from the logo (100 wide), as on desktop. */
    private const val MARK = "M2.35,4.31 L1.52,5.51 0.71,7.24 0.21,8.96 0,10.54 0,26.43 0.17,28.57 0.65,30.97 1.22,32.88 2.03,34.91 2.83,36.45 3.94,38.21 5.31,39.93 6.37,41.06 8.17,42.62 9.94,43.84 11.92,44.99 13.72,45.75 15.15,46.23 16.65,46.62 19.54,47.02 60.03,47.06 61.38,47.32 61.94,47.55 62.54,47.93 63.03,48.37 63.75,49.46 63.99,50.17 64.12,50.99 64.12,55.98 63.99,56.88 63.72,57.74 63.14,58.79 62.35,59.63 61.34,60.3 59.92,60.76 59.13,60.85 16.01,60.85 14.59,61.03 13.31,61.31 12.04,61.78 10.8,62.38 9.34,63.37 8.51,64.08 7.74,64.9 6.9,65.99 6.31,67 5.65,68.47 5.33,69.52 5.1,70.79 4.99,71.8 4.99,74.73 5.16,76.19 5.47,77.47 5.93,78.7 6.82,80.24 7.65,81.25 8.59,82.13 10.16,83.16 11.62,83.76 13.24,84.11 15.34,84.21 86.43,84.18 88.08,84 89.43,83.69 90.96,83.14 92.13,82.59 92.99,82.09 94.41,81.08 95.54,80.05 96.64,78.82 97.77,77.2 98.38,76.08 99.11,74.39 99.54,72.93 99.79,71.69 100,69.44 100,11.06 99.86,9.56 99.58,8.17 99.19,7.01 98.68,5.92 97.46,4.09 96.7,3.26 95.58,2.31 94.34,1.48 92.88,0.78 91.23,0.28 89.46,0.04 69.67,0.04 68.58,0.17 67.6,0.41 66.48,0.83 65.69,1.26 64.45,2.17 63.25,3.49 62.34,5.14 61.81,7.01 61.68,8.36 61.68,22.12 61.44,23.58 61.14,24.52 60.57,25.68 59.83,26.73 59.32,27.3 58.34,28.11 57.26,28.75 56.36,29.15 55.23,29.45 54.22,29.58 45.82,29.58 44.21,29.35 42.86,28.86 41.58,28.11 40.61,27.3 39.75,26.28 39.19,25.38 38.76,24.45 38.42,23.21 38.28,22.2 38.28,8.21 38.01,6.3 37.56,4.95 37.07,4.01 36.46,3.15 35.17,1.85 33.67,0.91 31.95,0.27 29.88,0 11.55,0 10.01,0.07 7.95,0.49 6.67,0.96 5.85,1.36 4.16,2.46 3.07,3.45 Z"

    /** Straight lines only: "M x,y L x,y x,y ... Z". */
    fun parsePath(d: String): Path {
        val path = Path()
        var first = true
        for (token in d.split(' ', 'M', 'L').filter { it.isNotBlank() }) {
            if (token == "Z") { path.close(); continue }
            val (x, y) = token.split(',').map { it.toFloat() }
            if (first) { path.moveTo(x, y); first = false } else path.lineTo(x, y)
        }
        return path
    }
}
