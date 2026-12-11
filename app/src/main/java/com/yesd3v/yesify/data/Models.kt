// SPDX-FileCopyrightText: 2026 YesD3v
// SPDX-License-Identifier: GPL-3.0-only

package com.yesd3v.yesify.data

import org.json.JSONArray
import org.json.JSONObject

/** A song on YouTube Music. [videoId] is the exact upload YouTube Music lists, so it needs no matching. */
data class Track(
    val videoId: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val durationMs: Long = 0,
    val imageUrl: String? = null,
    val explicit: Boolean = false,
    val artistId: String? = null,
    val albumId: String? = null,
) {
    /** The first of several artists ("Daft Punk, Pharrell Williams & Nile Rodgers" → "Daft Punk"). */
    val primaryArtist: String get() = artist.split(',', '&').first().trim()

    fun toJson(): JSONObject = JSONObject()
        .put("v", videoId).put("t", title).put("a", artist).put("al", album)
        .put("d", durationMs).put("i", imageUrl).put("e", explicit)
        .put("ai", artistId).put("ali", albumId)

    companion object {
        fun fromJson(o: JSONObject) = Track(
            videoId = o.getString("v"),
            title = o.optString("t"),
            artist = o.optString("a"),
            album = o.optString("al"),
            durationMs = o.optLong("d"),
            imageUrl = o.optString("i").ifEmpty { null },
            explicit = o.optBoolean("e"),
            artistId = o.optString("ai").ifEmpty { null },
            albumId = o.optString("ali").ifEmpty { null },
        )
    }
}

enum class ItemKind { Track, Mix, Album, Artist, Playlist, Category, Radio }

/** A tile on Home, Explore, a search or an artist page. */
data class HomeItem(
    val kind: ItemKind,
    val title: String,
    val subtitle: String = "",
    val id: String? = null,
    val params: String? = null,
    val imageUrl: String? = null,
    /** Genres and moods: their stripe colour (ARGB). */
    val color: Long? = null,
    /** Songs and mixes: the songs, and for a song which of them it is (so playing goes on through the row). */
    val tracks: List<Track>? = null,
    val index: Int = 0,
) {
    val key: String get() = "$kind:${id ?: tracks?.getOrNull(index)?.videoId ?: title}"

    fun toJson(): JSONObject = JSONObject()
        .put("k", kind.name).put("t", title).put("s", subtitle).put("id", id).put("p", params)
        .put("i", imageUrl).put("c", color).put("x", index)
        .put("tr", tracks?.let { list -> JSONArray().also { a -> list.forEach { a.put(it.toJson()) } } })

    companion object {
        fun fromJson(o: JSONObject) = HomeItem(
            kind = ItemKind.valueOf(o.getString("k")),
            title = o.optString("t"),
            subtitle = o.optString("s"),
            id = o.optString("id").ifEmpty { null },
            params = o.optString("p").ifEmpty { null },
            imageUrl = o.optString("i").ifEmpty { null },
            color = if (o.has("c")) o.optLong("c") else null,
            tracks = o.optJSONArray("tr")?.let { a -> List(a.length()) { Track.fromJson(a.getJSONObject(it)) } },
            index = o.optInt("x"),
        )
    }
}

data class HomeSection(
    val title: String,
    val subtitle: String = "",
    val items: List<HomeItem>,
    val moreId: String? = null,
    val moreParams: String? = null,
    /** Songs shown as a list of rows rather than tiles. */
    val asList: Boolean = false,
    /** Genres and moods: small coloured chips. */
    val asChips: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("t", title).put("s", subtitle).put("m", moreId).put("mp", moreParams)
        .put("l", asList).put("c", asChips)
        .put("i", JSONArray().also { a -> items.forEach { a.put(it.toJson()) } })

    companion object {
        fun fromJson(o: JSONObject) = HomeSection(
            title = o.optString("t"),
            subtitle = o.optString("s"),
            moreId = o.optString("m").ifEmpty { null },
            moreParams = o.optString("mp").ifEmpty { null },
            asList = o.optBoolean("l"),
            asChips = o.optBoolean("c"),
            items = o.optJSONArray("i")?.let { a -> List(a.length()) { HomeItem.fromJson(a.getJSONObject(it)) } } ?: emptyList(),
        )
    }
}

