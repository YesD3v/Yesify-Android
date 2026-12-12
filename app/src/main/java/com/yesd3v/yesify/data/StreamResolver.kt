// SPDX-FileCopyrightText: 2026 YesD3v
// SPDX-License-Identifier: GPL-3.0-only

package com.yesd3v.yesify.data

import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Finds a playable audio URL for a YouTube video id, through NewPipe Extractor (the Android
 * counterpart of YoutubeExplode on desktop). Links last a few hours, so they're cached like the
 * desktop app's `StreamAsync`.
 */
object StreamResolver {
    const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0"
    private const val LINK_LIFE_MS = 4L * 60 * 60 * 1000

    private data class Cached(val url: String, val at: Long)
    private val cache = ConcurrentHashMap<String, Cached>()

    @Volatile private var initialized = false

    private fun ensureInit() {
        if (initialized) return
        synchronized(this) {
            if (!initialized) {
                NewPipe.init(OkHttpDownloader(OkHttpClient.Builder().readTimeout(30, TimeUnit.SECONDS).build()))
                initialized = true
            }
        }
    }

    /** Lookups running now, shared so a song that's being warmed isn't looked up twice when it's played. */
    private val pending = ConcurrentHashMap<String, java.util.concurrent.CompletableFuture<String>>()
    /** Warming runs two lookups at most; more would slow the one you actually tap. */
    private val warmer = java.util.concurrent.Executors.newFixedThreadPool(2) { r -> Thread(r, "yesify-warm").apply { isDaemon = true; priority = Thread.MIN_PRIORITY + 1 } }
    private val warming = java.util.concurrent.atomic.AtomicInteger()

    /** Blocking: call off the main thread (ExoPlayer's loader thread does). */
    fun audioUrl(videoId: String): String {
        cached(videoId)?.let { return it }
        val mine = java.util.concurrent.CompletableFuture<String>()
        val running = pending.putIfAbsent(videoId, mine)
        if (running != null) {
            try { return running.get(45, TimeUnit.SECONDS) } catch (e: java.util.concurrent.ExecutionException) { throw e.cause ?: e }
        }
        try {
            val url = lookUp(videoId)
            mine.complete(url)
            return url
        } catch (e: Throwable) {
            mine.completeExceptionally(e)
            throw e
        } finally {
            pending.remove(videoId, mine)
        }
    }

    /**
     * Gets a song ready to start at once, like the desktop's Warm: looks its audio link up in the background
     * (the likely next tap: the next song in the queue, the first song of a list you opened, a song you're
     * pressing). Does nothing if it's downloaded, already known, already being looked up, or two lookups are
     * running already.
     */
    fun warm(videoId: String?) {
        if (videoId == null || Downloads.isDownloaded(videoId) || cached(videoId) != null || pending.containsKey(videoId)) return
        if (warming.incrementAndGet() > 2) { warming.decrementAndGet(); return }
        warmer.execute {
            try { audioUrl(videoId) } catch (_: Throwable) { /* best effort: playing it will say why */ }
            finally { warming.decrementAndGet() }
        }
    }

    private fun cached(videoId: String): String? =
        cache[videoId]?.takeIf { System.currentTimeMillis() - it.at < LINK_LIFE_MS }?.url

    private fun lookUp(videoId: String): String {
        ensureInit()
        val started = System.currentTimeMillis()
        // Only the audio links: StreamInfo.getInfo also parses related videos, comments' dates and more that
        // Yesify never uses (and the pinned extractor build ships without its time-ago patterns).
        val extractor = ServiceList.YouTube.getStreamExtractor("https://www.youtube.com/watch?v=$videoId")
        extractor.fetchPage()
        val best = pickAudio(extractor.audioStreams)
            ?: error("No audio stream for $videoId")
        android.util.Log.d("Yesify", "audio link for $videoId in ${System.currentTimeMillis() - started} ms")
        cache[videoId] = Cached(best.content, System.currentTimeMillis())
        if (cache.size > 300) cache.entries.removeIf { System.currentTimeMillis() - it.value.at > LINK_LIFE_MS }
        return best.content
    }

    fun forget(videoId: String) { cache.remove(videoId) }

    /** True when YouTube itself says the song can't be played (not out yet here, removed, private...). */
    fun isGone(e: Throwable): Boolean = generateSequence(e) { it.cause }.any { it is ContentNotAvailableException }

    /** Why a song couldn't play, short enough for a toast. */
    fun reason(e: Throwable): String {
        val chain = generateSequence(e) { it.cause }.toList()
        chain.firstOrNull { it is ReCaptchaException }?.let { return "YouTube is asking this connection to prove it isn't a bot. Try again later or on another network" }
        chain.firstOrNull { it is java.net.UnknownHostException || it is java.net.ConnectException }?.let { return "no internet connection" }
        chain.firstOrNull { it is java.net.SocketTimeoutException }?.let { return "the connection timed out" }
        chain.firstOrNull { it is ContentNotAvailableException }?.let { c ->
            // NewPipe wraps YouTube's words: Got error ERROR: "This video is unavailable"
            val raw = c.message?.lineSequence()?.firstOrNull()?.trim().orEmpty()
            val m = Regex("\"(.+)\"").find(raw)?.groupValues?.get(1) ?: raw
            return if (m.isNotEmpty() && m.length < 120) "YouTube says: $m" else "YouTube won't play it here (it may not be out yet in your country)"
        }
        chain.firstNotNullOfOrNull { (it as? androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException)?.responseCode }
            ?.let { return "YouTube refused it ($it)" }
        if (chain.any { it is NoSuchElementException || it.message?.startsWith("No audio stream") == true }) return "YouTube has no audio for it"
        return chain.firstNotNullOfOrNull { it.message?.lineSequence()?.firstOrNull()?.take(100) } ?: "unknown error"
    }

    /** Highest bitrate progressive audio, original language track first (dubbed tracks exist). */
    private fun pickAudio(streams: List<AudioStream>): AudioStream? =
        streams.filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
            .sortedWith(compareByDescending<AudioStream> { it.audioTrackType?.name.let { t -> t == null || t == "ORIGINAL" } }
                .thenByDescending { it.averageBitrate.takeIf { b -> b > 0 } ?: it.bitrate })
            .firstOrNull()

    private class OkHttpDownloader(private val client: OkHttpClient) : Downloader() {
        override fun execute(request: Request): Response {
            val body = request.dataToSend()?.toRequestBody()
            val builder = okhttp3.Request.Builder()
                .url(request.url())
                .method(request.httpMethod(), body)
                .header("User-Agent", USER_AGENT)
            request.headers().forEach { (name, values) ->
                builder.removeHeader(name)
                values.forEach { builder.addHeader(name, it) }
            }
            client.newCall(builder.build()).execute().use { resp ->
                if (resp.code == 429) throw ReCaptchaException("reCaptcha challenge requested", request.url())
                return Response(
                    resp.code,
                    resp.message,
                    resp.headers.toMultimap(),
                    resp.body.string(),
                    resp.request.url.toString(),
                )
            }
        }
    }
}
