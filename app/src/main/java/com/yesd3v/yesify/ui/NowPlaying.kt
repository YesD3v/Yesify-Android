// SPDX-FileCopyrightText: 2026 YesD3v
// SPDX-License-Identifier: GPL-3.0-only

package com.yesd3v.yesify.ui

import androidx.compose.animation.core.animate
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.launch
import androidx.compose.ui.draw.alpha
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yesd3v.yesify.data.LyricLine
import com.yesd3v.yesify.data.Track
import kotlin.math.roundToInt

/** The full-screen player: big cover, or lyrics, or the queue, with the controls under them. */
@Composable
fun NowPlayingScreen(vm: MainViewModel) {
    val p by vm.player.collectAsStateWithLifecycle()
    val mode by vm.npMode.collectAsStateWithLifecycle()
    val liked by vm.liked.collectAsStateWithLifecycle()
    val track = p.track ?: return
    val isLiked = liked.any { it.videoId == track.videoId }
    var dragY by remember { mutableFloatStateOf(0f) }
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val closeAt = with(density) { 140.dp.toPx() }
    // Let go: far enough (or flicked) closes it, otherwise it springs back.
    val release: (Float) -> Unit = { velocity ->
        if (dragY > closeAt || (dragY > 24f && velocity > 2200f)) vm.closeNowPlaying()
        else if (dragY > 0f) scope.launch { animate(dragY, 0f, animationSpec = spring(dampingRatio = 0.8f, stiffness = 420f)) { v, _ -> dragY = v } }
    }
    // Dragging down anywhere closes it: on the cover and controls directly, and on the lyrics or the queue
    // once they're scrolled to the top (what they don't use of the pull moves the player).
    val pullDown = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (dragY > 0f && available.y < 0f) { val used = maxOf(available.y, -dragY); dragY += used; return Offset(0f, used) }
                return Offset.Zero
            }
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0f) { dragY += available.y; return Offset(0f, available.y) }
                return Offset.Zero
            }
            override suspend fun onPreFling(available: Velocity): Velocity {
                if (dragY <= 0f) return Velocity.Zero
                release(available.y)
                return available
            }
        }
    }

    Box(
        Modifier.playerShared("player", bounds = true).fillMaxSize()
            .offset { IntOffset(0, dragY.roundToInt().coerceAtLeast(0)) }
            .clip(RoundedCornerShape(if (dragY > 0) 28.dp else 0.dp))
            .background(Glass.Backdrop),
    ) {
        Backdrop(track.imageUrl, dim = 0.5f)
        Column(
            Modifier.fillMaxSize().nestedScroll(pullDown)
                .pointerInput(Unit) {
                    val tracker = VelocityTracker()
                    detectVerticalDragGestures(
                        onDragStart = { tracker.resetTracking() },
                        onDragEnd = { release(tracker.calculateVelocity().y) },
                        onDragCancel = { release(0f) },
                    ) { change, d ->
                        tracker.addPosition(change.uptimeMillis, change.position)
                        change.consume()
                        dragY = (dragY + d).coerceAtLeast(0f)
                    }
                }
                .statusBarsPadding().navigationBarsPadding(),
        ) {
            // Grabber: tap to close (or drag down anywhere).
            Box(
                Modifier.fillMaxWidth().height(36.dp)
                    .clickable { vm.closeNowPlaying() },
                contentAlignment = Alignment.Center,
            ) { Box(Modifier.size(42.dp, 5.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.45f))) }

            AnimatedContent(mode, Modifier.weight(1f), transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(180)) }, label = "np") { m ->
                when (m) {
                    NowPlayingMode.Cover -> Column(Modifier.fillMaxSize().padding(horizontal = 26.dp), verticalArrangement = Arrangement.Center) {
                        val scale by animateFloatAsState(if (p.isPlaying) 1f else 0.86f, spring(dampingRatio = 0.6f, stiffness = 300f), label = "cover")
                        // A new song's cover grows in over the old one.
                        AnimatedContent(track, transitionSpec = {
                            (fadeIn(tween(320)) + scaleIn(spring(dampingRatio = 0.8f, stiffness = 300f), initialScale = 0.9f)) togetherWith
                                (fadeOut(tween(220)) + scaleOut(tween(220), targetScale = 0.96f))
                        }, contentKey = { it.videoId }, label = "npCover") { t ->
                            Cover(t.imageUrl, 1.dp, 14.dp, modifier = Modifier.playerShared("cover:" + t.videoId).fillMaxWidth().aspectRatio(1f).scale(scale)
                                .shadow(30.dp, RoundedCornerShape(14.dp)))
                        }
                        Spacer(Modifier.height(30.dp))
                        TitleRow(track, isLiked, vm, big = true)
                    }
                    NowPlayingMode.Lyrics -> Column(Modifier.fillMaxSize()) {
                        SmallHeader(track, isLiked, vm)
                        LyricsView(vm, Modifier.weight(1f))
                    }
                    NowPlayingMode.Queue -> Column(Modifier.fillMaxSize()) {
                        SmallHeader(track, isLiked, vm)
                        QueueView(vm, p, Modifier.weight(1f))
                    }
                }
            }

            Column(Modifier.padding(horizontal = 26.dp)) {
                SeekBar(p.positionMs, p.durationMs, vm::seekTo)
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    BigButton(Icons.Rounded.SkipPrevious, "Previous", 46.dp, vm::previous)
                    Box(Modifier.size(76.dp), contentAlignment = Alignment.Center) {
                        val spin = slowLoadingAlpha(p.isBuffering && !p.isPlaying, p.track?.videoId)
                        if (spin < 1f) Box(Modifier.size(76.dp).alpha(1f - spin).bounceClick(0.8f, onClick = vm::togglePlay), Alignment.Center) {
                            PlayPauseIcon(p.isPlaying, if (Look.halftone) Glass.Accent else Color.White, Modifier.size(56.dp))
                        }
                        if (spin > 0f) CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp, modifier = Modifier.size(54.dp).alpha(spin))
                    }
                    BigButton(Icons.Rounded.SkipNext, "Next", 46.dp, vm::next, enabled = p.hasNext)
                }
                // Lyrics · shuffle · repeat · queue, like Apple Music's bottom row.
                Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    ToggleButton(Icons.Rounded.FormatQuote, "Lyrics", mode == NowPlayingMode.Lyrics) { vm.setNpMode(NowPlayingMode.Lyrics) }
                    ToggleButton(Icons.Rounded.Shuffle, "Shuffle", p.shuffle, vm::toggleShuffle)
                    ToggleButton(if (p.repeat == Repeat.One) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, "Repeat", p.repeat != Repeat.Off, vm::cycleRepeat)
                    ToggleButton(Icons.AutoMirrored.Rounded.QueueMusic, "Queue", mode == NowPlayingMode.Queue) { vm.setNpMode(NowPlayingMode.Queue) }
                }
            }
        }
    }
}

