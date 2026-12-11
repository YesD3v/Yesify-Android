// SPDX-FileCopyrightText: 2026 YesD3v
// SPDX-License-Identifier: GPL-3.0-only

package com.yesd3v.yesify.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Synced lyrics matched to the length of the audio being played (a radio edit or a video with an intro
 * has different timing), as on desktop (`Services/LyricsService.cs`):
 *  1. NetEase Cloud Music's public lyrics, which time every word ("yrc");
 *  2. LRCLIB (lrclib.net), timed per line (word timing is then estimated);
 *  3. unsynced lyrics as a last resort.
 */
class Lyrics(private val http: OkHttpClient = client) {

    companion object {
        private const val LENGTH_TOLERANCE_MS = 3000L
        private val client = OkHttpClient.Builder().callTimeout(15, TimeUnit.SECONDS).build()
        private const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) Yesify/1.0"
    }

    suspend fun get(track: Track, audioDurationMs: Long): List<LyricLine> = coroutineScope {
        val duration = if (audioDurationMs > 0) audioDurationMs else track.durationMs
        val netEase = async { quietly(Triple<List<LyricLine>?, List<LyricLine>?, Long>(null, null, Long.MAX_VALUE)) { netEase(track, duration) } }
        val lrclib = async { quietly(emptyList()) { lrclib(track, duration) } }
        val (words, lines, diff) = netEase.await()
        val lr = lrclib.await()
        when {
            // Word timing is unforgiving: only when NetEase's version is the same length as our audio.
            !words.isNullOrEmpty() && diff <= 1000 -> clean(words)
            lr.any { it.timeMs != null } -> clean(lr)
            !lines.isNullOrEmpty() -> clean(lines)
            else -> clean(lr)
        }
    }

    private suspend fun <T> quietly(fallback: T, work: suspend () -> T): T =
        try { work() } catch (e: CancellationException) { throw e } catch (_: Exception) { fallback }

    private suspend fun fetch(req: Request): String? = withContext(Dispatchers.IO) {
        http.newCall(req).execute().use { r -> if (r.isSuccessful) r.body.string() else if (r.code == 404) null else error("HTTP ${r.code}") }
    }

    // ---------------------------------------------------------------- tidying up

    // Lyric sites leave their own notes in the text; none of it is sung, so none of it is shown.
    private val tagLine = Regex("""^\s*[\[<{【].*[\]>}】]\s*$""")
    private val labelLine = Regex("""^\s*\(?\s*(intro|outro|verse|chorus|pre-?chorus|post-?chorus|hook|bridge|refrain|interlude|skit|break|instrumental|samples?|spoken|producers?|writers?|composers?|lyricists?|produced by|written by|composed by|lyrics by|music by)\b[^:：]{0,40}[:：].*$""", RegexOption.IGNORE_CASE)
    private val sectionLine = Regex("""^\s*([(（].*[)）]\s*)?(intro|outro|verse|chorus|pre-?chorus|post-?chorus|hook|bridge|refrain|interlude)\s*\d*\s*([(（].*[)）])?\s*$""", RegexOption.IGNORE_CASE)
    private val inlineTag = Regex("""\s*[\[【][^\]】]*[\]】]""")
    private val speakerPrefix = Regex("""^\s*[A-Z]{1,2}(/[A-Z]{1,2})*[:：]\s*(?=\S)""")
    private val creditLine = Regex("""^\s*(作词|作曲|编曲|制作人|制作|混音|母带|和声|吉他|贝斯|鼓|弦乐|录音|监制|出品|Lyricist|Composer|Producer|Arranger|Written by|Lyrics by|Music by)\s*[:：]""", RegexOption.IGNORE_CASE)
    private val parens = Regex("""\s*[(（]([^)）]*)[)）]""")

    private fun decode(s: String): String = if ('&' !in s) s else s
        .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'")
        .replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ")

    private fun clean(lines: List<LyricLine>): List<LyricLine> {
        val out = mutableListOf<LyricLine>()
        for (line in lines) {
            if (line.isBreak) { out += line; continue }
            val text = decode(line.text)
            if (tagLine.matches(text) || labelLine.matches(text) || sectionLine.matches(text) || creditLine.containsMatchIn(text)) continue
            var tidy = inlineTag.replace(speakerPrefix.replace(text, ""), "").replace("()", "").replace(Regex("""\s{2,}"""), " ").trim()
            if (tidy.isEmpty() && text.isNotBlank()) continue

            // Words sung in parentheses are a second voice: shown smaller, under the line.
            var background = ""
            var words = line.words
            val inParens = parens.findAll(tidy).map { it.groupValues[1].trim() }.filter { it.isNotEmpty() }.toList()
            if (inParens.isNotEmpty()) {
                val main = parens.replace(tidy, "").trim()
                if (main.isNotEmpty()) {
                    background = inParens.joinToString(" ")
                    tidy = main
                    words = splitMainWords(words)
                }
            }
            out += line.copy(text = tidy, words = words.ifEmpty { spread(tidy, line.timeMs, line.endMs) }, background = background)
        }
        // Removing headers can leave blank lines at the ends or in pairs.
        return out.filterIndexed { i, l ->
            val blank = !l.isBreak && l.timeMs == null && l.text.isEmpty()
            !(blank && (i == 0 || i == out.lastIndex || out[i - 1].let { p -> p.timeMs == null && p.text.isEmpty() }))
        }
    }

    /** The words outside parentheses, keeping their timing. */
    private fun splitMainWords(words: List<LyricWord>): List<LyricWord> {
        var depth = 0
        val main = mutableListOf<LyricWord>()
        for (w in words) {
            val opens = w.text.count { it == '(' || it == '（' }
            val closes = w.text.count { it == ')' || it == '）' }
            val inside = depth > 0 || opens > 0
            depth = max(0, depth + opens - closes)
            if (!inside) main += w
        }
        return main
    }

    // ---------------------------------------------------------------- LRCLIB

    private suspend fun lrclib(track: Track, duration: Long): List<LyricLine> {
        val url = "https://lrclib.net/api/get".toHttpUrl().newBuilder()
            .addQueryParameter("track_name", track.title)
            .addQueryParameter("artist_name", track.primaryArtist)
            .apply { if (track.album.isNotEmpty()) addQueryParameter("album_name", track.album) }
            .apply { if (duration > 0) addQueryParameter("duration", ((duration + 500) / 1000).toString()) }
            .build()
        var hit = fetch(Request.Builder().url(url).header("User-Agent", UA).build())?.let { JSONObject(it) }

        fun has(o: JSONObject?, k: String) = o != null && !o.isNull(k) && o.optString(k).isNotEmpty()
        // Exact lookup failed: search, but only accept versions as long as the audio (else they'd drift).
        if (!has(hit, "syncedLyrics") && !has(hit, "plainLyrics")) {
            val search = "https://lrclib.net/api/search".toHttpUrl().newBuilder()
                .addQueryParameter("q", "${track.primaryArtist} ${cleanTitle(track.title)}").build()
            val results = fetch(Request.Builder().url(search).header("User-Agent", UA).build())?.let { JSONArray(it) }?.objects() ?: emptyList()
            fun fits(r: JSONObject) = duration <= 0 || abs(r.optDouble("duration", -1e9) * 1000 - duration) <= LENGTH_TOLERANCE_MS
            hit = results.firstOrNull { has(it, "syncedLyrics") && fits(it) }
                ?: results.firstOrNull { has(it, "plainLyrics") }?.let { JSONObject().put("plainLyrics", it.optString("plainLyrics")) }
        }
        if (hit == null) return emptyList()
        if (has(hit, "syncedLyrics")) return parseLrc(hit.optString("syncedLyrics"))
        if (has(hit, "plainLyrics")) return hit.optString("plainLyrics").split('\n').map { LyricLine(null, it.trimEnd('\r')) }
        return emptyList()
    }

    // ---------------------------------------------------------------- NetEase (word-timed)

    private suspend fun netEase(track: Track, duration: Long): Triple<List<LyricLine>?, List<LyricLine>?, Long> {
        val title = cleanTitle(track.title)
        val body = FormBody.Builder()
            .add("s", "${track.primaryArtist} $title").add("type", "1").add("limit", "10").add("offset", "0").build()
        val json = fetch(Request.Builder().url("https://music.163.com/api/cloudsearch/pc").post(body)
            .header("Referer", "https://music.163.com").header("User-Agent", UA).build())?.let { JSONObject(it) }
        val songs = json?.o("result")?.a("songs")?.objects() ?: return Triple(null, null, Long.MAX_VALUE)

        // Same title, same artist, and (crucially) the same length as the audio we're playing.
        val want = normalize(title)
        val artists = track.artist.split(',', '&').map { normalize(it) }.filter { it.isNotEmpty() }
        val match = songs.map { s ->
            Triple(s, normalize(cleanTitle(s.optString("name"))), s.optLong("dt"))
        }.filter { (s, name, _) ->
            val ar = s.a("ar")?.objects()?.map { normalize(it.optString("name")) } ?: emptyList()
            name == want && ar.any { a -> artists.any { w -> a.contains(w) || w.contains(a) } }
        }.filter { (_, _, ms) -> duration <= 0 || abs(ms - duration) <= LENGTH_TOLERANCE_MS }
            .minByOrNull { (_, _, ms) -> abs(ms - duration) } ?: return Triple(null, null, Long.MAX_VALUE)

        val id = match.first.optLong("id")
        val lyric = fetch(Request.Builder()
            .url("https://music.163.com/api/song/lyric/v1?id=$id&cp=false&tv=0&lv=0&rv=0&kv=0&yv=0&ytv=0&yrv=0")
            .header("Referer", "https://music.163.com").header("User-Agent", UA).build())?.let { JSONObject(it) }
        val lrc = lyric?.o("lrc")?.s("lyric")
        val words = lyric?.o("yrc")?.s("lyric")?.let { parseYrc(it, lrc) }
        val lines = lrc?.let { parseLrc(it) }
        val diff = if (duration > 0) abs(match.third - duration) else 0
        return Triple(words, lines, diff)
    }

    private val yrcLine = Regex("""^\[(\d+),(\d+)\](.*)$""")
    private val yrcWord = Regex("""\((\d+),(\d+),-?\d+\)""")

    private fun parseYrc(yrc: String, lrc: String?): List<LyricLine> {
        val reference = lrc?.let { parseLrc(it) }?.filter { it.timeMs != null && !it.isBreak } ?: emptyList()
        data class Timed(val start: Long, val end: Long, val text: String, val words: List<LyricWord>)
        val timed = mutableListOf<Timed>()
        for (raw in yrc.split('\n')) {
            val m = yrcLine.matchEntire(raw.trim()) ?: continue
            val start = m.groupValues[1].toLong()
            val end = start + m.groupValues[2].toLong()
            val body = m.groupValues[3]
            val stamps = yrcWord.findAll(body).toList()
            var words = stamps.mapIndexedNotNull { i, s ->
                val from = s.range.last + 1
                val to = if (i + 1 < stamps.size) stamps[i + 1].range.first else body.length
                val t = body.substring(from, to)
                if (t.isEmpty()) null else s.groupValues[1].toLong().let { ws -> LyricWord(t, ws, ws + s.groupValues[2].toLong()) }
            }
            reference.firstOrNull { abs(it.timeMs!! - start) < 1500 }?.let { words = restoreSpaces(words, it.text) }
            words = closeHeldPunctuation(words)
            val text = words.joinToString("") { it.text }.trim()
            if (text.isEmpty() || creditLine.containsMatchIn(text)) continue
            timed += Timed(start, end, text, words)
        }
        timed.sortBy { it.start }
        val lines = mutableListOf<LyricLine>()
        if (timed.isNotEmpty() && timed[0].start > 4000) lines += LyricLine(0, "", timed[0].start, isBreak = true)
        timed.forEachIndexed { i, t ->
            lines += LyricLine(t.start, t.text, t.end, t.words, wordTimed = true)
            if (i + 1 < timed.size && timed[i + 1].start - t.end > 5000) lines += LyricLine(t.end + 500, "", timed[i + 1].start, isBreak = true)
        }
        return lines
    }

    /** Punctuation isn't sung: a comma held for seconds would keep the light waiting on it. */
    private fun closeHeldPunctuation(words: List<LyricWord>): List<LyricWord> {
        var shift = 0L
        return words.map { w ->
            var moved = if (shift > 0) w.copy(startMs = w.startMs - shift, endMs = w.endMs - shift) else w
            val held = moved.endMs - moved.startMs
            if (moved.text.none { it.isLetterOrDigit() } && held > 300) { shift += held; moved = moved.copy(endMs = moved.startMs) }
            moved
        }
    }

    /** The word data sometimes glues words together: take the spacing from the line-timed text. */
    private fun restoreSpaces(words: List<LyricWord>, text: String): List<LyricWord> {
        val result = mutableListOf<LyricWord>()
        var p = 0
        for (w in words) {
            val core = w.text.trim()
            while (p < text.length && text[p].isWhitespace()) p++
            if (!text.regionMatches(p, core, 0, core.length, ignoreCase = true)) return words
            p += core.length
            result += w.copy(text = if (p < text.length && text[p].isWhitespace()) "$core " else core)
        }
        return result
    }

    private fun cleanTitle(title: String): String {
        var t = title
        t.indexOf(" - ").takeIf { it > 0 }?.let { t = t.substring(0, it) }
        t.indexOfFirst { it == '(' || it == '[' }.takeIf { it > 0 }?.let { t = t.substring(0, it) }
        return t.trim()
    }

    private fun normalize(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    // ---------------------------------------------------------------- LRC

    private val lrcLine = Regex("""^\[(\d+):(\d+(?:\.\d+)?)\](.*)$""")
    private val wordStamp = Regex("""<(\d+):(\d+(?:\.\d+)?)>""")

    private fun stamp(min: String, sec: String): Long = min.toLong() * 60_000 + (sec.toDouble() * 1000).toLong()

    private fun parseLrc(lrc: String): List<LyricLine> {
        data class Raw(val time: Long, val text: String, val stamped: List<Pair<Long, String>>?)
        val raw = mutableListOf<Raw>()
        for (line in lrc.split('\n')) {
            val m = lrcLine.matchEntire(line.trim()) ?: continue
            val time = stamp(m.groupValues[1], m.groupValues[2])
            var body = m.groupValues[3]
            val stamps = wordStamp.findAll(body).toList()
            var stamped: List<Pair<Long, String>>? = null
            if (stamps.isNotEmpty()) {
                stamped = stamps.mapIndexedNotNull { i, s ->
                    val from = s.range.last + 1
                    val to = if (i + 1 < stamps.size) stamps[i + 1].range.first else body.length
                    val word = body.substring(from, to)
                    if (word.isBlank()) null else stamp(s.groupValues[1], s.groupValues[2]) to word
                }
                body = wordStamp.replace(body, "")
            }
            raw += Raw(time, body.trim(), stamped)
        }
        raw.sortBy { it.time }
        val lines = mutableListOf<LyricLine>()
        if (raw.isNotEmpty() && raw[0].time > 4000) lines += LyricLine(0, "", raw[0].time, isBreak = true)
        raw.forEachIndexed { i, r ->
            val next = raw.getOrNull(i + 1)?.time ?: (r.time + 6000)
            // Empty lines and lines that are only music symbols mark instrumental breaks.
            if (r.text.all { it.isWhitespace() || it in "♪♫♬♩🎵🎶" }) {
                lines += LyricLine(r.time, "", next, isBreak = true)
            } else {
                val words = r.stamped?.mapIndexed { j, (s, w) ->
                    LyricWord(w.trimStart() + if (w.endsWith(' ')) "" else " ", s, r.stamped.getOrNull(j + 1)?.first ?: next)
                } ?: spread(r.text, r.time, next)
                lines += LyricLine(r.time, r.text, next, words, wordTimed = r.stamped != null)
            }
        }
        return lines
    }

    /**
     * Without per-word timing, estimate it: a line is sung over roughly its length (~75 ms per character),
     * never past the next line, and each word gets a share proportional to its length.
     */
    private fun spread(text: String, start: Long?, next: Long?): List<LyricWord> {
        if (start == null) return emptyList()
        val end = next ?: (start + 6000)
        val parts = text.split(' ').filter { it.isNotEmpty() }
        val chars = parts.sumOf { it.length + 1 }.coerceAtLeast(1)
        val gap = (end - start) / 1000.0
        val sung = min(gap * 0.95, max(1.2, chars * 0.075 + 0.4))
        var t: Long = start
        return parts.map { p ->
            val d = (sung * (p.length + 1) / chars * 1000).toLong()
            LyricWord("$p ", t, t + d).also { t += d }
        }
    }
}
