// SPDX-FileCopyrightText: 2026 YesD3v
// SPDX-License-Identifier: GPL-3.0-only

package com.yesd3v.yesify.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException

data class SearchResults(
    val songs: List<Track> = emptyList(),
    val artists: List<HomeItem> = emptyList(),
    val albums: List<HomeItem> = emptyList(),
    val playlists: List<HomeItem> = emptyList(),
    val communityPlaylists: List<HomeItem> = emptyList(),
)

/**
 * YouTube Music through the public InnerTube API its own website uses (no account, no key): search,
 * artists, albums, playlists, Explore (new releases, trending, charts, moods & genres) and radio.
 * A port of the desktop app's `Services/YouTubeMusicService.cs`, same parsing rules.
 */
class YouTubeMusic(private val http: OkHttpClient = defaultClient) {

    companion object {
        private const val API = "https://music.youtube.com/youtubei/v1/"

        // Search filters, as YouTube Music's own filter chips send them.
        private const val SONGS_FILTER = "EgWKAQIIAWoKEAkQBRAKEAMQBA=="
        private const val ARTISTS_FILTER = "EgWKAQIgAWoKEAkQBRAKEAMQBA=="
        private const val ALBUMS_FILTER = "EgWKAQIYAWoKEAkQBRAKEAMQBA=="
        private const val FEATURED_PLAYLISTS_FILTER = "EgeKAQQoADgBagwQDhAKEAMQBRAJEAQ="
        private const val COMMUNITY_PLAYLISTS_FILTER = "EgeKAQQoAEABagoQCRAFEAoQAxAE"

        val defaultClient: OkHttpClient = OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS).build()
        private val JSON = "application/json".toMediaType()

