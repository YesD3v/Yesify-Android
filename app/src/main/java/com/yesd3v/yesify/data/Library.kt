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

    // ---------------------------------------------------------------- listening history

    /** A play counts once it's been listened to for a bit (skips right away aren't plays). */
    fun recordListen(track: Track, listenedMs: Long) {
        if (listenedMs < 10_000) return
        _history.value = (listOf(Listen(track, System.currentTimeMillis(), listenedMs)) + _history.value).take(2000)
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
            .put("history", JSONArray().also { a -> _history.value.forEach { a.put(JSONObject().put("t", it.track.toJson()).put("at", it.atMs).put("ms", it.listenedMs)) } })
        try {
            val tmp = File(file.parentFile, "library.json.tmp")
            tmp.writeText(o.toString())
            tmp.renameTo(file)
        } catch (_: Exception) { /* kept in memory */ }
    }
}
