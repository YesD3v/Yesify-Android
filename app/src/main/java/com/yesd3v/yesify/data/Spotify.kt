// SPDX-FileCopyrightText: 2026 YesD3v
// SPDX-License-Identifier: GPL-3.0-only

package com.yesd3v.yesify.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.math.BigInteger
import java.net.URLDecoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.min

/** A song as Spotify lists it, before it's matched to YouTube Music. */
data class SpotifyTrack(
    val id: String?,
    val title: String,
    val artist: String,
    val album: String = "",
    val durationMs: Long = 0,
    val imageUrl: String? = null,
    val explicit: Boolean? = null,
)

data class SpotifyCollection(
    val kind: String,
    val id: String,
    val name: String,
    val owner: String,
    val imageUrl: String?,
    val tracks: List<SpotifyTrack>,
)

/**
 * Reads public Spotify playlists, albums and songs without an account, then finds each song on
 * YouTube Music (ported from the desktop's SpotifyEmbedService and its matcher):
 * - The embed page (open.spotify.com/embed/...) lists the first 100 songs right away.
 * - The anonymous token that page hands every visitor reads the rest from Spotify's player backend.
 *   That backend is undocumented, so it's best effort: if it fails, the first 100 songs are kept.
 */
class Spotify(dir: File, private val music: YouTubeMusic) {
    private val http = OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS).build()
    private val matchFile = File(dir, "spotify-matches.json")
    private val matches = ConcurrentHashMap<String, Track>()
    private val tokenLock = Mutex()
    private var token: String? = null
    private var tokenExpiresAt = 0L

    init {
        runCatching {
            val o = JSONObject(matchFile.readText())
            o.keys().forEach { k -> matches[k] = Track.fromJson(o.getJSONObject(k)) }
        }
    }

    companion object {
        const val PLAYLIST_CAP = 100
        private const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) Yesify/1.0"
        private const val BASE62 = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ"
        private val NEXT_DATA = Regex("""<script id="__NEXT_DATA__" type="application/json">(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)
        private val UNWANTED = listOf("live", "cover", "karaoke", "remix", "sped up", "slowed", "nightcore", "8d", "instrumental",
            "reaction", "acoustic", "1 hour", "loop", "clean", "radio edit", "censored", "edited version")

        /** (kind, id) from an open.spotify.com link or a spotify: URI, else null. */
        fun parseLink(text: String): Pair<String, String>? {
            val t = text.trim()
            if (t.startsWith("spotify:", ignoreCase = true)) {
                val p = t.split(':')
                return if (p.size >= 3) p[1].lowercase() to p[2] else null
            }
            val m = Regex("""https?://[^/\s]*spotify\.com/(\S+)""", RegexOption.IGNORE_CASE).find(t) ?: return null
            val segs = m.groupValues[1].substringBefore('?').split('/')
                .filter { it.isNotEmpty() && !it.startsWith("intl-", ignoreCase = true) && it != "embed" }
            return if (segs.size >= 2) segs[0].lowercase() to segs[1] else null
        }

        private fun cleanTitle(title: String): String {
            var t = title
            t.indexOf(" - ").takeIf { it > 0 }?.let { t = t.substring(0, it) }
            t.indexOfAny(charArrayOf('(', '[')).takeIf { it > 0 }?.let { t = t.substring(0, it) }
            return t.trim()
        }

        private fun squash(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

        private fun toHexGid(base62: String): String {
            var n = BigInteger.ZERO
            for (ch in base62) n = n.multiply(BigInteger.valueOf(62)).add(BigInteger.valueOf(BASE62.indexOf(ch).toLong()))
            return n.toString(16).padStart(32, '0').takeLast(32)
        }
    }

    // ================================================================ reading Spotify

    private suspend fun get(url: String, bearer: String? = null): okhttp3.Response = withContext(Dispatchers.IO) {
        http.newCall(Request.Builder().url(url).header("User-Agent", UA)
            .apply { if (bearer != null) header("Authorization", "Bearer $bearer").header("Accept", "application/json") }
            .build()).execute()
    }

    suspend fun collection(kind: String, id: String): SpotifyCollection {
        val html = get("https://open.spotify.com/embed/$kind/$id").use { r ->
            if (!r.isSuccessful) error("Spotify said ${r.code}. Is that $kind public?")
            r.body.string()
        }
        val state = NEXT_DATA.find(html)?.groupValues?.get(1)?.let {
            JSONObject(it).optJSONObject("props")?.optJSONObject("pageProps")?.optJSONObject("state")
        }
        state?.optJSONObject("settings")?.optJSONObject("session")?.let { s ->
            s.optString("accessToken").ifEmpty { null }?.let { t ->
                token = t
                tokenExpiresAt = s.optLong("accessTokenExpirationTimestampMs").takeIf { it > 0 }?.minus(120_000)
                    ?: (System.currentTimeMillis() + 30 * 60_000)
            }
        }
        val entity = state?.optJSONObject("data")?.optJSONObject("entity") ?: error("Couldn't read that Spotify $kind. Is it public?")
        val name = entity.optString("name").ifEmpty { entity.optString("title").ifEmpty { "Spotify" } }
        val image = pickImage(entity)

        if (kind == "track") {
            val artists = entity.optJSONArray("artists")?.objects()?.map { it.optString("name") }?.filter { it.isNotEmpty() }.orEmpty()
            val t = SpotifyTrack(id, name, artists.joinToString(", "), durationMs = entity.optLong("duration"), imageUrl = image,
                explicit = if (entity.has("isExplicit")) entity.optBoolean("isExplicit") else null)
            return SpotifyCollection(kind, id, name, t.artist, image, listOf(t))
        }
        val isAlbum = kind == "album"
        val tracks = entity.optJSONArray("trackList")?.objects().orEmpty()
            .filter { it.optString("entityType").let { e -> e.isEmpty() || e == "track" } }
            .map {
                SpotifyTrack(
                    id = it.optString("uri").substringAfterLast(':').ifEmpty { null },
                    title = it.optString("title").ifEmpty { "Unknown" },
                    artist = it.optString("subtitle"),
                    album = if (isAlbum) name else "",
                    durationMs = it.optLong("duration"),
                    // Playlist embeds don't include each song's artwork.
                    imageUrl = if (isAlbum) image else null,
                    explicit = if (it.has("isExplicit")) it.optBoolean("isExplicit") else null,
                )
            }
        var all = tracks
        // A long playlist: the embed stops at 100, the backend has the rest.
        if (!isAlbum && tracks.size >= PLAYLIST_CAP - 5) {
            all = try { tracks + rest(id, tracks) } catch (e: CancellationException) { throw e } catch (_: Exception) { tracks }
        }
        return SpotifyCollection(kind, id, name, entity.optString("subtitle"), image, all)
    }

    private fun pickImage(entity: JSONObject): String? {
        val candidates = (entity.optJSONObject("coverArt")?.optJSONArray("sources")?.objects().orEmpty() +
            entity.optJSONObject("visualIdentity")?.optJSONArray("image")?.objects().orEmpty())
            .filter { it.optString("url").isNotEmpty() }
        if (candidates.isEmpty()) return null
        fun width(o: JSONObject) = o.optInt("maxWidth").takeIf { it > 0 } ?: o.optInt("width")
        return (candidates.filter { width(it) in 200..700 }.minByOrNull(::width) ?: candidates[0]).optString("url")
    }

    private suspend fun token(playlistId: String): String = tokenLock.withLock {
        if (token == null || System.currentTimeMillis() >= tokenExpiresAt) runCatching { collection("playlist", playlistId) }
        token ?: error("Spotify didn't hand out a token")
    }

    private suspend fun backend(url: String, playlistId: String): JSONObject {
        var attempt = 0
        while (true) {
            val (code, body, retry) = get(url, token(playlistId)).use { r -> Triple(r.code, r.body.string(), r.header("Retry-After")?.toLongOrNull()) }
            when {
                code == 429 && attempt < 4 -> delay((retry ?: (2L shl attempt)) * 1000)
                code == 401 && attempt == 0 -> token = null
                code !in 200..299 -> error("Spotify backend said $code")
                else -> return JSONObject(body)
            }
            attempt++
        }
    }

    /** The songs after the first 100: every item's URI, then each song's details. */
    private suspend fun rest(playlistId: String, have: List<SpotifyTrack>): List<SpotifyTrack> {
        val uris = mutableListOf<String>()
        while (true) {
            val json = backend("https://spclient.wg.spotify.com/playlist/v2/playlist/$playlistId?from=${uris.size}&length=500", playlistId)
            val contents = json.optJSONObject("contents")
            val items = contents?.optJSONArray("items")?.objects().orEmpty()
            uris += items.map { it.optString("uri") }.filter { it.isNotEmpty() }
            if (items.isEmpty() || contents?.optBoolean("truncated") != true || uris.size >= json.optInt("length")) break
        }
        val known = have.mapNotNull { it.id }.toSet()
        val missing = uris.filter { !it.startsWith("spotify:episode:") }
            .filter { !(it.startsWith("spotify:track:") && it.removePrefix("spotify:track:") in known) }
        val gate = Semaphore(8)
        return coroutineScope {
            missing.map { uri -> async { gate.withPermit { trackDetails(uri, playlistId) } } }.awaitAll().filterNotNull()
        }
    }

    private suspend fun trackDetails(uri: String, playlistId: String): SpotifyTrack? {
        if (uri.startsWith("spotify:local:")) return localFile(uri)
        if (!uri.startsWith("spotify:track:")) return null
        val id = uri.removePrefix("spotify:track:")
        return try {
            val j = backend("https://spclient.wg.spotify.com/metadata/4/track/${toHexGid(id)}?market=from_token", playlistId)
            val images = j.optJSONObject("album")?.optJSONObject("cover_group")?.optJSONArray("image")?.objects().orEmpty()
            val cover = images.firstOrNull { it.optString("size") == "DEFAULT" } ?: images.firstOrNull()
            SpotifyTrack(
                id, j.optString("name").ifEmpty { "Unknown" },
                j.optJSONArray("artist")?.objects()?.map { it.optString("name") }?.filter { it.isNotEmpty() }.orEmpty().joinToString(", "),
                j.optJSONObject("album")?.optString("name").orEmpty(), j.optLong("duration"),
                cover?.optString("file_id")?.ifEmpty { null }?.let { "https://i.scdn.co/image/$it" }, j.optBoolean("explicit"),
            )
        } catch (e: CancellationException) { throw e } catch (_: Exception) { null } // one bad song shouldn't sink the playlist
    }

    /** spotify:local:Artist:Album:Title:Seconds, URL-encoded with + for spaces. */
    private fun localFile(uri: String): SpotifyTrack? {
        val p = uri.split(':')
        if (p.size < 6) return null
        fun d(s: String): String {
            var t = runCatching { URLDecoder.decode(s, "UTF-8") }.getOrDefault(s).trim()
            while (t.endsWith(')') && t.count { it == ')' } > t.count { it == '(' }) t = t.dropLast(1).trimEnd()
            while (t.startsWith('(') && t.count { it == '(' } > t.count { it == ')' }) t = t.drop(1).trimStart()
            return t
        }
        val title = d(p[4]).ifEmpty { return null }
        return SpotifyTrack(null, title, d(p[2]), d(p[3]), (p[5].toLongOrNull() ?: 0) * 1000)
    }

    // ================================================================ matching on YouTube Music

    private fun key(t: SpotifyTrack) = t.id ?: "${t.artist}|${t.title}".lowercase()

    /**
     * Finds each song on YouTube Music (6 at a time), calling [progress] with how many are done.
     * Songs that can't be found are left out. Matches are remembered, so importing again is instant.
     */
    suspend fun match(tracks: List<SpotifyTrack>, progress: (Int) -> Unit): List<Track> {
        val gate = Semaphore(6)
        var done = 0
        val lock = Any()
        val result = coroutineScope {
            tracks.map { t ->
                async {
                    val m = gate.withPermit { runCatching { matchOne(t) }.getOrNull() }
                    synchronized(lock) { done++; progress(done) }
                    m
                }
            }.awaitAll().filterNotNull()
        }
        withContext(Dispatchers.IO) {
            runCatching { matchFile.writeText(JSONObject().apply { matches.forEach { (k, v) -> put(k, v.toJson()) } }.toString()) }
        }
        return result
    }

    private suspend fun matchOne(t: SpotifyTrack): Track? {
        if (t.title.isBlank()) return null // removed from Spotify
        matches[key(t)]?.let { return it }
        val title = cleanTitle(t.title)
        // Each credited artist with the title, then all of them: the first artist may be something search
        // can't use. Stop as soon as a result is the same song by the same artist.
        val artists = t.artist.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        val queries = artists.map { "$it $title" }.toMutableList()
        if (artists.size > 1) queries += "${artists.joinToString(" ")} $title"
        if (queries.isEmpty()) queries += title
        val scored = mutableListOf<Pair<Track, Double>>()
        val seen = HashSet<String>()
        for (q in queries) {
            val found = runCatching { music.searchSongs(q) }.getOrDefault(emptyList()).take(10)
            found.forEachIndexed { i, c -> if (seen.add(c.videoId)) scored += c to score(c, i, t, title) }
            if (scored.any { sameSong(it.first, t, title) }) break
        }
        val best = scored.filter { if (title.isNotEmpty()) sameSong(it.first, t, title) else artistMatches(it.first, t) }
            .maxByOrNull { it.second }?.first ?: return null
        // Keep Spotify's album art when YouTube Music has none.
        val track = if (best.imageUrl == null) best.copy(imageUrl = t.imageUrl) else best
        matches[key(t)] = track
        return track
    }

    private fun artistMatches(c: Track, t: SpotifyTrack): Boolean {
        fun sq(s: String) = s.lowercase().filter { !it.isWhitespace() }
        val hay = sq(c.artist + " " + c.title)
        return t.artist.split(',').map(::sq).any { it.isNotEmpty() && hay.contains(it) }
    }

    private fun sameSong(c: Track, t: SpotifyTrack, cleanTitle: String): Boolean {
        val want = squash(cleanTitle)
        val titleOk = if (want.isEmpty()) c.title.contains(cleanTitle, ignoreCase = true) else squash(Companion.cleanTitle(c.title)) == want
        return titleOk && artistMatches(c, t)
    }

    private fun score(c: Track, rank: Int, t: SpotifyTrack, cleanTitle: String): Double {
        val title = c.title.lowercase()
        val original = t.title.lowercase()
        var s = -rank * 2.0
        if (squash(Companion.cleanTitle(c.title)) == squash(cleanTitle)) s += 30
        s += if (artistMatches(c, t)) 20 else -60
        for (w in UNWANTED) if (title.contains(w) && !original.contains(w)) s -= 25
        // Clean versions mute the swearing: only pick one when Spotify's is clean too.
        s += when (t.explicit) {
            true -> if (c.explicit) 40 else -40
            false -> if (c.explicit) -10 else 0
            null -> if (c.explicit) 10 else 0
        }
        if (c.durationMs > 0 && t.durationMs > 0) {
            val diff = abs(c.durationMs - t.durationMs) / 1000.0
            s -= min(diff, 180.0) * 0.5
            if (diff <= 3) s += 15
        }
        return s
    }
}
