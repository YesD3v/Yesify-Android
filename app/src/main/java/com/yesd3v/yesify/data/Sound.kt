// SPDX-FileCopyrightText: 2026 YesD3v
// SPDX-License-Identifier: GPL-3.0-only

package com.yesd3v.yesify.data

import android.content.Context
import android.content.SharedPreferences
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.abs
import kotlin.math.ln

/**
 * Yesify's own sound settings: an equalizer (presets or your own five bands) and a volume slider (louder,
 * for quiet songs, through Android's built-in audio effects; or quieter, through the player's own volume). Kept on the phone; the playback
 * service [attach]es them to its audio session and they follow every change at once.
 */
object Sound {
    /** The five bands the settings show, in Hz. A phone's own bands are matched to the nearest of these. */
    val bands = listOf(60, 230, 910, 3600, 14000)
    const val MAX_DB = 12f
    const val MAX_BOOST_DB = 8f
    const val MIN_VOLUME_DB = -12f

    /** Name → gain of each band, in dB. */
    val presets: List<Pair<String, List<Float>>> = listOf(
        "Flat" to listOf(0f, 0f, 0f, 0f, 0f),
        "Bass boost" to listOf(6f, 4f, 0f, 0f, 0f),
        "Treble boost" to listOf(0f, 0f, 0f, 3f, 6f),
        "Vocal" to listOf(-2f, 0f, 4f, 3f, 0f),
        "Rock" to listOf(5f, 2f, -2f, 2f, 5f),
        "Pop" to listOf(-1f, 2f, 4f, 2f, -1f),
        "Electronic" to listOf(5f, 3f, 0f, 2f, 4f),
        "Acoustic" to listOf(3f, 1f, 1f, 2f, 3f),
        "Late night" to listOf(-3f, 0f, 2f, 1f, -3f),
    )

    private var sp: SharedPreferences? = null

    private val _enabled = MutableStateFlow(false)
    /** The equalizer on or off. */
    val enabled: StateFlow<Boolean> = _enabled
    private val _preset = MutableStateFlow("Flat")
    /** The preset picked, or "Custom" once you move a band yourself. */
    val preset: StateFlow<String> = _preset
    private val _gains = MutableStateFlow(List(5) { 0f })
    val gains: StateFlow<List<Float>> = _gains
    private val _boost = MutableStateFlow(0f)
    /** Volume change in dB: above 0 louder (a boost), below 0 quieter, 0 as it is. */
    val boost: StateFlow<Float> = _boost

    fun init(context: Context) {
        if (sp != null) return
        val p = context.applicationContext.getSharedPreferences("sound", Context.MODE_PRIVATE)
        sp = p
        _enabled.value = p.getBoolean("eq", false)
        _preset.value = p.getString("preset", "Flat") ?: "Flat"
        _gains.value = (p.getString("gains", null)?.split(',')?.mapNotNull { it.toFloatOrNull() }?.takeIf { it.size == 5 }) ?: List(5) { 0f }
        _boost.value = p.getFloat("boost", 0f)
    }

    fun setEnabled(on: Boolean) { _enabled.value = on; save(); apply() }

    fun choose(preset: String) {
        val gains = presets.firstOrNull { it.first == preset }?.second ?: return
        _preset.value = preset; _gains.value = gains; _enabled.value = true
        save(); apply()
    }

    fun setBand(index: Int, db: Float) {
        _gains.value = _gains.value.toMutableList().also { it[index] = db.coerceIn(-MAX_DB, MAX_DB) }
        _preset.value = presets.firstOrNull { (_, g) -> g.indices.all { abs(g[it] - _gains.value[it]) < 0.25f } }?.first ?: "Custom"
        _enabled.value = true
        save(); apply()
    }

    fun setBoost(db: Float) { _boost.value = db.coerceIn(MIN_VOLUME_DB, MAX_BOOST_DB); save(); apply() }

    fun reset() { _enabled.value = false; _preset.value = "Flat"; _gains.value = List(5) { 0f }; _boost.value = 0f; save(); apply() }

    private fun save() {
        sp?.edit()?.putBoolean("eq", _enabled.value)?.putString("preset", _preset.value)
            ?.putString("gains", _gains.value.joinToString(","))?.putFloat("boost", _boost.value)?.apply()
    }

    // ---------------------------------------------------------------- the effects

    private var session = 0
    private var equalizer: Equalizer? = null
    private var loudness: LoudnessEnhancer? = null
    /** Sets the player's own volume (0..1): how the slider lowers it. Set by the playback service. */
    var playerVolume: ((Float) -> Unit)? = null
    /** False when the phone has no equalizer for apps (then the settings say so). */
    val available = MutableStateFlow(true)

    /** Puts the effects on the player's audio session (again, when it changes). */
    @Synchronized
    fun attach(audioSession: Int) {
        if (audioSession == session && equalizer != null) return
        release()
        if (audioSession <= 0) return
        session = audioSession
        equalizer = runCatching { Equalizer(0, audioSession) }.onFailure { Log.w("Yesify", "No equalizer: $it") }.getOrNull()
        loudness = runCatching { LoudnessEnhancer(audioSession) }.onFailure { Log.w("Yesify", "No volume boost: $it") }.getOrNull()
        available.value = equalizer != null
        apply()
    }

    @Synchronized
    fun release() {
        runCatching { equalizer?.release() }; equalizer = null
        runCatching { loudness?.release() }; loudness = null
        session = 0
    }

    @Synchronized
    private fun apply() {
        equalizer?.let { eq ->
            runCatching {
                val on = _enabled.value
                if (on) {
                    val range = eq.bandLevelRange // millibels, often -1500..1500
                    for (b in 0 until eq.numberOfBands) {
                        val hz = eq.getCenterFreq(b.toShort()) / 1000 // milliHz → Hz
                        val gain = gainAt(hz)
                        eq.setBandLevel(b.toShort(), (gain * 100).toInt().coerceIn(range[0].toInt(), range[1].toInt()).toShort())
                    }
                }
                eq.enabled = on
            }.onFailure { Log.w("Yesify", "Equalizer: $it") }
        }
        val db = _boost.value
        loudness?.let { l ->
            runCatching {
                l.setTargetGain((db.coerceAtLeast(0f) * 100).toInt())
                l.enabled = db > 0f
            }.onFailure { Log.w("Yesify", "Volume boost: $it") }
        }
        playerVolume?.invoke(if (db < 0f) Math.pow(10.0, db / 20.0).toFloat() else 1f)
    }

    /** The settings' curve at [hz], between the two nearest bands (on a log scale, as ears hear it). */
    private fun gainAt(hz: Int): Float {
        val g = _gains.value
        if (hz <= bands.first()) return g.first()
        if (hz >= bands.last()) return g.last()
        val i = bands.indexOfLast { it <= hz }
        val t = ((ln(hz.toDouble()) - ln(bands[i].toDouble())) / (ln(bands[i + 1].toDouble()) - ln(bands[i].toDouble()))).toFloat()
        return g[i] + (g[i + 1] - g[i]) * t
    }
}
