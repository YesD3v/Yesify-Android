// SPDX-FileCopyrightText: 2026 YesD3v
// SPDX-License-Identifier: GPL-3.0-only

package com.yesd3v.yesify.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yesd3v.yesify.BuildConfig
import com.yesd3v.yesify.data.Downloads
import com.yesd3v.yesify.data.Prefs
import com.yesd3v.yesify.data.Sound
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Settings: the look (Liquid glass or Halftone, and Halftone's accent color, or how bright the glass's
 * backdrop is), then what Yesify keeps on the phone, then about. The desktop's Settings, minus what only
 * makes sense on a PC.
 */
@Composable
fun SettingsScreen(vm: MainViewModel) {
    val open by vm.settings.collectAsStateWithLifecycle()
    AnimatedVisibility(
        open,
        enter = slideInVertically(spring(dampingRatio = 0.85f, stiffness = 380f)) { it / 6 } + fadeIn(tween(200)),
        exit = slideOutVertically(tween(220)) { it / 6 } + fadeOut(tween(180)),
    ) {
        Box(Modifier.fillMaxSize().background(Glass.Backdrop).pointerInput(Unit) { detectTapGestures { } }) {
            SettingsContent(vm)
        }
    }
}

@Composable
private fun SettingsContent(vm: MainViewModel) {
    val look by Prefs.look.collectAsStateWithLifecycle()
    val mode by Prefs.colorMode.collectAsStateWithLifecycle()
    val color by Prefs.color.collectAsStateWithLifecycle()
    val brightness by Prefs.brightness.collectAsStateWithLifecycle()
    val hiddenSongs by Prefs.hiddenSongs.collectAsStateWithLifecycle()
    val hiddenItems by Prefs.hiddenItems.collectAsStateWithLifecycle()
    val downloaded by Downloads.tracks.collectAsStateWithLifecycle()
    val history by vm.library.history.collectAsStateWithLifecycle()
    var confirm by remember { mutableStateOf<String?>(null) }
    val bytes = remember(downloaded) { Downloads.bytes() }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp)) {
        item {
            Row(Modifier.statusBarsPadding().padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(twoTone("Settings"), fontWeight = FontWeight.Black, fontSize = 34.sp, modifier = Modifier.weight(1f))
                Box(Modifier.size(42.dp).bounceClick { vm.closeSettings() }.glass(21.dp, strong = true), Alignment.Center) {
                    Icon(Icons.Rounded.Close, "Close", tint = Color.White)
                }
            }
        }

        // ---- Appearance
        item { Heading("Appearance") }
        item {
            Card {
                Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LookChoice("Liquid glass", "See-through panels over the blurred cover", look == "glass", Modifier.weight(1f)) { Prefs.setLook("glass") }
                    LookChoice("Halftone", "Flat and dark, in one color, with dots", look == "halftone", Modifier.weight(1f)) { Prefs.setLook("halftone") }
                }
                if (look == "halftone") {
                    SettingRow(title = "Accent color", detail = "Follow the playing song's cover, or keep one color of your own") {}
                    Segments(listOf("cover" to "Album cover", "theme" to "Theme color"), mode, Modifier.padding(horizontal = 16.dp)) { Prefs.setColorMode(it) }
                    if (mode == "theme") {
                        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(Prefs.presets) { hex ->
                                val c = Look.parse(hex) ?: Color.White
                                val on = hex.equals(color, true)
                                Box(Modifier.size(38.dp).bounceClick(0.85f) { Prefs.setColor(hex) }.clip(CircleShape).background(c)
                                    .border(2.dp, if (on) Color.White else Color.Transparent, CircleShape))
                            }
                        }
                        HuePicker(Look.parse(color) ?: Color.White, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) { Prefs.setColor(Look.hex(it)) }
                    } else Spacer(Modifier.height(16.dp))
                } else {
                    SettingRow(title = "Brightness", detail = "Darker is easier to read; brighter shows more of the cover") {}
                    Slider(
                        brightness, { Prefs.setBrightness(it) },
                        colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color.White.copy(alpha = 0.2f)),
                        modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp),
                    )
                }
            }
        }

        // ---- Sound
        item { Heading("Sound") }
        item { Card { SoundSettings() } }

        // ---- Library
        item { Heading("On this phone") }
        item {
            Card {
                SettingRow("Downloaded songs",
                    if (downloaded.isEmpty()) "Songs you download play without internet" else "${downloaded.size} ${if (downloaded.size == 1) "song" else "songs"} · ${megabytes(bytes)}") {
                    if (downloaded.isNotEmpty()) SmallButton("Remove all") { confirm = "downloads" }
                }
                SettingRow("Listening history", "What you play, kept on this phone to pick Home's mixes · ${history.size} ${if (history.size == 1) "play" else "plays"}") {
                    if (history.isNotEmpty()) SmallButton("Clear") { confirm = "history" }
                }
                val turnedDown = hiddenSongs.count { '|' !in it } + hiddenItems.count { !it.startsWith("artist:") }
                SettingRow("Not interested",
                    if (turnedDown == 0) "Hold down a song or a Home tile and choose Not interested to keep it out of your mixes"
                    else "$turnedDown ${if (turnedDown == 1) "thing" else "things"} kept off Home and out of your mixes") {
                    if (turnedDown > 0) SmallButton("Clear") { vm.clearNotInterested() }
                }
            }
        }

        // ---- About
        item { Heading("Yesify") }
        item {
            Card {
                SettingRow("Version ${BuildConfig.VERSION_NAME}", "New versions install themselves from GitHub when you open Yesify") {}
                SettingRow("Free software", "GPL-3.0-only · © 2026 YesD3v") {}
            }
        }
    }

    confirm?.let { what ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            containerColor = Glass.Menu,
            title = { Text(if (what == "downloads") "Remove all downloads?" else "Clear listening history?", fontWeight = FontWeight.Bold) },
            text = {
                Text(if (what == "downloads") "The ${downloaded.size} songs on your phone will need internet again. You can download them again any time."
                     else "Home's mixes and stats start over from what you play next. Your likes, playlists and library stay.")
            },
            confirmButton = {
                TextButton({
                    confirm = null
                    if (what == "downloads") vm.removeAllDownloads() else vm.clearHistory()
                }) { Text(if (what == "downloads") "Remove" else "Clear", color = Color(0xFFFF6B6B), fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton({ confirm = null }) { Text("Cancel", color = Color.White) } },
        )
    }
}

