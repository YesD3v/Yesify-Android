// SPDX-FileCopyrightText: 2026 YesD3v
// SPDX-License-Identifier: GPL-3.0-only

package com.yesd3v.yesify.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** One play of a song: when, and how long it was listened to. */
data class Listen(val track: Track, val atMs: Long, val listenedMs: Long)

/**
 * What's yours, kept on the phone: Liked Songs, saved albums, playlists and artists, and what you've
 * played (for Home's Recently played, mixes and stats). Stored as JSON in the app's own folder.
 */
class Library(dir: File) {
    companion object {
        @Volatile private var shared: Library? = null

        /** The one library of the app (screens and background imports share it). */
        fun get(dir: File): Library = shared ?: synchronized(this) { shared ?: Library(dir).also { shared = it } }
    }

    private val file = File(dir, "library.json")
    private val homeFile = File(dir, "home.json")

    private val _liked = MutableStateFlow<List<Track>>(emptyList())
    val liked: StateFlow<List<Track>> = _liked

    private val _saved = MutableStateFlow<List<HomeItem>>(emptyList())
    val saved: StateFlow<List<HomeItem>> = _saved

    private val _playlists = MutableStateFlow<List<UserPlaylist>>(emptyList())
    /** Playlists you made, newest first. */
    val playlists: StateFlow<List<UserPlaylist>> = _playlists

    private val _history = MutableStateFlow<List<Listen>>(emptyList())
    val history: StateFlow<List<Listen>> = _history

    init { load() }

    // ---------------------------------------------------------------- liked songs

    fun isLiked(videoId: String) = _liked.value.any { it.videoId == videoId }

    fun toggleLike(track: Track): Boolean {
        val now = !isLiked(track.videoId)
        _liked.value = if (now) listOf(track) + _liked.value else _liked.value.filter { it.videoId != track.videoId }
        save()
        return now
    }

    // ---------------------------------------------------------------- saved albums, playlists, artists

    fun isSaved(id: String?) = id != null && _saved.value.any { it.id == id }

    fun toggleSave(item: HomeItem): Boolean {
        val now = !isSaved(item.id)
        // Imported playlists keep their songs (there's nowhere else to load them from).
        val keep = if (item.id?.startsWith("sp:") == true) item else item.copy(tracks = null)
        _saved.value = if (now) listOf(keep) + _saved.value else _saved.value.filter { it.id != item.id }
        save()
        return now
    }

    /** Adds (or refreshes) an imported playlist or album, songs included, at the top of the library. */
    fun addImported(item: HomeItem) {
        _saved.value = listOf(item) + _saved.value.filter { it.id != item.id }
        save()
    }

    // ---------------------------------------------------------------- your playlists

    fun playlist(id: String?) = _playlists.value.firstOrNull { it.id == id }

    fun createPlaylist(name: String): UserPlaylist {
        val pl = UserPlaylist(UserPlaylist.PREFIX + java.util.UUID.randomUUID().toString().take(12), name.trim().ifEmpty { "My playlist" })
        _playlists.value = listOf(pl) + _playlists.value
        save()
        return pl
    }

    private fun edit(id: String, f: (UserPlaylist) -> UserPlaylist) {
        _playlists.value = _playlists.value.map { if (it.id == id) f(it) else it }
        save()
    }

    fun renamePlaylist(id: String, name: String) = edit(id) { it.copy(name = name.trim().ifEmpty { it.name }) }

    fun deletePlaylist(id: String) {
        _playlists.value = _playlists.value.filter { it.id != id }
            .map { pl -> pl.copy(entries = pl.entries.filter { e -> e.id != id }) } // and wherever it was added
        save()
    }

    /** Adds [entry] at the end. False when it's already there (or is the playlist itself). */
    fun addTo(id: String, entry: HomeItem): Boolean {
        val pl = playlist(id) ?: return false
        if (entry.id == id || pl.entries.any { it.entryKey == entry.entryKey }) return false
        edit(id) { it.copy(entries = it.entries + entry) }
        return true
    }

    /** Replaces the entry that is [key] (a radio's songs, refreshed). */
    fun updateEntry(id: String, key: String, entry: HomeItem) = edit(id) { pl ->
        val i = pl.entries.indexOfFirst { it.entryKey == key }
        if (i < 0) pl else pl.copy(entries = pl.entries.toMutableList().also { it[i] = entry })
    }

    // ---------------------------------------------------------------- adding to saved and imported playlists

    /**
     * Adds songs to a saved playlist: an imported one keeps them with its own; a YouTube Music one keeps
     * them as yours, after its own. Returns the songs that weren't there yet.
     */
    fun appendToSaved(id: String, songs: List<Track>): List<Track> {
        val item = _saved.value.firstOrNull { it.id == id && it.kind == ItemKind.Playlist } ?: return emptyList()
        val have = item.tracks.orEmpty()
        val new = songs.distinctBy { it.videoId }.filter { s -> have.none { it.videoId == s.videoId } }
        if (new.isEmpty()) return emptyList()
        _saved.value = _saved.value.map { if (it.id == id) it.copy(tracks = have + new) else it }
        save()
        return new
    }

    fun removeFromSaved(id: String, videoId: String) {
        _saved.value = _saved.value.map { if (it.id == id) it.copy(tracks = it.tracks?.filter { t -> t.videoId != videoId }) else it }
        save()
    }

