package com.yesd3v.yesify.data

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Talks to YouTube Music and YouTube for real (needs internet): search finds songs, radio finds more,
 * and NewPipe Extractor gives an audio link that actually serves bytes.
 * Run with `gradlew testDebugUnitTest`.
 */
class LiveSmokeTest {

    @Test
    fun searchRadioAndStream() = runBlocking {
        val music = YouTubeMusic()
        val songs = music.searchSongs("Daft Punk Get Lucky")
        println("search: ${songs.size} songs; first: ${songs.first()}")
        assertTrue("search found nothing", songs.isNotEmpty())
        val first = songs.first()
        assertTrue(first.title.isNotBlank() && first.artist.isNotBlank() && first.durationMs > 0)

        val radio = music.radio(first.videoId)
        println("radio: ${radio.size} songs, e.g. ${radio.take(3).map { "${it.artist} - ${it.title}" }}")
        assertTrue("radio found nothing", radio.size > 5)

        val url = StreamResolver.audioUrl(first.videoId)
        println("stream: ${url.take(90)}…")
        val resp = OkHttpClient().newCall(
            Request.Builder().url(url).header("User-Agent", StreamResolver.USER_AGENT).header("Range", "bytes=0-65535").build()
        ).execute()
        resp.use {
            println("range GET: ${it.code}, ${it.header("Content-Type")}, ${it.body.bytes().size} bytes")
            assertEquals(206, it.code)
        }
    }
}