private fun megabytes(bytes: Long) = if (bytes >= 1 shl 30) "%.1f GB".format(bytes / (1 shl 30).toDouble()) else "${bytes shr 20} MB"

@Composable
private fun Heading(text: String) {
    Text(twoTone(text), fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, modifier = Modifier.padding(start = 20.dp, top = 22.dp, bottom = 10.dp))
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    Column(Modifier.riseIn().padding(horizontal = 16.dp).fillMaxWidth().glass(20.dp)) { content() }
}

@Composable
private fun SettingRow(title: String, detail: String, trailing: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text(detail, color = Glass.TextDim, fontSize = 13.sp, lineHeight = 17.sp)
        }
        trailing()
    }
}

@Composable
private fun SmallButton(label: String, onClick: () -> Unit) {
    Text(label, fontWeight = FontWeight.Bold, fontSize = 14.sp,
        modifier = Modifier.padding(start = 10.dp).bounceClick(0.9f, onClick = onClick).glass(16.dp, strong = true).padding(horizontal = 14.dp, vertical = 8.dp))
}

/** Two or more choices side by side, the chosen one lit. */
@Composable
private fun Segments(options: List<Pair<String, String>>, selected: String, modifier: Modifier = Modifier, onSelect: (String) -> Unit) {
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Glass.FillStrong).padding(4.dp)) {
        options.forEach { (key, label) ->
            val on = key == selected
            val bg by animateColorAsState(if (on) Glass.Accent else Color.Transparent, tween(220), label = "segment")
            val fg by animateColorAsState(if (on) Color.Black else Color.White, tween(220), label = "segmentText")
            Box(Modifier.weight(1f).height(40.dp).bounceClick(0.95f) { onSelect(key) }.clip(RoundedCornerShape(11.dp)).background(bg), Alignment.Center) {
                Text(label, fontWeight = FontWeight.Bold, color = fg)
            }
        }
    }
}