@Composable
private fun TitleRow(track: Track, isLiked: Boolean, vm: MainViewModel, big: Boolean) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        AnimatedContent(track, Modifier.weight(1f), transitionSpec = {
            (slideInVertically(spring(dampingRatio = 0.85f, stiffness = 380f)) { it / 3 } + fadeIn(tween(260))) togetherWith
                (slideOutVertically(tween(180)) { -it / 3 } + fadeOut(tween(160)))
        }, contentKey = { it.videoId }, label = "npTitle") { t ->
            Column {
                Text(t.title, fontWeight = FontWeight.ExtraBold, fontSize = if (big) 22.sp else 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(t.artist, fontWeight = FontWeight.SemiBold, fontSize = if (big) 18.sp else 15.sp, color = Glass.TextDim, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.clickable { vm.openArtist(t) })
            }
        }
        // The heart pops when you like a song.
        val pop = remember { androidx.compose.animation.core.Animatable(1f) }
        LaunchedEffect(isLiked) {
            if (isLiked) { pop.snapTo(0.6f); pop.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = 500f)) }
        }
        Box(Modifier.size(40.dp).bounceClick(0.8f) { vm.toggleLike(track) }.clip(CircleShape).background(Glass.FillStrong), Alignment.Center) {
            Icon(if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, if (isLiked) "Unlike" else "Like", tint = Color.White,
                modifier = Modifier.size(22.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value })
        }
        Spacer(Modifier.width(10.dp))
        Box {
            Box(Modifier.size(40.dp).bounceClick(0.8f) { menuOpen = true }.clip(CircleShape).background(Glass.FillStrong), Alignment.Center) {
                Icon(Icons.Rounded.MoreHoriz, "More", tint = Color.White)
            }
            SongMenu(track, rememberSongMenu(vm), menuOpen) { menuOpen = false }
        }
    }
}

