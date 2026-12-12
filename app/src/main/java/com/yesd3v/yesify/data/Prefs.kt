// SPDX-FileCopyrightText: 2026 YesD3v
// SPDX-License-Identifier: GPL-3.0-only

package com.yesd3v.yesify.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Settings, kept on the phone: the look (Liquid glass or Halftone, as on desktop), Halftone's accent color,
 * the backdrop's brightness, and what you said you're not interested in.
 */
object Prefs {
    private var sp: SharedPreferences? = null

    private val _look = MutableStateFlow("glass")
    /** "glass" or "halftone". */
    val look: StateFlow<String> = _look

    private val _colorMode = MutableStateFlow("cover")
    /** Halftone's accent: "cover" (the playing song's) or "theme" (a color you pick). */
    val colorMode: StateFlow<String> = _colorMode

    private val _color = MutableStateFlow(DEFAULT_COLOR)
    /** The picked accent, #RRGGBB. */
    val color: StateFlow<String> = _color

    private val _brightness = MutableStateFlow(0.5f)
    /** Liquid glass: how bright the blurred cover behind everything is (0 darkest, 1 brightest). */
    val brightness: StateFlow<Float> = _brightness

    private val _hiddenSongs = MutableStateFlow<Set<String>>(emptySet())
    /** Songs you turned down: video ids and "artist|title" keys (so other uploads of them count too). */
    val hiddenSongs: StateFlow<Set<String>> = _hiddenSongs

    private val _hiddenItems = MutableStateFlow<Set<String>>(emptySet())
    /** Home tiles you turned down ("Kind:id"); an artist's also keeps their songs out of mixes. */
    val hiddenItems: StateFlow<Set<String>> = _hiddenItems

    const val DEFAULT_COLOR = "#DFF5CB"

    /** Halftone's preset colors, the desktop's. */
    val presets = listOf("#DFF5CB", "#FFDE59", "#FFB27A", "#FF7A6B", "#FFA3C4", "#CDB8FF", "#9CCBFF", "#8FEBDD", "#F2F2F0")

    fun init(context: Context) {
        if (sp != null) return
        val p = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        sp = p
        _look.value = p.getString("look", "glass") ?: "glass"
        _colorMode.value = p.getString("colorMode", "cover") ?: "cover"
        _color.value = p.getString("color", DEFAULT_COLOR) ?: DEFAULT_COLOR
        _brightness.value = p.getFloat("brightness", 0.5f)
        _hiddenSongs.value = p.getStringSet("hiddenSongs", emptySet()).orEmpty().toSet()
        _hiddenItems.value = p.getStringSet("hiddenItems", emptySet()).orEmpty().toSet()
    }

    fun setLook(look: String) { _look.value = if (look == "halftone") "halftone" else "glass"; sp?.edit()?.putString("look", _look.value)?.apply() }
    fun setColorMode(mode: String) { _colorMode.value = if (mode == "theme") "theme" else "cover"; sp?.edit()?.putString("colorMode", _colorMode.value)?.apply() }
    fun setColor(hex: String) { _color.value = hex; sp?.edit()?.putString("color", hex)?.apply() }
    fun setBrightness(v: Float) { _brightness.value = v.coerceIn(0f, 1f); sp?.edit()?.putFloat("brightness", _brightness.value)?.apply() }

    // ---------------------------------------------------------------- not interested

    fun titleKey(t: Track) = YouTubeMusic.squash(t.primaryArtist) + "|" + YouTubeMusic.squash(t.title.substringBefore(" (").substringBefore(" - "))

    fun isHidden(t: Track): Boolean {
        val s = _hiddenSongs.value
        if (s.isEmpty() && _hiddenItems.value.isEmpty()) return false
        return t.videoId in s || titleKey(t) in s || artistHidden(t.primaryArtist)
    }

    fun artistHidden(name: String) = name.isNotEmpty() && "artist:" + YouTubeMusic.squash(name) in _hiddenItems.value

    fun isHidden(item: HomeItem): Boolean = when (item.kind) {
        ItemKind.Track -> item.tracks?.getOrNull(item.index)?.let(::isHidden) == true
        ItemKind.Artist -> artistHidden(item.title) || itemKey(item) in _hiddenItems.value
        else -> itemKey(item) in _hiddenItems.value
    }

    fun itemKey(item: HomeItem) = "${item.kind}:${item.id ?: item.title}"

    fun hide(t: Track) {
        _hiddenSongs.value = _hiddenSongs.value + t.videoId + titleKey(t)
        sp?.edit()?.putStringSet("hiddenSongs", _hiddenSongs.value)?.apply()
    }

    fun hide(item: HomeItem) {
        val keys = mutableSetOf(itemKey(item))
        if (item.kind == ItemKind.Artist) keys += "artist:" + YouTubeMusic.squash(item.title)
        _hiddenItems.value = _hiddenItems.value + keys
        sp?.edit()?.putStringSet("hiddenItems", _hiddenItems.value)?.apply()
    }

    /** How many things you turned down (a song counts once, though it's kept under two keys). */
    val hiddenCount get() = _hiddenSongs.value.count { !it.contains('|') } + _hiddenItems.value.count { !it.startsWith("artist:") }

    fun clearHidden() {
        _hiddenSongs.value = emptySet()
        _hiddenItems.value = emptySet()
        sp?.edit()?.remove("hiddenSongs")?.remove("hiddenItems")?.apply()
    }
}
