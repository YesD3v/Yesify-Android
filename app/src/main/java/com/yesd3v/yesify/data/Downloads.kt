// SPDX-FileCopyrightText: 2026 YesD3v
// SPDX-License-Identifier: GPL-3.0-only

package com.yesd3v.yesify.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Songs saved on the phone to play offline. Each is the same audio the player streams, written to the
 * app's own folder (`files/downloads/<videoId>.audio`), with an index of the songs so the Library can
 * list them without the internet. Shared by the UI and the playback service, which plays the file
 * instead of streaming whenever there is one.
 */
object Downloads {
    private lateinit var dir: File
    private val index get() = File(dir, "index.json")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val gate = Semaphore(2)
    private val jobs = ConcurrentHashMap<String, Job>()
    private val http = OkHttpClient.Builder().readTimeout(30, TimeUnit.SECONDS).build()
    private const val CHUNK = 1L shl 20 // YouTube throttles one long request; 1 MB ranges come at full speed

    private val _tracks = MutableStateFlow<List<Track>>(emptyList())
    /** Downloaded songs, newest first. */
    val tracks: StateFlow<List<Track>> = _tracks

    /** Ids of the downloaded songs, for quick checks in lists. */
    val ids: StateFlow<Set<String>> = _tracks.map { l -> l.mapTo(HashSet()) { it.videoId } as Set<String> }
        .stateIn(scope, SharingStarted.Eagerly, emptySet())

    private val _progress = MutableStateFlow<Map<String, Float>>(emptyMap())
    /** Songs being downloaded: 0..1 once started, 0 while waiting their turn. */
    val progress: StateFlow<Map<String, Float>> = _progress

    @Synchronized
    fun init(filesDir: File) {
        if (::dir.isInitialized) return
        dir = File(filesDir, "downloads").apply { mkdirs() }
        _tracks.value = runCatching {
            JSONArray(index.readText()).objects().map { Track.fromJson(it) }.filter { file(it.videoId) != null }
        }.getOrDefault(emptyList())
        dir.listFiles { f -> f.name.endsWith(".part") }?.forEach { it.delete() }
    }

    /** The downloaded audio of a song, or null. */
    fun file(videoId: String): File? = File(dir, "$videoId.audio").takeIf { it.isFile && it.length() > 0 }

    fun isDownloaded(videoId: String) = _tracks.value.any { it.videoId == videoId }

    /** Downloads the songs not on the phone yet, two at a time. */
    fun download(songs: List<Track>) {
        for (t in songs.distinctBy { it.videoId }) {
            if (isDownloaded(t.videoId) || jobs.containsKey(t.videoId)) continue
            _progress.update { it + (t.videoId to 0f) }
            jobs[t.videoId] = scope.launch {
                try {
                    gate.withPermit { fetch(t) }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Couldn't get it this time (offline, or YouTube refused): it can simply be tried again.
                } finally {
                    jobs.remove(t.videoId)
                    _progress.update { it - t.videoId }
                }
            }
        }
    }

    /** Removes songs from the phone (and stops any still downloading). */
    fun remove(videoIds: Collection<String>) {
        val ids = videoIds.toSet()
        ids.forEach { jobs.remove(it)?.cancel() }
        _tracks.update { l -> l.filter { it.videoId !in ids } }
        _progress.update { it - ids }
        ids.forEach { File(dir, "$it.audio").delete(); File(dir, "$it.part").delete() }
        saveIndex()
    }

    /** Space the downloads take, in bytes. */
    fun bytes(): Long = dir.listFiles()?.sumOf { it.length() } ?: 0

    private suspend fun fetch(t: Track) {
        val url = StreamResolver.audioUrl(t.videoId)
        val part = File(dir, "${t.videoId}.part")
        RandomAccessFile(part, "rw").use { out ->
            out.setLength(0)
            var pos = 0L
            var total = -1L
            while (total < 0 || pos < total) {
                kotlin.coroutines.coroutineContext.ensureActive()
                val end = pos + CHUNK - 1
                val req = Request.Builder().url(url).header("User-Agent", StreamResolver.USER_AGENT).header("Range", "bytes=$pos-$end").build()
                http.newCall(req).execute().use { r ->
                    if (r.code == 403) StreamResolver.forget(t.videoId)
                    if (!r.isSuccessful) error("HTTP ${r.code}")
                    // "bytes 0-1048575/4234567": the total is after the slash. A server that ignores ranges sends it all.
                    total = r.header("Content-Range")?.substringAfter('/')?.toLongOrNull()
                        ?: if (r.code == 200) r.body.contentLength().takeIf { it > 0 } ?: Long.MAX_VALUE else error("No length")
                    val src = r.body.byteStream()
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = src.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        pos += n
                        if (total != Long.MAX_VALUE) _progress.update { it + (t.videoId to pos.toFloat() / total) }
                    }
                    if (r.code == 200) total = pos // the whole file came in one go
                }
            }
        }
        if (!part.renameTo(File(dir, "${t.videoId}.audio"))) error("Couldn't save ${t.title}")
        _tracks.update { l -> listOf(t) + l.filter { it.videoId != t.videoId } }
        saveIndex()
    }

    @Synchronized
    private fun saveIndex() {
        runCatching {
            val tmp = File(dir, "index.json.tmp")
            tmp.writeText(JSONArray().also { a -> _tracks.value.forEach { a.put(it.toJson()) } }.toString())
            tmp.renameTo(index)
        }
    }

}
