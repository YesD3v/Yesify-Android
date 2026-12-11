// SPDX-FileCopyrightText: 2026 YesD3v
// SPDX-License-Identifier: GPL-3.0-only

package com.yesd3v.yesify.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class PlaylistsTest {
    private val song = Track("abc123", "Song", "Artist", imageUrl = "https://img/1")
    private val other = Track("def456", "Other", "Someone")

    @Test
    fun entriesAreOneThing() {
        // A song tile from a row of 3 adds just that song.
        val tile = HomeItem(ItemKind.Track, "Other", tracks = listOf(song, other, song), index = 1)
        val e = tile.asEntry()
        assertEquals(listOf(other), e.tracks)
        assertEquals(0, e.index)
        assertEquals("t:def456", e.entryKey)

        // A mix goes in as its radio, keeping the songs it has now.
        val mix = HomeItem(ItemKind.Mix, "Daily Mix 1", "A, B", id = "abc123", tracks = listOf(song, other)).asEntry()
        assertEquals(ItemKind.Radio, mix.kind)
        assertEquals("m:abc123:", mix.id)
        assertEquals(listOf(song, other), mix.tracks)
        // A radio with its songs keeps them when added somewhere else.
        assertEquals(listOf(song, other), mix.asEntry().tracks)

        // Albums by id, without songs; imported playlists keep theirs.
        assertNull(HomeItem(ItemKind.Album, "LP", id = "MPRE1", tracks = listOf(song)).asEntry().tracks)
        assertEquals(1, HomeItem(ItemKind.Playlist, "From Spotify", id = "sp:xyz", tracks = listOf(song)).asEntry().tracks?.size)

        assertEquals("m:abc123:", Radios.song(song).id)
        assertEquals("a:UC1", Radios.artist(HomeItem(ItemKind.Artist, "Band", id = "UC1")).id)
    }

    @Test
    fun makeFillReorderDeleteAndReload() {
        val dir = Files.createTempDirectory("yesify-pl").toFile()
        try {
            val lib = Library(dir)
            val road = lib.createPlaylist("Road trip")
            val chill = lib.createPlaylist("  ")
            assertEquals("My playlist", chill.name)
            assertEquals(listOf(chill.id, road.id), lib.playlists.value.map { it.id }) // newest first
            assertTrue(UserPlaylist.isOwn(road.id))

            assertTrue(lib.addTo(road.id, song.asEntry()))
            assertFalse(lib.addTo(road.id, song.asEntry())) // already there
            assertTrue(lib.addTo(road.id, Radios.song(other)))
            assertTrue(lib.addTo(road.id, HomeItem(ItemKind.Album, "LP", "Band", id = "MPRE1")))
            assertTrue(lib.addTo(road.id, HomeItem(ItemKind.Playlist, chill.name, id = chill.id)))
            assertFalse(lib.addTo(road.id, HomeItem(ItemKind.Playlist, "itself", id = road.id)))
            assertEquals(listOf(ItemKind.Track, ItemKind.Radio, ItemKind.Album, ItemKind.Playlist), lib.playlist(road.id)!!.entries.map { it.kind })

            lib.moveEntry(road.id, 2, 0)
            assertEquals(ItemKind.Album, lib.playlist(road.id)!!.entries[0].kind)
            lib.removeEntry(road.id, 1) // the song
            lib.renamePlaylist(road.id, "Summer road trip")

            // Survives a restart.
            val again = Library(dir)
            val pl = again.playlist(road.id)!!
            assertEquals("Summer road trip", pl.name)
            assertEquals(listOf(ItemKind.Album, ItemKind.Radio, ItemKind.Playlist), pl.entries.map { it.kind })
            assertEquals("m:def456:", pl.entries[1].id)

            // A radio's songs refreshed in place.
            val radio = pl.entries[1]
            again.updateEntry(road.id, radio.entryKey, radio.copy(tracks = listOf(song, other)))
            assertEquals(2, again.playlist(road.id)!!.entries[1].tracks?.size)

            // Deleting a playlist also takes it out of the ones it was added to.
            again.deletePlaylist(chill.id)
            assertNull(again.playlist(chill.id))
            assertEquals(listOf(ItemKind.Album, ItemKind.Radio), again.playlist(road.id)!!.entries.map { it.kind })
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun addToSavedAndImported() {
        val dir = Files.createTempDirectory("yesify-saved").toFile()
        try {
            val lib = Library(dir)
            lib.addImported(HomeItem(ItemKind.Playlist, "From Spotify", id = "sp:pl1", tracks = listOf(song)))
            lib.toggleSave(HomeItem(ItemKind.Playlist, "YouTube list", id = "VLPL1"))
            lib.toggleSave(HomeItem(ItemKind.Album, "An album", id = "MPRE1"))

            // Imported: songs go in with its own, once each.
            assertEquals(listOf(other), lib.appendToSaved("sp:pl1", listOf(song, other, other)))
            assertEquals(emptyList<Track>(), lib.appendToSaved("sp:pl1", listOf(other)))
            // YouTube Music: kept as yours.
            assertEquals(listOf(song, other), lib.appendToSaved("VLPL1", listOf(song, other)))
            // Albums aren't lists you add to.
            assertEquals(emptyList<Track>(), lib.appendToSaved("MPRE1", listOf(song)))

            lib.removeFromSaved("sp:pl1", song.videoId)
            val again = Library(dir)
            assertEquals(listOf(other), again.saved.value.first { it.id == "sp:pl1" }.tracks)
            assertEquals(listOf(song, other), again.saved.value.first { it.id == "VLPL1" }.tracks)
        } finally {
            dir.deleteRecursively()
        }
    }
}