/** A page from YouTube Music: an artist, an album, a playlist, Explore, a genre, or a mix. */
data class MusicPage(
    val kind: ItemKind,
    val id: String?,
    val title: String,
    val subtitle: String = "",
    val description: String = "",
    val imageUrl: String? = null,
    val songs: List<Track> = emptyList(),
    val songsTitle: String = "",
    val sections: List<HomeSection> = emptyList(),
    val radioVideoId: String? = null,
    val radioPlaylistId: String? = null,
)

/** One line of lyrics. [timeMs] is null for unsynced lyrics; [words] carry their own timing when known. */
data class LyricLine(
    val timeMs: Long?,
    val text: String,
    val endMs: Long? = null,
    val words: List<LyricWord> = emptyList(),
    val isBreak: Boolean = false,
    val wordTimed: Boolean = false,
    /** A second voice (sung in parentheses): shown smaller, under the line. */
    val background: String = "",
)

data class LyricWord(val text: String, val startMs: Long, val endMs: Long)

/**
 * A playlist you made: songs, radios, albums, playlists (yours or YouTube Music's), artists... in the
 * order you added them. A radio keeps the songs it had when added (or last refreshed) in its tracks. Each entry is a [HomeItem] (see [asEntry]); its id starts with "my:".
 */
data class UserPlaylist(val id: String, val name: String, val entries: List<HomeItem> = emptyList(), val createdMs: Long = System.currentTimeMillis()) {
    val images: List<String> get() = entries.mapNotNull { it.imageUrl }.distinct()

    fun toJson(): JSONObject = JSONObject().put("id", id).put("n", name).put("c", createdMs)
        .put("e", JSONArray().also { a -> entries.forEach { a.put(it.toJson()) } })

    companion object {
        const val PREFIX = "my:"
        fun isOwn(id: String?) = id?.startsWith(PREFIX) == true

        fun fromJson(o: JSONObject) = UserPlaylist(
            id = o.getString("id"),
            name = o.optString("n"),
            createdMs = o.optLong("c"),
            entries = o.optJSONArray("e")?.let { a -> List(a.length()) { HomeItem.fromJson(a.getJSONObject(it)) } } ?: emptyList(),
        )
    }
}

/** A song as a playlist entry. */
fun Track.asEntry() = HomeItem(ItemKind.Track, title, artist, imageUrl = imageUrl, tracks = listOf(this))

/**
 * What adding this to a playlist keeps: one song (not the row it was in), a mix as its radio (so it's
 * fresh each time), and albums and playlists by id (imported ones keep their songs, they live only here).
 */
fun HomeItem.asEntry(): HomeItem = when (kind) {
    ItemKind.Track -> tracks?.getOrNull(index)?.asEntry() ?: this
    ItemKind.Mix -> Radios.mix(this)
    ItemKind.Radio -> this // with the songs it kept, if any
    else -> copy(tracks = if (id == null || id.startsWith("sp:")) tracks else null, index = 0)
}

/** Two entries are the same song, radio, album... */
val HomeItem.entryKey: String get() = if (kind == ItemKind.Track) "t:" + (tracks?.getOrNull(index)?.videoId ?: title) else "$kind:${id ?: title}"

/**
 * Radios as playlist entries. The id says how to start one:
 * "m:<videoId>:<playlistId>" (a song's radio, or a mix), "a:<artist channel>" (an artist's Mix),
 * "you" (Your Station, from what you play most).
 */
object Radios {
    fun song(t: Track) = HomeItem(ItemKind.Radio, "${t.title} Radio", t.artist, id = "m:${t.videoId}:", imageUrl = t.imageUrl)
    fun mix(item: HomeItem) = HomeItem(ItemKind.Radio, item.title, item.subtitle, id = "m:${item.id.orEmpty()}:${item.params.orEmpty()}",
        imageUrl = item.imageUrl, tracks = item.tracks)
    fun artist(item: HomeItem) = HomeItem(ItemKind.Radio, "${item.title} Radio", "Their songs and artists like them", id = "a:${item.id}", imageUrl = item.imageUrl)
    val yourStation = HomeItem(ItemKind.Radio, "Your Station", "Endless music from what you play", id = "you")
}
