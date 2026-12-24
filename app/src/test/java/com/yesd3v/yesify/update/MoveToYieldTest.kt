// SPDX-FileCopyrightText: 2026 YesD3v
// SPDX-License-Identifier: GPL-3.0-only

package com.yesd3v.yesify.update

import com.yesd3v.yesify.data.Track
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MoveToYieldTest {
    private fun release(vararg assets: String) = JSONObject("""{"tag_name":"v2026.12.24","assets":[${assets.joinToString(",")}]}""")
    private fun asset(name: String, digest: String? = "sha256:ABCDEF") =
        """{"name":"$name","size":3400000,"browser_download_url":"https://github.com/YesD3v/x/releases/download/v2026.12.24/$name"${if (digest != null) ""","digest":"$digest"""" else ""}}"""

    @Test fun findsYieldNextToThisAppsOwnFile() {
        val a = MoveToYield.read(release(asset("Yesify.apk"), asset("Yield.apk")))!!
        assertEquals("2026.12.24", a.version)
        assertEquals("https://github.com/YesD3v/x/releases/download/v2026.12.24/Yield.apk", a.url)
        assertEquals(3_400_000L, a.size)
        assertEquals("abcdef", a.sha256)
    }

    @Test fun saysNothingWithoutIt() {
        assertNull(MoveToYield.read(release(asset("Yesify.apk"))))
        assertNull(MoveToYield.read(release(asset("Yield.exe"), asset("Yield.AppImage"))))
        assertNull(MoveToYield.read(release()))
        assertNull(MoveToYield.read(JSONObject("{}")))
    }

    @Test fun doesWithoutADigest() = assertNull(MoveToYield.read(release(asset("Yield.apk", null)))!!.sha256)

    @Test fun everythingIsPacked() {
        val file = java.io.File.createTempFile("song", ".audio").apply { writeText("12345"); deleteOnExit() }
        val song = Track("aaaaaaaaaaa", "Flashing Lights", "Kanye West, Dwele", "Graduation", 237_000)
        val library = JSONObject().put("liked", org.json.JSONArray().put(song.toJson()))
        val all = MoveToYield.pack(library, listOf(song to file), setOf("aaaaaaaaaaa", "kanyewest|flashinglights"), setOf("Artist:UCx")) { "content://x.library/songs/${it.name}" }!!
        assertEquals("Flashing Lights", all.getJSONArray("liked").getJSONObject(0).getString("t"))
        val d = all.getJSONArray("downloads").getJSONObject(0)
        assertEquals(listOf("aaaaaaaaaaa", "content://x.library/songs/${file.name}", 5L), listOf(d.getJSONObject("t").getString("v"), d.getString("u"), d.getLong("n")))
        val s = all.getJSONObject("settings")
        assertEquals(listOf("glass", "cover", 0.5, false, 5), listOf(s.getString("look"), s.getString("colorMode"), s.getDouble("brightness"), s.getBoolean("eq"), s.getJSONArray("gains").length()))
        assertEquals(2, all.getJSONArray("hiddenSongs").length())
        assertEquals("Artist:UCx", all.getJSONArray("hiddenItems").getString(0))
    }

    @Test fun nothingOfYoursIsNothing() = assertNull(MoveToYield.pack(JSONObject(), emptyList(), setOf("aaaaaaaaaaa"), emptySet()) { "" })
}
