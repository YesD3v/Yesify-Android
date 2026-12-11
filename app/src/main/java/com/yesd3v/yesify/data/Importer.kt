// SPDX-FileCopyrightText: 2026 YesD3v
// SPDX-License-Identifier: GPL-3.0-only

package com.yesd3v.yesify.data

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.yesd3v.yesify.playback.ImportService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/** An import in progress. [key] is "kind:id" of the Spotify link. */
data class ImportJob(
    val key: String,
    val kind: String,
    val name: String? = null,
    val stage: String = "Reading from Spotify…",
    val done: Int = 0,
    val total: Int = 0,
)

sealed interface ImportResult {
    val key: String
    /** A playlist or album now in the Library. */
    data class Saved(override val key: String, val item: HomeItem, val missing: Int) : ImportResult
    /** A single song: it's played rather than saved. */
    data class Song(override val key: String, val track: Track) : ImportResult
    data class Failed(override val key: String, val name: String?, val message: String) : ImportResult
}

/**
 * Runs Spotify imports for the whole app, not for a screen: they carry on with the import sheet
 * closed, in another app, or with Yesify swiped away (a small foreground service keeps them alive and
 * shows their progress). When one finishes, [ImportService] posts a notification.
 */
object Importer {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val running = ConcurrentHashMap<String, Job>()
    private lateinit var app: Context
    private lateinit var library: Library
    private lateinit var spotify: Spotify

    private val _jobs = MutableStateFlow<List<ImportJob>>(emptyList())
    val jobs: StateFlow<List<ImportJob>> = _jobs

    private val _results = MutableSharedFlow<ImportResult>(extraBufferCapacity = 16)
    val results: SharedFlow<ImportResult> = _results

    @Synchronized
    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        library = Library.get(app.filesDir)
        spotify = Spotify(app.filesDir, YouTubeMusic())
    }

    /** Starts importing a Spotify link (an import of the same link already running just carries on). Returns its key. */
    fun start(kind: String, id: String): String {
        val key = "$kind:$id"
        if (running.containsKey(key)) return key
        _jobs.update { it + ImportJob(key, kind) }
        running[key] = scope.launch {
            var name: String? = null
            try {
                val c = spotify.collection(kind, id)
                name = c.name
                if (c.tracks.isEmpty()) error("That $kind has no songs.")
                edit(key) { it.copy(name = c.name, stage = "Finding songs on YouTube Music…", total = c.tracks.size) }
                val songs = spotify.match(c.tracks) { n -> edit(key) { it.copy(done = n) } }
                if (songs.isEmpty()) error("Couldn't find any of its songs on YouTube Music.")
                if (kind == "track") {
                    _results.emit(ImportResult.Song(key, songs[0]))
                } else {
                    val missing = c.tracks.size - songs.size
                    val item = HomeItem(
                        if (kind == "album") ItemKind.Album else ItemKind.Playlist, c.name,
                        listOf(c.owner, "${songs.size} songs", if (missing > 0) "$missing not found" else null)
                            .filter { !it.isNullOrEmpty() }.joinToString(" · "),
                        id = "sp:$kind:$id", imageUrl = c.imageUrl ?: songs.first().imageUrl, tracks = songs,
                    )
                    library.addImported(item)
                    ImportResult.Saved(key, item, missing).let { ImportService.notifyResult(app, it); _results.emit(it) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ImportResult.Failed(key, name, e.message ?: "Import failed").let { ImportService.notifyResult(app, it); _results.emit(it) }
            } finally {
                running.remove(key)
                _jobs.update { l -> l.filter { it.key != key } }
            }
        }
        // Keeps the import going (and its progress showing) while Yesify is in the background.
        if (kind != "track") ContextCompat.startForegroundService(app, Intent(app, ImportService::class.java))
        return key
    }

    fun cancel(key: String) { running.remove(key)?.cancel() }

    private fun edit(key: String, f: (ImportJob) -> ImportJob) = _jobs.update { l -> l.map { if (it.key == key) f(it) else it } }
}