    fun removeEntry(id: String, index: Int) = edit(id) { pl -> pl.copy(entries = pl.entries.filterIndexed { i, _ -> i != index }) }

    fun moveEntry(id: String, from: Int, to: Int) = edit(id) { pl ->
        if (from !in pl.entries.indices || to !in pl.entries.indices) pl
        else pl.copy(entries = pl.entries.toMutableList().apply { add(to, removeAt(from)) })
    }

    // ---------------------------------------------------------------- listening history

    /** A play counts once it's been listened to for a bit (skips right away aren't plays). */
    fun recordListen(track: Track, listenedMs: Long) {
        if (listenedMs < 10_000) return
        _history.value = (listOf(Listen(track, System.currentTimeMillis(), listenedMs)) + _history.value).take(2000)
        save()
    }

    /** Forgets what you've played (Home's mixes and stats start over). */
    fun clearHistory() {
        _history.value = emptyList()
        save()
    }

    /** Most recent first, each song once. */
    fun recentTracks(max: Int = 20): List<Track> = _history.value.map { it.track }.distinctBy { it.videoId }.take(max)

    /** Songs you've listened to the longest over the last [days] days. */
    fun topTracks(days: Int = 60, max: Int = 10): List<Track> {
        val since = System.currentTimeMillis() - days * 86_400_000L
        return _history.value.filter { it.atMs >= since }.groupBy { it.track.videoId }
            .entries.sortedByDescending { e -> e.value.sumOf { it.listenedMs } }
            .map { it.value.first().track }.take(max)
    }

    /** Artists you've listened to the longest over the last [days] days (name, with an id when known). */
    fun topArtists(days: Int = 60, max: Int = 8): List<Pair<String, String?>> {
        val since = System.currentTimeMillis() - days * 86_400_000L
        return (_history.value.filter { it.atMs >= since }.map { it.track to it.listenedMs } + _liked.value.map { it to 60_000L })
            .filter { it.first.primaryArtist.isNotEmpty() }
            .groupBy { it.first.primaryArtist.lowercase() }
            .entries.sortedByDescending { e -> e.value.sumOf { it.second } }
            .map { e -> e.value.first().first.primaryArtist to e.value.firstNotNullOfOrNull { it.first.artistId } }
            .take(max)
    }

    data class Stats(val songs: Int, val hours: Double, val plays: Int, val sinceMs: Long?, val onRepeat: String?)

    fun stats(): Stats {
        val h = _history.value
        val month = System.currentTimeMillis() - 30 * 86_400_000L
        val top = h.filter { it.atMs >= month }.groupBy { it.track.primaryArtist }
            .maxByOrNull { e -> e.value.sumOf { it.listenedMs } }?.key?.takeIf { it.isNotEmpty() }
        return Stats(
            songs = h.map { it.track.videoId }.toSet().size,
            hours = h.sumOf { it.listenedMs } / 3_600_000.0,
            plays = h.size,
            sinceMs = h.lastOrNull()?.atMs,
            onRepeat = top,
        )
    }

    // ---------------------------------------------------------------- Home cache

    fun loadHome(): Pair<Long, List<HomeSection>> = try {
        val o = JSONObject(homeFile.readText())
        o.optLong("at") to o.getJSONArray("s").objects().map { HomeSection.fromJson(it) }
    } catch (_: Exception) { 0L to emptyList() }

    fun saveHome(sections: List<HomeSection>) {
        try {
            homeFile.writeText(JSONObject().put("at", System.currentTimeMillis())
                .put("s", JSONArray().also { a -> sections.forEach { a.put(it.toJson()) } }).toString())
        } catch (_: Exception) { /* shown anyway */ }
    }

    // ---------------------------------------------------------------- storage

    private fun load() {
        try {
            val o = JSONObject(file.readText())
            _liked.value = o.optJSONArray("liked")?.objects()?.map { Track.fromJson(it) } ?: emptyList()
            _saved.value = o.optJSONArray("saved")?.objects()?.map { HomeItem.fromJson(it) } ?: emptyList()
            _playlists.value = o.optJSONArray("playlists")?.objects()?.map { UserPlaylist.fromJson(it) } ?: emptyList()
            _history.value = o.optJSONArray("history")?.objects()?.map {
                Listen(Track.fromJson(it.getJSONObject("t")), it.optLong("at"), it.optLong("ms"))
            } ?: emptyList()
        } catch (_: Exception) { /* first run */ }
    }

    @Synchronized
    private fun save() {
        val o = JSONObject()
            .put("liked", JSONArray().also { a -> _liked.value.forEach { a.put(it.toJson()) } })
            .put("saved", JSONArray().also { a -> _saved.value.forEach { a.put(it.toJson()) } })
            .put("playlists", JSONArray().also { a -> _playlists.value.forEach { a.put(it.toJson()) } })
            .put("history", JSONArray().also { a -> _history.value.forEach { a.put(JSONObject().put("t", it.track.toJson()).put("at", it.atMs).put("ms", it.listenedMs)) } })
        try {
            val tmp = File(file.parentFile, "library.json.tmp")
            tmp.writeText(o.toString())
            java.nio.file.Files.move(tmp.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE)
        } catch (_: Exception) { /* kept in memory */ }
    }
}
