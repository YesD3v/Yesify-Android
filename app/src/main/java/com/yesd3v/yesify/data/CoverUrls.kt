// SPDX-FileCopyrightText: 2026 YesD3v
// SPDX-License-Identifier: GPL-3.0-only

package com.yesd3v.yesify.data

import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Addresses of the covers Yesify draws itself (see ui/DotCovers.kt), usable anywhere a cover's web address
 * is: a mix's (its picture as dots in one color, with its name), a chart's (one of its top songs, redrawn
 * every day), a playlist YouTube made (a pattern of its own), and a genre's card (a picture of the genre).
 * The desktop app's MixCovers addresses.
 */
object CoverUrls {
    const val SCHEME = "yesify-cover:"

    /** [text]: the letters on it ("MIX|1": parts at the left and right edges; "ON\nREPEAT": lines). */
    fun mix(text: String, picture: String?, hue: Int? = null) =
        build("mix", "t" to text, "s" to picture, "h" to hue?.toString())

    fun chart(id: String, title: String) = build("chart", "id" to id, "t" to title)
    fun list(id: String, title: String) = build("list", "id" to id, "t" to title)
    fun genre(title: String) = build("genre", "t" to title)

    fun isOwn(url: String?) = url?.startsWith(SCHEME) == true

    /** A genre card is wider than tall. */
    fun isGenre(url: String?) = url?.startsWith(SCHEME + "genre") == true

    /** Yesify's own cover for a playlist YouTube itself made (its charts, moods and genres); null for anyone else's. */
    fun ownCover(id: String?, title: String, by: String): String? {
        if (id.isNullOrEmpty() || title.isEmpty()) return null
        val chart = "YouTube Charts" in by || id.startsWith("VLPL4fGSI1pDJn") // the charts channel's lists
        return if (chart || id.startsWith("VLRDCLAK") || "YouTube Music" in by) (if (chart) chart(id, title) else list(id, title)) else null
    }

    /** The kind ("mix", "chart"...) and the values of an address. */
    fun parse(url: String): Pair<String, Map<String, String>> {
        val rest = url.removePrefix(SCHEME)
        val kind = rest.substringBefore('?')
        val values = rest.substringAfter('?', "").split('&').filter { '=' in it }
            .associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8") }
        return kind to values
    }

    private fun build(kind: String, vararg values: Pair<String, String?>) = SCHEME + kind + "?" +
        values.filter { it.second != null }.joinToString("&") { (k, v) -> k + "=" + URLEncoder.encode(v, "UTF-8") }
}
