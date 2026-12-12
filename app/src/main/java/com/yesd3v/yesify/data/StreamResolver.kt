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
import org.schabi.newpipe.extractor.stream.StreamInfo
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

    /** Blocking: call off the main thread (ExoPlayer's loader thread does). */
    fun audioUrl(videoId: String): String {
        val now = System.currentTimeMillis()
        cache[videoId]?.let { if (now - it.at < LINK_LIFE_MS) return it.url }
        ensureInit()
        val info = StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=$videoId")
        val best = pickAudio(info.audioStreams)
            ?: error("No audio stream for $videoId")
        cache[videoId] = Cached(best.content, now)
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
