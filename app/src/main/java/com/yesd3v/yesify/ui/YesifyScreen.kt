package com.yesd3v.yesify.ui

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.yesd3v.yesify.data.Track

@Composable
fun YesifyScreen(vm: MainViewModel) {
    val search by vm.search.collectAsStateWithLifecycle()
    val player by vm.player.collectAsStateWithLifecycle()
    var showQueue by rememberSaveable { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(Glass.Backdrop)) {
        Backdrop(player.imageUrl)

        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()
                .padding(horizontal = 14.dp),
        ) {
            Header(showQueue = showQueue, queueSize = player.queue.size, onToggleQueue = { showQueue = !showQueue })
            SearchField(search.query, vm::onQueryChange) { vm.runSearch(); showQueue = false }
            Spacer(Modifier.height(12.dp))

            Box(Modifier.weight(1f).fillMaxWidth()) {
                AnimatedContent(showQueue, transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(180)) }, label = "panel") { queue ->
                    if (queue) QueuePanel(player, vm::jumpTo, vm::removeFromQueue)
                    else ResultsPanel(search, player, onPlay = vm::play, onAdd = vm::addToQueue)
                }
            }

            if (player.hasTrack) {
                Spacer(Modifier.height(12.dp))
                PlayerBar(player, vm)
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

/** The playing song's cover, blurred and darkened behind everything. */
@Composable
private fun Backdrop(imageUrl: String?) {
    val context = LocalContext.current
    Crossfade(imageUrl, animationSpec = tween(700), label = "backdrop") { url ->
        Box(Modifier.fillMaxSize()) {
            if (url != null) {
                val canBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                AsyncImage(
                    // Before Android 12 there's no blur: a tiny image stretched to full screen looks blurred anyway.
                    model = ImageRequest.Builder(context).data(url).size(if (canBlur) 200 else 16).build(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().then(if (canBlur) Modifier.blur(70.dp) else Modifier),
                )
            }
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.45f),
                        0.55f to Color.Black.copy(alpha = 0.62f),
                        1f to Color.Black.copy(alpha = 0.85f),
                    )
                )
            )
        }
    }
}

@Composable
private fun Header(showQueue: Boolean, queueSize: Int, onToggleQueue: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Yesify", style = MaterialTheme.typography.displaySmall, modifier = Modifier.weight(1f))
        Row(
            Modifier.glass(radius = 20.dp, strong = showQueue).clickable(onClick = onToggleQueue)
                .padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = "Queue", tint = Color.White, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(6.dp))
            Text(if (queueSize > 0) "Queue · $queueSize" else "Queue", fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun SearchField(query: String, onChange: (String) -> Unit, onSearch: () -> Unit) {
    val focus = LocalFocusManager.current
    TextField(
        value = query,
        onValueChange = onChange,
        singleLine = true,
        placeholder = { Text("Search songs on YouTube Music", color = Glass.TextDim) },
        leadingIcon = { Icon(Icons.Rounded.Search, null, tint = Color.White) },
        trailingIcon = if (query.isNotEmpty()) {
            { IconButton(onClick = { onChange("") }) { Icon(Icons.Rounded.Close, "Clear", tint = Glass.TextDim) } }
        } else null,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus(); onSearch() }),
        shape = RoundedCornerShape(22.dp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Glass.FillStrong,
            unfocusedContainerColor = Glass.Fill,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            cursorColor = Color.White,
        ),
        textStyle = MaterialTheme.typography.titleMedium,
        modifier = Modifier.fillMaxWidth().glass(radius = 22.dp),
    )
}

@Composable
private fun ResultsPanel(search: SearchUi, player: PlayerUi, onPlay: (Track) -> Unit, onAdd: (Track) -> Unit) {
    val playingId = player.queue.getOrNull(player.currentIndex)?.videoId
    Box(Modifier.fillMaxSize().glass(), contentAlignment = Alignment.Center) {
        when {
            search.loading -> CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp)
            search.error != null -> Message(search.error)
            search.results.isEmpty() -> Message(
                if (search.query.isBlank()) "Find any song.\nIt streams from YouTube Music." else "Press search to look for \"${search.query}\"."
            )
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
                itemsIndexed(search.results, key = { _, t -> t.videoId }) { _, track ->
                    TrackRow(
                        title = track.title,
                        subtitle = listOf(track.artist, track.album, formatTime(track.durationMs).takeIf { track.durationMs > 0 })
                            .filter { !it.isNullOrEmpty() }.joinToString(" · "),
                        imageUrl = track.imageUrl,
                        active = track.videoId == playingId,
                        explicit = track.explicit,
                        onClick = { onPlay(track) },
                        actionIcon = Icons.Rounded.Add,
                        actionLabel = "Add to queue",
                        onAction = { onAdd(track) },
                    )
                }
            }
        }
    }
}