@Composable
private fun SmallHeader(track: Track, isLiked: Boolean, vm: MainViewModel) {
    Row(Modifier.padding(horizontal = 22.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        AnimatedContent(track, transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(200)) }, contentKey = { it.videoId }, label = "npSmallCover") { t ->
            Cover(t.imageUrl, 60.dp, 8.dp, modifier = Modifier.playerShared("cover:" + t.videoId).bounceClick(0.9f) { vm.setNpMode(NowPlayingMode.Cover) })
        }
        Spacer(Modifier.width(14.dp))
        Box(Modifier.weight(1f)) { TitleRow(track, isLiked, vm, big = false) }
    }
}

@Composable
private fun BigButton(icon: ImageVector, label: String, size: androidx.compose.ui.unit.Dp, onClick: () -> Unit, enabled: Boolean = true) {
    Box(Modifier.size(size + 14.dp).bounceClick(0.78f, enabled = enabled, onClick = onClick), Alignment.Center) {
        val tint by animateColorAsState(if (enabled) Color.White else Glass.TextDim, label = "bigTint")
        Icon(icon, label, tint = tint, modifier = Modifier.size(size))
    }
}

@Composable
private fun ToggleButton(icon: ImageVector, label: String, on: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(if (on) Glass.Selected else Color.Transparent, tween(220), label = "toggleBg")
    val tint by animateColorAsState(if (on) (if (Look.halftone) Glass.Accent else Color.White) else Glass.TextDim, tween(220), label = "toggleTint")
    Box(
        Modifier.size(44.dp).bounceClick(0.8f, onClick = onClick).clip(CircleShape).background(bg),
        contentAlignment = Alignment.Center,
    ) {
        // Swapping icons (repeat / repeat one) pop in.
        AnimatedContent(icon, transitionSpec = { (scaleIn(bouncy()) + fadeIn()) togetherWith (scaleOut() + fadeOut()) }, label = "toggleIcon") { i ->
            Icon(i, label, tint = tint, modifier = Modifier.size(24.dp))
        }
    }
}

/** A thin seek bar that thickens while dragged, Apple Music style. */
@Composable
fun SeekBar(positionMs: Long, durationMs: Long, onSeek: (Long) -> Unit) {
    var drag by remember { mutableStateOf<Float?>(null) }
    val duration = durationMs.coerceAtLeast(1)
    val fraction = drag ?: (positionMs.toFloat() / duration).coerceIn(0f, 1f)
    val thick by animateFloatAsState(if (drag != null) 10f else 6f, label = "seek")
    Column {
        BoxWithConstraints(
            Modifier.fillMaxWidth().height(28.dp)
                .pointerInput(duration) {
                    detectTapGestures { o -> onSeek((o.x / size.width * duration).toLong()) }
                }
                .pointerInput(duration) {
                    detectHorizontalDragGestures(
                        onDragStart = { o -> drag = (o.x / size.width).coerceIn(0f, 1f) },
                        onDragEnd = { drag?.let { onSeek((it * duration).toLong()) }; drag = null },
                        onDragCancel = { drag = null },
                    ) { change, _ -> drag = (change.position.x / size.width).coerceIn(0f, 1f) }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(Modifier.fillMaxWidth().height(thick.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.25f))) {
                Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(if (Look.halftone) Glass.Accent else Color.White))
            }
        }
        Row {
            Text(formatTime((fraction * duration).toLong()), style = MaterialTheme.typography.labelSmall, color = Glass.TextDim, modifier = Modifier.weight(1f))
            Text("-" + formatTime(durationMs - (fraction * duration).toLong()), style = MaterialTheme.typography.labelSmall, color = Glass.TextDim)
        }
    }
}

// ==================================================================== lyrics

