// SPDX-FileCopyrightText: 2026 YesD3v
// SPDX-License-Identifier: GPL-3.0-only

package com.yesd3v.yesify.data

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

/** Spotify import and offline downloads, for real (needs internet). */
class ImportDownloadTest {
    private val music = YouTubeMusic()
    private val tmp = Files.createTempDirectory("yesify-test").toFile()

    @Test
    fun parseLinks() {
        assertEquals("playlist" to "37i9dQZF1DXcBWIGoYBM5M", Spotify.parseLink("https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M?si=abc"))
        assertEquals("album" to "4m2880jivSbbyEGAKfITCa", Spotify.parseLink("Check this https://open.spotify.com/intl-de/album/4m2880jivSbbyEGAKfITCa"))
        assertEquals("track" to "abc", Spotify.parseLink("spotify:track:abc"))
        assertEquals(null, Spotify.parseLink("daft punk"))
    }

    @Test
    fun albumAndLongPlaylist() = runBlocking {
        val spotify = Spotify(tmp, music)
        val album = spotify.collection("album", "4m2880jivSbbyEGAKfITCa")
        println("album: ${album.name} by ${album.owner}, ${album.tracks.size} songs, image ${album.imageUrl}")
        assertEquals(13, album.tracks.size)

        var progress = 0
        val matched = spotify.match(album.tracks.take(6)) { progress = it }
        matched.forEach { println("  ${it.artist} - ${it.title} [${it.videoId}] ${it.durationMs / 1000}s") }
        assertEquals(6, progress)
        assertTrue("matched only ${matched.size}/6", matched.size >= 5)

        // A playlist over 100 songs needs the backend for the rest.
        val big = spotify.collection("playlist", "37i9dQZF1DX5Ejj0EkURtP")
        println("playlist: ${big.name}, ${big.tracks.size} songs; #120: ${big.tracks.getOrNull(119)}")
        assertTrue(big.tracks.size >= 50)
    }

    @Test
    fun downloadOneSong() = runBlocking {
        Downloads.init(tmp)
        val song = music.searchSongs("Daft Punk Get Lucky").first()
        Downloads.download(listOf(song))
        withTimeout(90_000) { while (!Downloads.isDownloaded(song.videoId)) delay(200) }
        val f = Downloads.file(song.videoId)!!
        println("downloaded ${song.title}: ${f.length() / 1024} KB")
        assertTrue(f.length() > 500_000)
        Downloads.remove(listOf(song.videoId))
        assertTrue(Downloads.file(song.videoId) == null)
    }
}