/** A look, shown as a little picture of it. */
@Composable
private fun LookChoice(name: String, detail: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val edge by animateColorAsState(if (on) Glass.Accent else Color.Transparent, tween(220), label = "lookEdge")
    Column(modifier.bounceClick(0.95f, onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1.25f).clip(RoundedCornerShape(14.dp)).border(2.dp, edge, RoundedCornerShape(14.dp))) {
            if (name == "Halftone") HalftonePreview() else GlassPreview()
        }
        Text(name, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.padding(top = 8.dp))
        Text(detail, color = Glass.TextDim, fontSize = 12.sp, lineHeight = 15.sp)
    }
}

@Composable
private fun GlassPreview() {
    Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF9B2C5F), Color(0xFF3A2C8F), Color(0xFF1A3D6B))))) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(3) { i ->
                Box(Modifier.fillMaxWidth(if (i == 0) 0.7f else 1f).height(if (i == 0) 12.dp else 22.dp).clip(RoundedCornerShape(7.dp))
                    .background(Color.White.copy(alpha = 0.16f)).border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(7.dp)))
            }
        }
        Box(Modifier.align(Alignment.BottomCenter).padding(8.dp).fillMaxWidth().height(16.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.22f)))
    }
}

@Composable
private fun HalftonePreview() {
    val accent = if (Look.halftone) Look.accent else Look.accentFromChoice(Look.parse(Prefs.color.value) ?: Color.White)
    Box(Modifier.fillMaxSize().background(Color(0xFF0A0B0A))) {
        Canvas(Modifier.fillMaxSize()) {
            val cell = size.width / 18
            val cx = size.width * 0.68f; val cy = size.height * 0.36f
            var y = cell / 2
            while (y < size.height) {
                var x = cell / 2
                while (x < size.width) {
                    val d = kotlin.math.hypot((x - cx) / size.width, (y - cy) / size.height)
                    val r = (0.42f - d) / 0.42f
                    if (r > 0) drawCircle(accent, radius = cell * 0.48f * r.coerceAtMost(1f), center = Offset(x, y))
                    x += cell
                }
                y += cell
            }
        }
        Column(Modifier.align(Alignment.BottomStart).padding(10.dp)) {
            Text("My", fontWeight = FontWeight.Black, fontSize = 13.sp, lineHeight = 13.sp)
            Text("Mix", fontWeight = FontWeight.Black, fontSize = 22.sp, lineHeight = 22.sp, color = accent)
        }
    }
}

/** A strip of every hue: slide along it to pick one (light and soft enough to read on black). */
@Composable
private fun HuePicker(current: Color, modifier: Modifier = Modifier, onPick: (Color) -> Unit) {
    val hue = Look.toHsl(current).first
    val strip = remember { (0..12).map { Look.fromHsl(it * 30f, 0.85f, 0.72f) } }
    BoxWithConstraints(modifier.fillMaxWidth().height(36.dp)) {
        val w = constraints.maxWidth.toFloat()
        fun pick(x: Float) = onPick(Look.fromHsl((x / w).coerceIn(0f, 1f) * 360f, 0.85f, 0.72f))
        Box(
            Modifier.fillMaxSize().clip(CircleShape).background(Brush.horizontalGradient(strip))
                .pointerInput(w) {
                    detectTapGestures { pick(it.x) }
                }
                .pointerInput(w) {
                    detectDragGestures { change, _ -> pick(change.position.x) }
                },
        )
        Box(Modifier.offset(x = maxWidth * (hue / 360f) - 14.dp).padding(top = 4.dp).size(28.dp).clip(CircleShape)
            .background(current).border(3.dp, Color.White, CircleShape))
    }
}