@Composable
private fun LyricsView(vm: MainViewModel, modifier: Modifier) {
    val lyrics by vm.lyrics.collectAsStateWithLifecycle()
    val p by vm.player.collectAsStateWithLifecycle()
    val lines = lyrics.lines
    when {
        lyrics.loading -> Box(modifier.fillMaxWidth(), Alignment.Center) { CircularProgressIndicator(color = Color.White) }
        lines.isEmpty() -> Box(modifier.fillMaxWidth(), Alignment.Center) { Message("No lyrics found for this song.") }
        else -> {
            // Smooth position between the player's updates, so words light up on time.
            var now by remember { mutableLongStateOf(p.positionMs) }
            LaunchedEffect(p.positionMs, p.isPlaying) {
                val base = p.positionMs
                val start = System.nanoTime()
                now = base
                while (p.isPlaying) {
                    androidx.compose.runtime.withFrameNanos { }
                    now = base + (System.nanoTime() - start) / 1_000_000
                }
            }
            val synced = lyrics.synced
            val active = if (!synced) -1 else lines.indexOfLast { it.timeMs != null && it.timeMs <= now + 150 }
            val list = rememberLazyListState()
            var userScrolledAt by remember { mutableLongStateOf(0L) }
            LaunchedEffect(list.isScrollInProgress) { if (list.isScrollInProgress) userScrolledAt = System.currentTimeMillis() }
            LaunchedEffect(active) {
                if (active >= 0 && System.currentTimeMillis() - userScrolledAt > 2500) {
                    list.animateScrollToItem(active.coerceAtLeast(0), scrollOffset = -list.layoutInfo.viewportSize.height / 4)
                }
            }
            LazyColumn(modifier.fillMaxWidth(), state = list, contentPadding = PaddingValues(start = 26.dp, end = 26.dp, top = 24.dp, bottom = 300.dp)) {
                itemsIndexed(lines) { i, line ->
                    LyricLineView(line, i == active, if (synced && i < active) 1 else if (synced && i > active) -1 else 0, now, synced) {
                        line.timeMs?.let { vm.seekTo(it); userScrolledAt = 0 }
                    }
                }
            }
        }
    }
}

@Composable
private fun LyricLineView(line: LyricLine, active: Boolean, past: Int, now: Long, synced: Boolean, onClick: () -> Unit) {
    val alpha by animateFloatAsState(if (!synced || active) 1f else 0.38f, tween(350), label = "lineAlpha")
    val scale by animateFloatAsState(if (active) 1f else 0.96f, tween(350), label = "lineScale")
    if (line.isBreak) {
        // An instrumental break: three dots that fill while it lasts.
        if (active) {
            val end = line.endMs ?: return
            val f = ((now - (line.timeMs ?: 0)).toFloat() / (end - (line.timeMs ?: 0)).coerceAtLeast(1)).coerceIn(0f, 1f)
            Row(Modifier.padding(vertical = 18.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(3) { d ->
                    val lit = ((f * 3) - d).coerceIn(0f, 1f)
                    Box(Modifier.size(12.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.3f + 0.7f * lit)))
                }
            }
        }
        return
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(enabled = synced, onClick = onClick)
            .graphicsLayer { this.alpha = alpha; scaleX = scale; scaleY = scale; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f) }
            .padding(vertical = 10.dp),
    ) {
        val text = if (active && line.words.isNotEmpty()) buildAnnotatedString {
            // Word by word: sung words are white, the one being sung fades in, the rest wait dimmed.
            for (w in line.words) {
                val f = when {
                    now >= w.endMs -> 1f
                    now <= w.startMs -> 0f
                    else -> (now - w.startMs).toFloat() / (w.endMs - w.startMs).coerceAtLeast(1)
                }
                withStyle(SpanStyle(color = Color.White.copy(alpha = 0.38f + 0.62f * f))) { append(w.text) }
            }
        } else buildAnnotatedString { append(line.text) }
        Text(text, fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
        if (line.background.isNotEmpty()) Text(line.background, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold,
            color = Color.White.copy(alpha = if (active) 0.75f else 0.5f), modifier = Modifier.padding(top = 4.dp))
    }
}

// ==================================================================== queue

@Composable
private fun QueueView(vm: MainViewModel, p: PlayerUi, modifier: Modifier) {
    val list = rememberLazyListState()
    LaunchedEffect(Unit) { if (p.currentIndex > 0) list.scrollToItem(p.currentIndex) }
    val menu = rememberSongMenu(vm)
    Column(modifier) {
        Text("Playing next", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 24.dp, top = 6.dp, bottom = 6.dp))
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
            itemsIndexed(p.queue, key = { _, e -> "${e.index}-${e.track.videoId}" }) { _, e ->
                SongRow(e.track, onClick = { vm.jumpTo(e.index) }, menu = menu, active = e.index == p.currentIndex, dim = e.index < p.currentIndex) {
                    if (e.index != p.currentIndex) IconButton(onClick = { vm.removeFromQueue(e.index) }) { Icon(Icons.Rounded.Close, "Remove", tint = Glass.TextDim) }
                }
            }
        }
    }
}