@Composable
private fun QueuePanel(player: PlayerUi, onJump: (Int) -> Unit, onRemove: (Int) -> Unit) {
    val state = rememberLazyListState()
    LaunchedEffect(Unit) { if (player.currentIndex > 0) state.scrollToItem(player.currentIndex) }
    Column(Modifier.fillMaxSize().glass()) {
        Text("Up next", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 18.dp, top = 16.dp, bottom = 4.dp))
        if (player.queue.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Message("Nothing queued yet.\nTap + on a song to add it.") }
        } else LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = PaddingValues(bottom = 8.dp)) {
            itemsIndexed(player.queue, key = { i, e -> "$i-${e.videoId}" }) { _, e ->
                TrackRow(
                    title = e.title,
                    subtitle = e.artist,
                    imageUrl = e.imageUrl,
                    active = e.index == player.currentIndex,
                    explicit = false,
                    onClick = { onJump(e.index) },
                    actionIcon = Icons.Rounded.Close,
                    actionLabel = "Remove",
                    onAction = { onRemove(e.index) },
                    dim = e.index < player.currentIndex,
                )
            }
        }
    }
}

@Composable
private fun TrackRow(
    title: String,
    subtitle: String,
    imageUrl: String?,
    active: Boolean,
    explicit: Boolean,
    onClick: () -> Unit,
    actionIcon: ImageVector,
    actionLabel: String,
    onAction: () -> Unit,
    dim: Boolean = false,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp).clip(RoundedCornerShape(16.dp))
            .then(if (active) Modifier.background(Glass.FillStrong) else Modifier)
            .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(imageUrl, 50.dp, 10.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (active) {
                    Icon(Icons.Rounded.GraphicEq, null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                }
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (dim) Glass.TextDim else Color.White, modifier = Modifier.weight(1f, fill = false))
                if (explicit) {
                    Spacer(Modifier.width(6.dp))
                    Text("E", style = MaterialTheme.typography.labelSmall, color = Color.Black,
                        modifier = Modifier.clip(RoundedCornerShape(3.dp)).background(Glass.TextDim).padding(horizontal = 4.dp))
                }
            }
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = Glass.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onClick = onAction) { Icon(actionIcon, actionLabel, tint = Glass.TextDim) }
    }
}

@Composable
private fun PlayerBar(p: PlayerUi, vm: MainViewModel) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    val duration = p.durationMs.coerceAtLeast(1)
    val fraction = dragging ?: (p.positionMs.toFloat() / duration).coerceIn(0f, 1f)

    Column(Modifier.fillMaxWidth().glass(radius = 26.dp, strong = true).padding(start = 12.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Cover(p.imageUrl, 56.dp, 12.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(p.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(p.error ?: p.artist, style = MaterialTheme.typography.bodyMedium, color = Glass.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = vm::previous, enabled = p.hasPrevious) { Icon(Icons.Rounded.SkipPrevious, "Previous", tint = Color.White, modifier = Modifier.size(30.dp)) }
            Box(
                Modifier.size(48.dp).clip(CircleShape).background(Color.White).clickable(onClick = vm::togglePlay),
                contentAlignment = Alignment.Center,
            ) {
                if (p.isBuffering && !p.isPlaying) CircularProgressIndicator(color = Color.Black, strokeWidth = 2.5.dp, modifier = Modifier.size(22.dp))
                else Icon(if (p.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (p.isPlaying) "Pause" else "Play", tint = Color.Black, modifier = Modifier.size(30.dp))
            }
            IconButton(onClick = vm::next, enabled = p.hasNext) {
                Icon(Icons.Rounded.SkipNext, "Next", tint = if (p.hasNext) Color.White else Glass.TextDim, modifier = Modifier.size(30.dp))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 4.dp)) {
            Text(formatTime((fraction * duration).toLong()), style = MaterialTheme.typography.labelSmall, color = Glass.TextDim, modifier = Modifier.width(40.dp))
            Slider(
                value = fraction,
                onValueChange = { dragging = it },
                onValueChangeFinished = { dragging?.let { vm.seekTo((it * duration).toLong()) }; dragging = null },
                colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color.White.copy(alpha = 0.2f)),
                modifier = Modifier.weight(1f).height(32.dp),
            )
            Text(formatTime(p.durationMs), style = MaterialTheme.typography.labelSmall, color = Glass.TextDim,
                modifier = Modifier.width(40.dp).padding(start = 6.dp))
        }
    }
}

@Composable
private fun Cover(url: String?, size: androidx.compose.ui.unit.Dp, radius: androidx.compose.ui.unit.Dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(radius)).background(Glass.FillStrong), contentAlignment = Alignment.Center) {
        if (url == null) Icon(Icons.Rounded.MusicNote, null, tint = Glass.TextDim)
        else AsyncImage(
            model = ImageRequest.Builder(LocalContext.current).data(url).crossfade(true).build(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun Message(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, color = Glass.TextDim,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(24.dp))
}

private fun formatTime(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}