/** The equalizer (on/off, presets, five bands you drag) and the volume boost. */
@Composable
private fun SoundSettings() {
    val on by Sound.enabled.collectAsStateWithLifecycle()
    val preset by Sound.preset.collectAsStateWithLifecycle()
    val gains by Sound.gains.collectAsStateWithLifecycle()
    val boost by Sound.boost.collectAsStateWithLifecycle()
    val available by Sound.available.collectAsStateWithLifecycle()
    val accent = if (Look.halftone) Glass.Accent else Color.White

    SettingRow("Equalizer", if (!available) "This phone doesn't let apps change the sound" else if (on) preset else "Off: songs sound as they were made") {
        Switch(on, { Sound.setEnabled(it) }, enabled = available,
            colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = accent, uncheckedTrackColor = Glass.FillStrong, uncheckedBorderColor = Color.Transparent))
    }
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(Sound.presets.map { it.first } + listOfNotNull("Custom".takeIf { preset == "Custom" })) { name ->
            val chosen = on && name == preset
            val bg by animateColorAsState(if (chosen) accent else Glass.FillStrong, tween(200), label = "preset")
            Text(name, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = if (chosen) Color.Black else Color.White,
                modifier = Modifier.bounceClick(0.9f) { if (name != "Custom") Sound.choose(name) else Sound.setEnabled(true) }
                    .clip(CircleShape).background(bg).padding(horizontal = 14.dp, vertical = 8.dp))
        }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 14.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
        Sound.bands.forEachIndexed { i, hz ->
            EqBand(gains[i], if (hz >= 1000) "${if (hz % 1000 == 0) hz / 1000 else "%.1f".format(hz / 1000f)}k" else "$hz", on, accent) { Sound.setBand(i, it) }
        }
    }
    SettingRow("Volume", when {
        boost > 0.25f -> "+%.1f dB: louder, for quiet songs and quiet speakers".format(boost)
        boost < -0.25f -> "%.1f dB: quieter than the phone's volume alone".format(boost)
        else -> "As it is: slide right for louder, left for quieter"
    }) {
        if (abs(boost) > 0.25f) SmallButton("Reset") { Sound.setBoost(0f) }
    }
    Slider(
        boost, { Sound.setBoost((it * 2).roundToInt() / 2f) }, valueRange = Sound.MIN_VOLUME_DB..Sound.MAX_BOOST_DB,
        colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent, inactiveTrackColor = Color.White.copy(alpha = 0.2f)),
        modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp),
    )
}

/** One equalizer band: drag up or down (-12 to +12 dB), double-tap to bring it back to 0. */
@Composable
private fun EqBand(db: Float, label: String, on: Boolean, accent: Color, onChange: (Float) -> Unit) {
    val color by animateColorAsState(if (on) accent else Glass.TextDim, tween(200), label = "band")
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text((if (db > 0.05f) "+" else "") + "%.0f".format(db), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = color)
        BoxWithConstraints(
            Modifier.padding(vertical = 6.dp).size(44.dp, 150.dp)
                .pointerInput(Unit) { detectTapGestures(onDoubleTap = { onChange(0f) }) },
        ) {
            val h = constraints.maxHeight.toFloat()
            fun at(y: Float) = ((0.5f - y / h) * 2 * Sound.MAX_DB).coerceIn(-Sound.MAX_DB, Sound.MAX_DB).roundToInt().toFloat()
            Box(
                Modifier.fillMaxSize().pointerInput(h) {
                    detectDragGestures(onDragStart = { onChange(at(it.y)) }) { change, _ -> change.consume(); onChange(at(change.position.y)) }
                },
            )
            Canvas(Modifier.fillMaxSize()) {
                val cx = size.width / 2
                val y = size.height * (0.5f - db / (2 * Sound.MAX_DB))
                drawLine(Color.White.copy(alpha = 0.15f), Offset(cx, 0f), Offset(cx, size.height), strokeWidth = 4.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
                drawLine(Color.White.copy(alpha = 0.25f), Offset(cx - 8.dp.toPx(), size.height / 2), Offset(cx + 8.dp.toPx(), size.height / 2), strokeWidth = 1.dp.toPx())
                drawLine(color, Offset(cx, size.height / 2), Offset(cx, y), strokeWidth = 4.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
                drawCircle(color, 10.dp.toPx(), Offset(cx, y))
            }
        }
        Text(label, fontSize = 12.sp, color = Glass.TextDim)
    }
}
