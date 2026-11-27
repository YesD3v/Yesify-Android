package com.yesd3v.yesify.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** A song on YouTube Music. [videoId] is the exact upload YouTube Music lists, so it needs no matching. */
data class Track(
    val videoId: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val durationMs: Long = 0,
    val imageUrl: String? = null,
    val explicit: Boolean = false,
)

/**
 * YouTube Music through the public InnerTube API its own website uses (no account, no key).
 * Ported from the desktop app's `Services/YouTubeMusicService.cs`: song search and radio ("Up next").
 */
class YouTubeMusic(private val http: OkHttpClient = defaultClient) {

    companion object {
        private const val API = "https://music.youtube.com/youtubei/v1/"

        // Search filter, as YouTube Music's own "Songs" chip sends it.
        private const val SONGS_FILTER = "EgWKAQIIAWoKEAkQBRAKEAMQBA=="

        val defaultClient: OkHttpClient = OkHttpClient.Builder()
            .callTimeout(20, TimeUnit.SECONDS)
            .build()

        private val JSON = "application/json".toMediaType()
    }

    private suspend fun post(endpoint: String, body: JSONObject): JSONObject = withContext(Dispatchers.IO) {
        body.put("context", JSONObject().put("client", JSONObject()
            .put("clientName", "WEB_REMIX")
            .put("clientVersion", "1.20250101.01.00")
            .put("hl", "en")
            .put("gl", "US")))
        val req = Request.Builder()
            .url("$API$endpoint?prettyPrint=false")
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
            .header("Origin", "https://music.youtube.com")
            .post(body.toString().toRequestBody(JSON))
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("YouTube Music answered ${resp.code}")
            JSONObject(resp.body.string())
        }
    }

    // ================================================================ search

    suspend fun searchSongs(query: String): List<Track> {
        val json = post("search", JSONObject().put("query", query).put("params", SONGS_FILTER))
        return findAll(json, "musicResponsiveListItemRenderer")
            .mapNotNull { toTrack(it) }
            .distinctBy { it.videoId }
            .take(30)
    }

    /** Radio: songs like this one, as YouTube Music's own "Up next" builds it. */
    suspend fun radio(videoId: String, max: Int = 50): List<Track> {
        val json = post("next", JSONObject()
            .put("videoId", videoId)
            .put("playlistId", "RDAMVM$videoId")
            .put("params", "wAEB"))
        val seen = HashSet<String>()
        return findAll(json, "playlistPanelVideoRenderer")
            .mapNotNull { panelTrack(it) }
            .filter { seen.add(it.videoId) }
            .take(max)
    }

    // ================================================================ parsing

    private fun panelTrack(v: JSONObject): Track? {
        val id = v.optString("videoId").ifEmpty { return null }
        val runs = v.optJSONObject("longBylineText")?.optJSONArray("runs") ?: JSONArray()
        var artist = ""
        var album = ""
        for (seg in segments(runs)) {
            val kind = seg.firstNotNullOfOrNull { pageType(it.optJSONObject("navigationEndpoint")) }
            val text = seg.joinToString("") { it.optString("text") }
            if (kind == "MUSIC_PAGE_TYPE_ARTIST" ||
                (artist.isEmpty() && kind == null && !Regex("""^\d{4}$|views|plays""").containsMatchIn(text))
            ) {
                if (artist.isEmpty()) artist = text
            } else if (kind == "MUSIC_PAGE_TYPE_ALBUM") album = text
        }
        return Track(
            videoId = id,
            title = text(v.opt("title")),
            artist = artist.ifEmpty { text(v.opt("shortBylineText")) },
            album = album,
            durationMs = parseDuration(text(v.opt("lengthText"))) ?: 0,
            imageUrl = image(v, 544),
        )
    }

    /**
     * A song row. Artists and albums are read from the links in its columns, so it works for every
     * list layout (same rules as the desktop `ToTrack`).
     */
    private fun toTrack(n: JSONObject): Track? {
        val videoId = n.optJSONObject("playlistItemData")?.optString("videoId")?.ifEmpty { null }
            ?: n.path("overlay", "musicItemThumbnailOverlayRenderer", "content", "musicPlayButtonRenderer",
                "playNavigationEndpoint", "watchEndpoint")?.optString("videoId")?.ifEmpty { null }
            ?: return null
        val cols = n.optJSONArray("flexColumns") ?: return null
        if (cols.length() == 0) return null
        if (browseIdOf(n.optJSONObject("navigationEndpoint")) != null) return null // an artist/album/playlist row

        fun colText(i: Int) = cols.optJSONObject(i)?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")?.optJSONObject("text")

        val title = text(colText(0))
        var foundArtist: String? = null
        var foundAlbum: String? = null
        var duration: Long? = null
        val loose = mutableListOf<String>()
        for (c in 1 until cols.length()) {
            val runs = colText(c)?.optJSONArray("runs") ?: continue
            for (seg in segments(runs)) {
                val text = seg.joinToString("") { it.optString("text") }.trim()
                if (text.isEmpty()) continue
                val types = seg.map { pageType(it.optJSONObject("navigationEndpoint")) }
                when {
                    "MUSIC_PAGE_TYPE_ARTIST" in types || "MUSIC_PAGE_TYPE_USER_CHANNEL" in types ->
                        if (foundArtist == null) foundArtist = text
                    "MUSIC_PAGE_TYPE_ALBUM" in types -> foundAlbum = text
                    parseDuration(text) != null -> duration = parseDuration(text)
                    text in setOf("Song", "Video", "Episode") ||
                        Regex("""\b(plays|views|play|view)$""").containsMatchIn(text) ||
                        Regex("""^\d{4}$""").matches(text) -> Unit
                    c == 1 -> loose += text
                }
            }
        }
        n.optJSONArray("fixedColumns")?.let { fixed ->
            for (i in 0 until fixed.length()) {
                val t = text(fixed.optJSONObject(i)?.optJSONObject("musicResponsiveListItemFixedColumnRenderer")?.opt("text"))
                parseDuration(t)?.let { duration = it }
            }
        }
        return Track(
            videoId = videoId,
            title = title,
            artist = foundArtist ?: loose.firstOrNull() ?: "",
            album = foundAlbum ?: "",
            durationMs = duration ?: 0,
            imageUrl = image(n.opt("thumbnail"), 544),
            explicit = n.optJSONArray("badges")?.toString()?.contains("MUSIC_EXPLICIT_BADGE") == true,
        )
    }

    /** Splits runs at the " • " separators. */
    private fun segments(runs: JSONArray): List<List<JSONObject>> {
        val out = mutableListOf<List<JSONObject>>()
        var seg = mutableListOf<JSONObject>()
        for (i in 0 until runs.length()) {
            val r = runs.optJSONObject(i) ?: continue
            if (r.optString("text").trim() == "•") {
                if (seg.isNotEmpty()) out += seg
                seg = mutableListOf()
            } else seg += r
        }
        if (seg.isNotEmpty()) out += seg
        return out
    }

    private fun JSONObject.path(vararg keys: String): JSONObject? {
        var cur: JSONObject? = this
        for (k in keys) cur = cur?.optJSONObject(k) ?: return null
        return cur
    }

    private fun browseIdOf(nav: JSONObject?): String? =
        nav?.optJSONObject("browseEndpoint")?.optString("browseId")?.ifEmpty { null }

    private fun pageType(nav: JSONObject?): String? =
        nav?.path("browseEndpoint", "browseEndpointContextSupportedConfigs", "browseEndpointContextMusicConfig")
            ?.optString("pageType")?.ifEmpty { null }

    private fun text(t: Any?): String {
        if (t !is JSONObject) return ""
        t.optString("simpleText").let { if (it.isNotEmpty()) return it }
        val runs = t.optJSONArray("runs") ?: return ""
        return buildString { for (i in 0 until runs.length()) append(runs.optJSONObject(i)?.optString("text").orEmpty()) }
    }

    /** The best thumbnail anywhere under the node, asked for at about [size] px. */
    private fun image(node: Any?, size: Int): String? {
        val thumbs = findAllArrays(node, "thumbnails").firstOrNull() ?: return null
        if (thumbs.length() == 0) return null
        var url = thumbs.optJSONObject(thumbs.length() - 1)?.optString("url")?.ifEmpty { null } ?: return null
        if (url.startsWith("//")) url = "https:$url"
        if ("googleusercontent.com" in url || "ggpht.com" in url) {
            val wh = Regex("""=w\d+-h\d+""")
            val s = Regex("""=s\d+""")
            if (wh.containsMatchIn(url)) return wh.replace(url, "=w$size-h$size")
            if (s.containsMatchIn(url)) return s.replace(url, "=s$size")
        }
        return url
    }

    private fun parseDuration(text: String): Long? {
        val parts = text.trim().split(':')
        if (parts.size !in 2..3 || parts.any { p -> p.isEmpty() || !p.all(Char::isDigit) }) return null
        val n = parts.map { it.toLong() }
        val seconds = if (n.size == 3) n[0] * 3600 + n[1] * 60 + n[2] else n[0] * 60 + n[1]
        return seconds * 1000
    }

    private fun findAll(node: Any?, key: String): List<JSONObject> =
        mutableListOf<JSONObject>().also { walk(node, key) { v -> if (v is JSONObject) it += v } }

    private fun findAllArrays(node: Any?, key: String): List<JSONArray> =
        mutableListOf<JSONArray>().also { walk(node, key) { v -> if (v is JSONArray) it += v } }

    private fun walk(node: Any?, key: String, hit: (Any) -> Unit) {
        when (node) {
            is JSONObject -> for (k in node.keys()) {
                val v = node.opt(k) ?: continue
                if (k == key) hit(v)
                walk(v, key, hit)
            }
            is JSONArray -> for (i in 0 until node.length()) walk(node.opt(i), key, hit)
        }
    }
}
