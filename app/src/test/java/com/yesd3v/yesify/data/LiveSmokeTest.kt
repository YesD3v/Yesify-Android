// SPDX-FileCopyrightText: 2026 YesD3v
// SPDX-License-Identifier: GPL-3.0-only

package com.yesd3v.yesify.data

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Talks to YouTube Music, YouTube, NetEase and LRCLIB for real (needs internet).
 * Run with `gradlew testDebugUnitTest`.
 */
class LiveSmokeTest {
    private val music = YouTubeMusic()

    @Test
    fun searchRadioAndStream() = runBlocking {
        val songs = music.searchSongs("Daft Punk Get Lucky")
        println("search: ${songs.size} songs; first: ${songs.first()}")
        assertTrue("search found nothing", songs.isNotEmpty())
        val first = songs.first()
        assertTrue(first.title.isNotBlank() && first.artist.isNotBlank() && first.durationMs > 0)

        val radio = music.radio(first.videoId)
        println("radio: ${radio.size} songs, e.g. ${radio.take(3).map { "${it.artist} - ${it.title}" }}")
        assertTrue("radio found nothing", radio.size > 5)

        val url = StreamResolver.audioUrl(first.videoId)
        val resp = OkHttpClient().newCall(
            Request.Builder().url(url).header("User-Agent", StreamResolver.USER_AGENT).header("Range", "bytes=0-65535").build()
        ).execute()
        resp.use {
            println("range GET: ${it.code}, ${it.header("Content-Type")}, ${it.body.bytes().size} bytes")
            assertEquals(206, it.code)
        }
    }

    @Test
    fun searchAllExploreAndPages() = runBlocking {
        val all = music.searchAll("Kanye West")
        println("searchAll: ${all.songs.size} songs, ${all.artists.size} artists, ${all.albums.size} albums, ${all.playlists.size} playlists, ${all.communityPlaylists.size} community")
        assertTrue(all.artists.isNotEmpty() && all.albums.isNotEmpty())

        val artist = music.artist(all.artists.first().id!!)
        println("artist: ${artist.title} · ${artist.subtitle} · ${artist.songs.size} songs · sections ${artist.sections.map { "${it.title}(${it.items.size})" }}")
        assertTrue(artist.songs.isNotEmpty() && artist.sections.isNotEmpty())

        val album = music.album(all.albums.first().id!!)
        println("album: ${album.title} · ${album.subtitle} · ${album.songs.size} songs, first ${album.songs.firstOrNull()}")
        assertTrue(album.songs.isNotEmpty())

        val playlist = music.playlist(all.playlists.first().id!!)
        println("playlist: ${playlist.title} · ${playlist.songs.size} songs")
        assertTrue(playlist.songs.isNotEmpty())

        val explore = music.explore()
        println("explore: ${explore.map { "${it.title}(${it.items.size}${if (it.asList) ",list" else ""}${if (it.asChips) ",chips" else ""})" }}")
        assertTrue(explore.size >= 3)

        val moods = music.moodsAndGenres()
        println("moods: ${moods.map { "${it.title}(${it.items.size})" }}")
        val genre = moods.first().items.first()
        val page = music.browse(genre.id!!, genre.params, genre.title)
        println("genre ${genre.title}: ${page.sections.map { "${it.title}(${it.items.size})" }}")
        assertTrue(page.sections.isNotEmpty())
    }

    @Test
    fun lyrics() = runBlocking {
        val track = music.searchSongs("Daft Punk Get Lucky").first()
        val lines = Lyrics().get(track, track.durationMs)
        println("lyrics: ${lines.size} lines, synced=${lines.any { it.timeMs != null }}, wordTimed=${lines.any { it.wordTimed }}")
        lines.filter { !it.isBreak }.take(4).forEach { println("  [${it.timeMs}] ${it.text} ${if (it.background.isNotEmpty()) "(${it.background})" else ""}") }
        assertTrue(lines.size > 10 && lines.any { it.timeMs != null })
    }
}
