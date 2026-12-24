// SPDX-FileCopyrightText: 2026 YesD3v
// SPDX-License-Identifier: GPL-3.0-only

package com.yesd3v.yesify.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yesd3v.yesify.data.Downloads
import com.yesd3v.yesify.data.Library
import com.yesd3v.yesify.update.MoveState
import com.yesd3v.yesify.update.MoveToYield
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.sin

/** Yield's own color (its default), page and mark. */
private val Mint = Color(0xFFDFF5CB)
private val Night = Color(0xFF0B0B0D)
private const val MARK = "M 66.365 3.684 A 30 30 0 1 1 36.373 55.632 A 70 70 0 0 0 -36.373 55.632 A 30 30 0 1 1 -66.365 3.684 " +
    "A 70 70 0 0 0 -29.992 -59.316 A 30 30 0 1 1 29.992 -59.316 A 70 70 0 0 0 66.365 3.684 Z"

/** Yesify is now Yield: says so over the whole app, gets it when you want it, and opens it with your library. */
@Composable
fun MoveScreen() {
    val state by MoveToYield.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // (While it goes away it still shows what it said last.)
    var shown by remember { mutableStateOf(state) }
    if (state !is MoveState.None) shown = state

    AnimatedVisibility(state !is MoveState.None, enter = fadeIn(tween(350)), exit = fadeOut(tween(250))) {
        val busy = shown is MoveState.Downloading || shown is MoveState.Installing
        BackHandler { if (!busy) MoveToYield.later(context) }
        Box(
            Modifier.fillMaxSize().background(Night)
                .clickable(remember { MutableInteractionSource() }, indication = null) { }, // swallows touches
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier.statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).widthIn(max = 460.dp).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Emblem(Modifier.fillMaxWidth().height(260.dp))
                val ready = shown is MoveState.Ready
                AnimatedContent(ready, transitionSpec = { fadeIn(tween(320)) togetherWith fadeOut(tween(180)) }, label = "moveTitle") { r ->
                    Text(
                        buildAnnotatedString {
                            append(if (r) "Yield is " else "Yesify is now ")
                            withStyle(SpanStyle(color = Mint)) { append(if (r) "here" else "Yield") }
                        },
                        fontWeight = FontWeight.Black, fontSize = 31.sp, lineHeight = 36.sp, letterSpacing = (-0.6).sp, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                    )
                }
                Text(
                    if (ready) "Open it from here once, and it asks whether to take over what's yours. When it says that everything is there, you can remove Yesify."
                    else "A new app, made from scratch. It's where all updates go from now on, and what's yours can come along.",
                    color = Color.White.copy(alpha = 0.62f), fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 21.sp, textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 10.dp, start = 32.dp, end = 32.dp),
                )
                Yours(Modifier.padding(top = 22.dp, start = 20.dp, end = 20.dp))
                AnimatedContent(shown, contentKey = { it::class }, transitionSpec = { fadeIn(tween(280)) togetherWith fadeOut(tween(160)) }, label = "moveStep",
                    modifier = Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 22.dp, start = 20.dp, end = 20.dp)) { was ->
                    // (The same step goes on with new numbers.)
                    val s = shown.takeIf { it::class == was::class } ?: was
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        when (s) {
                            is MoveState.Offer -> Choice("Not now", "Get Yield · ${mb(s.app.size)} MB", Icons.Rounded.Download, { MoveToYield.later(context) }) { scope.launch { MoveToYield.get(context) } }
                            is MoveState.Downloading -> { Bar(s.progress); Says("${(s.progress * 100).toInt()}%  ·  ${mb(s.bytes)} of ${mb(s.total)} MB") }
                            is MoveState.Installing -> { Bar(1f); Says("Installing…") }
                            is MoveState.Waiting -> {
                                Says(if (s.forPermission) "Android needs you to let Yesify install apps: turn on “Allow from this source”, then come back."
                                    else "Android asks whether to install Yield: tap Install. If Play Protect asks about it, let it check the app.")
                                Spacer(Modifier.height(16.dp))
                                Choice("Not now", if (s.forPermission) "Allow" else "Ask again", Icons.AutoMirrored.Rounded.ArrowForward, { MoveToYield.later(context) }) { scope.launch { MoveToYield.get(context) } }
                            }
                            is MoveState.Failed -> {
                                Says(s.message)
                                Spacer(Modifier.height(16.dp))
                                Choice("Not now", "Try again", Icons.Rounded.Refresh, { MoveToYield.later(context) }) { scope.launch { MoveToYield.get(context) } }
                            }
                            MoveState.Ready -> Choice("Stay here", "Open Yield", Icons.AutoMirrored.Rounded.ArrowForward, { MoveToYield.later(context) }) { scope.launch { MoveToYield.open(context) } }
                            MoveState.None -> Unit
                        }
                    }
                }
            }
        }
    }
}

