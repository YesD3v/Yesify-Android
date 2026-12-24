// SPDX-FileCopyrightText: 2026 YesD3v
// SPDX-License-Identifier: GPL-3.0-only

package com.yesd3v.yesify.update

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
}