        fun squash(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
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

    private suspend fun browseRaw(browseId: String, params: String?): JSONObject {
        val body = JSONObject().put("browseId", browseId)
        if (!params.isNullOrEmpty()) body.put("params", URLDecoder.decode(params, "UTF-8"))
        return post("browse", body)
    }

    private suspend fun search(query: String, filter: String) =
        post("search", JSONObject().put("query", query).put("params", filter))

    private suspend fun <T> quietly(fallback: T, work: suspend () -> T): T =
        try { work() } catch (e: CancellationException) { throw e } catch (_: Exception) { fallback }

    // ================================================================ search

    suspend fun searchSongs(query: String): List<Track> =
        listItems(search(query, SONGS_FILTER)).mapNotNull { toTrack("musicResponsiveListItemRenderer", it) }
            .distinctBy { it.videoId }.take(30)

    /** Songs, artists, albums and playlists matching the query, all asked for at once. */
    suspend fun searchAll(query: String): SearchResults = coroutineScope {
        suspend fun find(filter: String) = quietly(emptyList<HomeItem>()) {
            listItems(search(query, filter)).mapNotNull { toItem("musicResponsiveListItemRenderer", it) }
        }
        val songs = async { searchSongs(query) }
        val artists = async { find(ARTISTS_FILTER) }
        val albums = async { find(ALBUMS_FILTER) }
        val featured = async { find(FEATURED_PLAYLISTS_FILTER) }
        val community = async { find(COMMUNITY_PLAYLISTS_FILTER) }
        val playlists = featured.await().filter { it.kind == ItemKind.Playlist }.distinctBy { it.id }.take(16)
        val taken = playlists.map { it.id }.toSet()
        SearchResults(
            songs = songs.await(),
            artists = artists.await().filter { it.kind == ItemKind.Artist }.take(12),
            albums = albums.await().filter { it.kind == ItemKind.Album }.take(16),
            playlists = playlists,
            communityPlaylists = community.await().filter { it.kind == ItemKind.Playlist && it.id !in taken }.distinctBy { it.id }.take(20),
        )
    }

    /** Playlists YouTube Music listeners made around [query] (an artist, a mood...). */
    suspend fun communityPlaylists(query: String, max: Int = 20): List<HomeItem> = quietly(emptyList()) {
        listItems(search(query, COMMUNITY_PLAYLISTS_FILTER)).mapNotNull { toItem("musicResponsiveListItemRenderer", it) }
            .filter { it.kind == ItemKind.Playlist && it.id != null }.distinctBy { it.id }.take(max)
    }

    /** The YouTube Music artist with this name, or null. */
    suspend fun findArtist(name: String): HomeItem? {
        val found = listItems(search(name, ARTISTS_FILTER)).mapNotNull { toItem("musicResponsiveListItemRenderer", it) }
            .filter { it.kind == ItemKind.Artist }
        return found.firstOrNull { squash(it.title) == squash(name) } ?: found.firstOrNull()
    }

    // ================================================================ pages

    suspend fun artist(channelId: String): MusicPage = coroutineScope {
        val json = browseRaw(channelId, null)
        val header = json.o("header")?.let { it.o("musicImmersiveHeaderRenderer") ?: it.o("musicVisualHeaderRenderer") }
        val name = text(header?.opt("title"))
        val community = async { if (name.isNotEmpty()) communityPlaylists(name, 16) else emptyList() }

        val audience = text(header?.opt("monthlyListenerCount"))
        val subscribers = text(header?.o("subscriptionButton")?.o("subscribeButtonRenderer")?.opt("subscriberCountText"))
        val radio = header?.o("startRadioButton")?.o("buttonRenderer")?.o("navigationEndpoint")?.o("watchEndpoint")

        var songsTitle = ""
        val songs = mutableListOf<Track>()
        findAll(json, "musicShelfRenderer").firstOrNull()?.let { shelf ->
            songsTitle = text(shelf.opt("title"))
            items(shelf.a("contents")).mapNotNullTo(songs) { (k, n) -> toTrack(k, n) }
        }
        val sections = carousels(json).toMutableList()
        val shown = sections.flatMap { s -> s.items.map { it.id } }.toSet()
        val fans = community.await().filter { it.id !in shown }
        if (fans.isNotEmpty()) sections += HomeSection("Community playlists", "Made by listeners", fans)

        MusicPage(
            kind = ItemKind.Artist,
            id = channelId,
            title = name,
            subtitle = audience.ifEmpty { if (subscribers.isNotEmpty()) "$subscribers subscribers" else "Artist" },
            description = shortBio(text(header?.opt("description"))),
            imageUrl = image(json.opt("microformat"), 900) ?: image(header?.opt("thumbnail"), 900) ?: image(header?.opt("foregroundThumbnail"), 900),
            songs = songs,
            songsTitle = songsTitle.ifEmpty { "Top songs" },
            sections = sections,
            radioVideoId = radio?.s("videoId"),
            radioPlaylistId = radio?.s("playlistId"),
        )
    }

    suspend fun album(browseId: String): MusicPage {
        val json = browseRaw(browseId, null)
        val header = findAll(json, "musicResponsiveHeaderRenderer").firstOrNull() ?: findAll(json, "musicDetailHeaderRenderer").firstOrNull()
        val title = text(header?.opt("title"))
        val artist = text(header?.opt("straplineTextOne"))
        val artistId = header?.o("straplineTextOne")?.a("runs")?.objects()?.firstNotNullOfOrNull { browseIdOf(it.o("navigationEndpoint")) }
        val kindAndYear = text(header?.opt("subtitle")).replace(" • ", " · ")
        val length = text(header?.opt("secondSubtitle")).replace(" • ", " · ")
        val cover = image(header?.opt("thumbnail"), 900)
        val shelf = findAll(json, "musicShelfRenderer").firstOrNull()
        val songs = items(shelf?.a("contents")).mapNotNull { (k, n) ->
            toTrack(k, n, artist, artistId, title, browseId, cover)
        }
        return MusicPage(
            kind = ItemKind.Album,
            id = browseId,
            title = title,
            subtitle = listOf(artist, kindAndYear, length).filter { it.isNotEmpty() }.joinToString(" · "),
            description = text(header?.o("description")?.o("musicDescriptionShelfRenderer")?.opt("description")).take(400),
            imageUrl = cover,
            songs = songs,
            sections = carousels(json),
        )
    }

    /** A playlist (browse id "VL…") and its songs, up to [max]. */
    suspend fun playlist(id: String, max: Int = 300): MusicPage {
        val browseId = if (id.startsWith("VL")) id else "VL$id"
        val json = browseRaw(browseId, null)
        val header = findAll(json, "musicResponsiveHeaderRenderer").firstOrNull() ?: findAll(json, "musicDetailHeaderRenderer").firstOrNull()
        var owner = text(header?.opt("straplineTextOne"))
        if (owner.isEmpty()) owner = text(header?.opt("subtitle")).split(" • ").drop(1).firstOrNull().orEmpty()
        val songs = mutableListOf<Track>()

        val shelf = findAll(json, "musicPlaylistShelfRenderer").firstOrNull() ?: findAll(json, "musicShelfRenderer").firstOrNull()
        var rows = shelf?.a("contents")
        fun addRows(r: JSONArray?) = items(r).mapNotNullTo(songs) { (k, n) -> toTrack(k, n) }
        fun continuation(r: JSONArray?) = r?.optJSONObject(r.length() - 1)?.o("continuationItemRenderer")
            ?.o("continuationEndpoint")?.o("continuationCommand")?.s("token")
        addRows(rows)
        var token = continuation(rows) ?: shelf?.a("continuations")?.optJSONObject(0)?.o("nextContinuationData")?.s("continuation")
        while (token != null && songs.size < max) {
            val more = post("browse", JSONObject().put("continuation", token))
            rows = more.a("onResponseReceivedActions")?.optJSONObject(0)?.o("appendContinuationItemsAction")?.a("continuationItems")
                ?: more.o("continuationContents")?.o("musicPlaylistShelfContinuation")?.a("contents")
            if (rows == null || rows.length() == 0) break
            val before = songs.size
            addRows(rows)
            token = continuation(rows)
                ?: more.o("continuationContents")?.o("musicPlaylistShelfContinuation")?.a("continuations")
                    ?.optJSONObject(0)?.o("nextContinuationData")?.s("continuation")
            if (songs.size == before) break
        }
        val description = text(header?.o("description")?.o("musicDescriptionShelfRenderer")?.opt("description"))
            .ifEmpty { text(header?.opt("description")) }
        return MusicPage(
            kind = ItemKind.Playlist,
            id = browseId,
            title = text(header?.opt("title")),
            subtitle = listOf(owner, text(header?.opt("secondSubtitle")).replace(" • ", " · ")).filter { it.isNotEmpty() }.joinToString(" · "),
            description = description.take(400),
            imageUrl = CoverUrls.ownCover(browseId, text(header?.opt("title")), owner) ?: image(header?.opt("thumbnail"), 900),
            songs = songs.distinctBy { it.videoId },
            sections = carousels(json).filter { it.items.isNotEmpty() },
        )
    }

    /** Any page made of rows (a genre, a mood, new releases, an artist's discography...). */
    suspend fun browse(browseId: String, params: String?, fallbackTitle: String): MusicPage {
        val json = browseRaw(browseId, params)
        val title = text(json.o("header")?.o("musicHeaderRenderer")?.opt("title"))
            .ifEmpty { text(findAll(json, "musicHeaderRenderer").firstOrNull()?.opt("title")) }
        val sections = carousels(json)
        // A page of songs only ("See all" of an artist's songs comes as a playlist instead).
        val songs = findAll(json, "musicShelfRenderer").flatMap { shelf -> items(shelf.a("contents")).mapNotNull { (k, n) -> toTrack(k, n) } }
        return MusicPage(ItemKind.Category, browseId, title.ifEmpty { fallbackTitle }, songs = songs, sections = sections)
    }

    /** Explore: new albums and singles, trending songs, charts and top artists, moods and genres, new videos. */
    suspend fun explore(): List<HomeSection> = coroutineScope {
        val explore = async { browseRaw("FEmusic_explore", null) }
        val charts = async { quietly<JSONObject?>(null) { browseRaw("FEmusic_charts", null) } }
        val all = (carousels(explore.await()) + carousels(charts.await())).filter { it.title.isNotEmpty() }
        val order = listOf("New albums & singles", "Trending", "Top artists", "Video charts", "Moods & genres", "New music videos")
        all.sortedBy { s -> order.indexOf(s.title).let { if (it >= 0) it else order.size } }
            .map { if (it.title == "Video charts") it.copy(title = "Charts") else it }
    }

    /** Moods & genres, as chips. */
    suspend fun moodsAndGenres(): List<HomeSection> =
        carousels(browseRaw("FEmusic_moods_and_genres", null)).map { it.copy(asChips = true) }

    /** Radio: songs like this one (or an artist's Mix), as YouTube Music's own "Up next" builds it. */
    suspend fun radio(videoId: String?, playlistId: String? = null, max: Int = 60): List<Track> {
        val body = JSONObject()
        if (videoId != null) body.put("videoId", videoId)
        body.put("playlistId", playlistId ?: "RDAMVM$videoId")
        body.put("params", "wAEB")
        var json = post("next", body)
        val seen = HashSet<String>()
        val tracks = mutableListOf<Track>()
        repeat(3) {
            findAll(json, "playlistPanelVideoRenderer").mapNotNull { panelTrack(it) }.filterTo(tracks) { seen.add(it.videoId) }
            val token = findAll(json, "nextRadioContinuationData").firstOrNull()?.s("continuation")
                ?: findAll(json, "nextContinuationData").firstOrNull()?.s("continuation")
            if (token == null || tracks.size >= max) return tracks.take(max)
            json = post("next", JSONObject().put("continuation", token))
        }
        return tracks.take(max)
    }

    // ================================================================ parsing

    private fun panelTrack(v: JSONObject): Track? {
        val id = v.s("videoId") ?: return null
        val runs = v.o("longBylineText")?.a("runs") ?: JSONArray()
        var artist = ""
        var artistId: String? = null
        var album = ""
        var albumId: String? = null
        for (seg in segments(runs)) {
            val nav = seg.firstOrNull { it.has("navigationEndpoint") }?.o("navigationEndpoint")
            val kind = pageType(nav)
            val t = seg.joinToString("") { it.optString("text") }
            if (kind == "MUSIC_PAGE_TYPE_ARTIST" || (artist.isEmpty() && kind == null && !Regex("""^\d{4}$|views|plays""").containsMatchIn(t))) {
                if (artist.isNotEmpty()) continue
                artist = t
                artistId = seg.firstNotNullOfOrNull { browseIdOf(it.o("navigationEndpoint")) }
            } else if (kind == "MUSIC_PAGE_TYPE_ALBUM") {
                album = t
                albumId = seg.firstNotNullOfOrNull { browseIdOf(it.o("navigationEndpoint")) }
            }
        }
        return Track(
            videoId = id,
            title = text(v.opt("title")),
            artist = artist.ifEmpty { text(v.opt("shortBylineText")) },
            album = album,
            durationMs = parseDuration(text(v.opt("lengthText"))) ?: 0,
            imageUrl = image(v, 544),
            artistId = artistId,
            albumId = albumId,
        )
    }

    /** Rows of tiles (carousels and grids), skipping podcasts. */
    private fun carousels(json: JSONObject?): List<HomeSection> {
        val out = mutableListOf<HomeSection>()
        for ((key, shelf) in findShelves(json)) {
            val header = shelf.o("header")?.let { it.o("musicCarouselShelfBasicHeaderRenderer") ?: it.o("gridHeaderRenderer") }
            val title = text(header?.opt("title"))
            val more = header?.o("moreContentButton")?.o("buttonRenderer")?.o("navigationEndpoint")?.o("browseEndpoint")
                ?: header?.o("title")?.a("runs")?.optJSONObject(0)?.o("navigationEndpoint")?.o("browseEndpoint")
            val tiles = mutableListOf<HomeItem>()
            val songs = mutableListOf<Track>()
            for ((k, n) in items(shelf.a("contents") ?: shelf.a("items"))) {
                val tile = toItem(k, n)
                if (tile != null) tiles += tile else toTrack(k, n)?.let { songs += it }
            }
            songs.forEachIndexed { i, t ->
                tiles += HomeItem(ItemKind.Track, t.title, t.artist, imageUrl = t.imageUrl, tracks = songs, index = i)
            }
            if (tiles.isEmpty()) continue
            var moreId = more?.s("browseId")
            if (moreId?.startsWith("FEmusic_moods_and_genres_category") == true) moreId = null
            out += HomeSection(
                title = title,
                items = tiles,
                moreId = moreId,
                moreParams = more?.s("params"),
                asChips = tiles.all { it.kind == ItemKind.Category },
                asList = key == "musicCarouselShelfRenderer" && tiles.all { it.kind == ItemKind.Track } &&
                    shelf.a("contents")?.optJSONObject(0)?.has("musicResponsiveListItemRenderer") == true,
            )
        }
        return out
    }

    private fun findShelves(node: Any?): List<Pair<String, JSONObject>> {
        val out = mutableListOf<Pair<String, JSONObject>>()
        fun go(n: Any?) {
            when (n) {
                is JSONObject -> for (k in n.keys()) {
                    val v = n.opt(k) ?: continue
                    if ((k == "musicCarouselShelfRenderer" || k == "gridRenderer") && v is JSONObject) { out += k to v; continue }
                    if (k == "musicShelfRenderer" || k == "musicPlaylistShelfRenderer") continue // song lists are read separately
                    go(v)
                }
                is JSONArray -> for (i in 0 until n.length()) go(n.opt(i))
            }
        }
        go(node)
        return out
    }

    /** The renderer inside each entry of a contents array ({"musicTwoRowItemRenderer": {...}} → its value, tagged). */
    private fun items(contents: JSONArray?): List<Pair<String, JSONObject>> {
        if (contents == null) return emptyList()
        return contents.objects().mapNotNull { e ->
            val k = e.keys().asSequence().firstOrNull() ?: return@mapNotNull null
            e.optJSONObject(k)?.let { k to it }
        }
    }

    private fun listItems(json: JSONObject) = findAll(json, "musicResponsiveListItemRenderer")

    /** A tile: album, artist, playlist or genre. Songs and videos are tracks, not tiles (null). */
    private fun toItem(kind: String, n: JSONObject): HomeItem? {
        when (kind) {
            "musicNavigationButtonRenderer" -> {
                val be = n.o("clickCommand")?.o("browseEndpoint") ?: return null
                val id = be.s("browseId") ?: return null
                val color = n.o("solid")?.optLong("leftStripeColor")?.takeIf { n.o("solid")?.has("leftStripeColor") == true }
                val title = text(n.opt("buttonText"))
                return HomeItem(ItemKind.Category, title, id = id, params = be.s("params"), color = color?.and(0xFFFFFFFFL), imageUrl = CoverUrls.genre(title))
            }
            "musicTwoRowItemRenderer" -> {
                val nav = n.o("navigationEndpoint")
                val id = browseIdOf(nav) ?: return null // a song or video
                val subtitle = text(n.opt("subtitle")).replace(" • ", " · ")
                val k = itemKind(pageType(nav)) ?: return null
                val title = text(n.opt("title"))
                val own = if (k == ItemKind.Playlist) CoverUrls.ownCover(id, title, subtitle) else null
                return HomeItem(k, title, subtitle, id, imageUrl = own ?: image(n.opt("thumbnailRenderer"), 400))
            }
            "musicResponsiveListItemRenderer" -> {
                val nav = n.o("navigationEndpoint")
                val id = browseIdOf(nav) ?: return null
                val cols = n.a("flexColumns")
                val title = text(cols?.optJSONObject(0)?.o("musicResponsiveListItemFlexColumnRenderer")?.opt("text"))
                val sub = if ((cols?.length() ?: 0) > 1) text(cols!!.optJSONObject(1)?.o("musicResponsiveListItemFlexColumnRenderer")?.opt("text")) else ""
                // "Artist • 320M monthly audience" → "320M monthly audience"; "Album • Kanye West • 2007" → "Album · Kanye West · 2007"
                val parts = sub.split(" • ").toMutableList()
                if (parts.size > 1 && parts[0] in setOf("Artist", "Playlist")) parts.removeAt(0)
                val k = itemKind(pageType(nav)) ?: return null
                val own = if (k == ItemKind.Playlist) CoverUrls.ownCover(id, title, sub) else null
                return HomeItem(k, title, parts.joinToString(" · "), id, imageUrl = own ?: image(n.opt("thumbnail"), 400))
            }
        }
        return null
    }

    private fun itemKind(pageType: String?) = when (pageType) {
        "MUSIC_PAGE_TYPE_ALBUM" -> ItemKind.Album
        "MUSIC_PAGE_TYPE_ARTIST" -> ItemKind.Artist
        "MUSIC_PAGE_TYPE_PLAYLIST" -> ItemKind.Playlist
        else -> null
    }

    /**
     * A song row (or song/video tile). Artists and albums are read from the links in its columns, so it
     * works for every list layout; an album's own page passes its artist, title and cover for its rows.
     */
    private fun toTrack(
        kind: String, n: JSONObject,
        artist: String? = null, artistId: String? = null,
        album: String? = null, albumId: String? = null, cover: String? = null,
    ): Track? {
        if (kind == "musicTwoRowItemRenderer") {
            val vid = n.o("navigationEndpoint")?.o("watchEndpoint")?.s("videoId") ?: return null
            val sub = n.o("subtitle")?.a("runs") ?: JSONArray()
            val segs = segments(sub)
            val seg = segs.firstOrNull { s -> s.any { pageType(it.o("navigationEndpoint")) == "MUSIC_PAGE_TYPE_ARTIST" } } ?: segs.firstOrNull() ?: emptyList()
            return Track(
                videoId = vid,
                title = text(n.opt("title")),
                artist = seg.joinToString("") { it.optString("text") },
                imageUrl = image(n.opt("thumbnailRenderer"), 544),
                artistId = seg.firstNotNullOfOrNull { browseIdOf(it.o("navigationEndpoint")) },
            )
        }
        if (kind != "musicResponsiveListItemRenderer") return null

        val videoId = n.o("playlistItemData")?.s("videoId")
            ?: n.o("overlay")?.o("musicItemThumbnailOverlayRenderer")?.o("content")?.o("musicPlayButtonRenderer")
                ?.o("playNavigationEndpoint")?.o("watchEndpoint")?.s("videoId")
            ?: return null
        val cols = n.a("flexColumns") ?: return null
        if (cols.length() == 0) return null
        if (browseIdOf(n.o("navigationEndpoint")) != null) return null // an artist/album/playlist row

        fun colText(i: Int) = cols.optJSONObject(i)?.o("musicResponsiveListItemFlexColumnRenderer")?.o("text")
        val title = text(colText(0))
        var foundArtist: String? = null
        var foundArtistId: String? = null
        var foundAlbum: String? = null
        var foundAlbumId: String? = null
        var duration: Long? = null
        val loose = mutableListOf<String>()
        for (c in 1 until cols.length()) {
            val runs = colText(c)?.a("runs") ?: continue
            for (seg in segments(runs)) {
                val t = seg.joinToString("") { it.optString("text") }.trim()
                if (t.isEmpty()) continue
                val types = seg.map { pageType(it.o("navigationEndpoint")) }
                when {
                    "MUSIC_PAGE_TYPE_ARTIST" in types || "MUSIC_PAGE_TYPE_USER_CHANNEL" in types -> if (foundArtist == null) {
                        foundArtist = t
                        foundArtistId = seg.firstNotNullOfOrNull {
                            if (pageType(it.o("navigationEndpoint")) == "MUSIC_PAGE_TYPE_ARTIST") browseIdOf(it.o("navigationEndpoint")) else null
                        }
                    }
                    "MUSIC_PAGE_TYPE_ALBUM" in types -> {
                        foundAlbum = t
                        foundAlbumId = seg.firstNotNullOfOrNull { browseIdOf(it.o("navigationEndpoint")) }
                    }
                    parseDuration(t) != null -> duration = parseDuration(t)
                    t in setOf("Song", "Video", "Episode") || Regex("""\b(plays|views|play|view)$""").containsMatchIn(t) || Regex("""^\d{4}$""").matches(t) -> Unit
                    c == 1 -> loose += t
                }
            }
        }
        n.a("fixedColumns")?.objects()?.forEach { f ->
            parseDuration(text(f.o("musicResponsiveListItemFixedColumnRenderer")?.opt("text")))?.let { duration = it }
        }
        return Track(
            videoId = videoId,
            title = title,
            artist = foundArtist ?: loose.firstOrNull() ?: artist ?: "",
            artistId = foundArtistId ?: if (foundArtist == null) artistId else null,
            album = foundAlbum ?: album ?: "",
            albumId = foundAlbumId ?: if (foundAlbum == null) albumId else null,
            durationMs = duration ?: 0,
            explicit = n.a("badges")?.toString()?.contains("MUSIC_EXPLICIT_BADGE") == true,
            imageUrl = image(n.opt("thumbnail"), 544) ?: cover,
        )
    }

    /** Splits runs at the " • " separators. */
    private fun segments(runs: JSONArray): List<List<JSONObject>> {
        val out = mutableListOf<List<JSONObject>>()
        var seg = mutableListOf<JSONObject>()
        for (r in runs.objects()) {
            if (r.optString("text").trim() == "•") {
                if (seg.isNotEmpty()) out += seg
                seg = mutableListOf()
            } else seg += r
        }
        if (seg.isNotEmpty()) out += seg
        return out
    }

    private fun browseIdOf(nav: JSONObject?): String? = nav?.o("browseEndpoint")?.s("browseId")

    private fun pageType(nav: JSONObject?): String? =
        nav?.o("browseEndpoint")?.o("browseEndpointContextSupportedConfigs")?.o("browseEndpointContextMusicConfig")?.s("pageType")

    /** The first few sentences of a bio, without the "From Wikipedia…" credit. */
    private fun shortBio(bio: String): String {
        var b = bio.substringBefore("From Wikipedia (").trim()
        if (b.length <= 320) return b
        val end = b.lastIndexOf(". ", 320)
        b = if (end > 120) b.substring(0, end + 1) else b.substring(0, 320).trimEnd() + "…"
        return b
    }

    private fun text(t: Any?): String {
        if (t !is JSONObject) return ""
        t.s("simpleText")?.let { return it }
        val runs = t.a("runs") ?: return ""
        return runs.objects().joinToString("") { it.optString("text") }
    }

    /** The best thumbnail anywhere under the node, asked for at about [size] px. */
    private fun image(node: Any?, size: Int): String? {
        val thumbs = findAllArrays(node, "thumbnails").firstOrNull() ?: return null
        if (thumbs.length() == 0) return null
        var url = thumbs.optJSONObject(thumbs.length() - 1)?.s("url") ?: return null
        if (url.startsWith("//")) url = "https:$url"
        if ("googleusercontent.com" in url || "ggpht.com" in url) {
            val wh = Regex("""=w\d+-h\d+""")
            val sq = Regex("""=s\d+""")
            if (wh.containsMatchIn(url)) return wh.replace(url, "=w$size-h$size")
            if (sq.containsMatchIn(url)) return sq.replace(url, "=s$size")
        }
        return url
    }

    private fun parseDuration(text: String): Long? {
        val parts = text.trim().split(':')
        if (parts.size !in 2..3 || parts.any { p -> p.isEmpty() || !p.all(Char::isDigit) }) return null
        val n = parts.map { it.toLong() }
        return (if (n.size == 3) n[0] * 3600 + n[1] * 60 + n[2] else n[0] * 60 + n[1]) * 1000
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

// Short JSON helpers: null instead of exceptions, like the desktop's JsonNode?["a"]?["b"].
internal fun JSONObject.o(key: String): JSONObject? = optJSONObject(key)
internal fun JSONObject.a(key: String): JSONArray? = optJSONArray(key)
internal fun JSONObject.s(key: String): String? = if (isNull(key)) null else optString(key).ifEmpty { null }
internal fun JSONArray.objects(): List<JSONObject> = List(length()) { optJSONObject(it) }.filterNotNull()