/** Yield's mark, with its dots waving behind it. */
@Composable
private fun Emblem(modifier: Modifier) {
    val mark = remember { PathParser().parsePathString(MARK).toPath() }
    val t by rememberInfiniteTransition(label = "dots").animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(5200, easing = LinearEasing), RepeatMode.Restart), label = "dots")
    val come = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(120); come.animateTo(1f, spring(0.62f, 190f)) }
    Box(modifier.drawBehind {
        val step = 13.dp.toPx()
        val (cols, rows) = (size.width / step).toInt() to (size.height / step).toInt()
        val (x0, y0) = (size.width - (cols - 1) * step) / 2 to (size.height - (rows - 1) * step) / 2
        for (r in 0 until rows) for (c in 0 until cols) {
            val (x, y) = x0 + c * step to y0 + r * step
            val (u, v) = c / cols.toFloat() to (y - size.height / 2) / (size.height / 2)
            // Two waves that run through each other; the dots are largest where they are.
            val a = sin(u * 7.2f + t) * 0.34f + sin(u * 12.1f - 2 * t) * 0.13f
            val near = (1 - kotlin.math.abs(v - a) * 1.7f).coerceIn(0f, 1f)
            val edge = (sin(u * PI.toFloat())).coerceIn(0f, 1f)
            // Room for the mark in the middle.
            val away = ((hypot(x - size.width / 2, y - size.height / 2) - 62.dp.toPx()) / 34.dp.toPx()).coerceIn(0f, 1f)
            val k = near * near * edge * away
            if (k > 0.02f) drawCircle(Mint.copy(alpha = 0.16f + 0.5f * k), step * 0.42f * k, Offset(x, y))
        }
    }, Alignment.Center) {
        Spacer(Modifier.size(104.dp).graphicsLayer { val s = 0.6f + 0.4f * come.value; scaleX = s; scaleY = s; alpha = come.value.coerceIn(0f, 1f); rotationZ = -24f * (1 - come.value) }.drawBehind {
            val k = size.width / 171.92f
            withTransform({ translate(center.x, center.y + 15 * k); scale(k, k, Offset.Zero) }) { drawPath(mark, Color.White) }
        })
    }
}

/** What comes along, counted. */
@Composable
private fun Yours(modifier: Modifier) {
    val context = LocalContext.current
    val library = remember { Library.get(context.filesDir) }
    val rows = remember {
        listOf(
            Triple(Icons.Rounded.Favorite, "Liked songs", library.liked.value.size),
            Triple(Icons.AutoMirrored.Rounded.QueueMusic, "Your playlists", library.playlists.value.size),
            Triple(Icons.Rounded.Album, "Saved albums, playlists and artists", library.saved.value.size),
            Triple(Icons.Rounded.History, "Songs you've played", library.history.value.distinctBy { it.track.videoId }.size),
            Triple(Icons.Rounded.DownloadDone, "Downloaded songs", Downloads.tracks.value.size),
        ).filter { it.third > 0 }
    }
    if (rows.isEmpty()) return
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color(0xFF161716)).padding(vertical = 5.dp)) {
        for ((icon, what, n) in rows) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = Mint, modifier = Modifier.size(20.dp))
            Text(what, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.weight(1f).padding(horizontal = 13.dp))
            Text("%,d".format(Locale.US, n), color = Mint, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
        }
        Text("Your look, your equalizer and what you're not interested in come along too.", color = Color.White.copy(alpha = 0.42f), fontWeight = FontWeight.Medium, fontSize = 12.5.sp, lineHeight = 17.sp,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp))
    }
}

@Composable
private fun Choice(no: String, yes: String, icon: ImageVector, onNo: () -> Unit, onYes: () -> Unit) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
    val shape = RoundedCornerShape(18.dp)
    Box(Modifier.weight(1f).height(52.dp).bounceClick(0.94f, onClick = onNo).clip(shape).background(Color(0xFF1F201F)), Alignment.Center) { Text(no, fontWeight = FontWeight.Bold, fontSize = 16.sp) }
    Row(Modifier.weight(1.6f).height(52.dp).bounceClick(0.94f, onClick = onYes).clip(shape).background(Mint), Arrangement.Center, Alignment.CenterVertically) {
        Icon(icon, null, tint = Color.Black, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(yes, color = Color.Black, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, maxLines = 1)
    }
}

@Composable
private fun Bar(progress: Float) {
    val v by animateFloatAsState(progress, spring(stiffness = 120f), label = "moveBar")
    Spacer(Modifier.fillMaxWidth().padding(vertical = 8.dp).height(10.dp).clip(RoundedCornerShape(5.dp)).background(Color(0xFF1F201F)).drawBehind {
        drawRoundRect(Brush.horizontalGradient(listOf(Mint.copy(alpha = 0.75f), Mint)), size = size.copy(width = size.width * v.coerceIn(0f, 1f)), cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2))
    })
}

@Composable
private fun Says(text: String) = Text(text, color = Color.White.copy(alpha = 0.7f), fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp, lineHeight = 20.sp, textAlign = TextAlign.Center,
    modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp))

private fun mb(bytes: Long) = String.format(Locale.US, "%.1f", bytes / 1_048_576.0)
