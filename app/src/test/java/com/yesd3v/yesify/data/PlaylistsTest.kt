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

        // A mix is kept as its radio, so it's fresh each time.
        val mix = HomeItem(ItemKind.Mix, "Daily Mix 1", "A, B", id = "abc123", tracks = listOf(song, other)).asEntry()
        assertEquals(ItemKind.Radio, mix.kind)
        assertEquals("m:abc123:", mix.id)
        assertNull(mix.tracks)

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

            // Deleting a playlist also takes it out of the ones it was added to.
            again.deletePlaylist(chill.id)
            assertNull(again.playlist(chill.id))
            assertEquals(listOf(ItemKind.Album, ItemKind.Radio), again.playlist(road.id)!!.entries.map { it.kind })
        } finally {
            dir.deleteRecursively()
        }
    }
}
