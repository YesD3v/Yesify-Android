package com.yesd3v.yesify.ui

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.hazeGlass
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

@Composable
fun YesifyApp(vm: MainViewModel) {
    val tab by vm.tab.collectAsStateWithLifecycle()
    val player by vm.player.collectAsStateWithLifecycle()
    val nowPlaying by vm.nowPlaying.collectAsStateWithLifecycle()
    val stack by vm.stack(tab).collectAsStateWithLifecycle()
    val haze = rememberHazeState()
    val saveable = rememberSaveableStateHolder()

    BackHandler(enabled = nowPlaying || stack.isNotEmpty() || tab != Tab.Home) { vm.back() }

    Box(Modifier.fillMaxSize().background(Glass.Backdrop)) {
        // Everything the glass bars sit on (and blur).
        Box(Modifier.fillMaxSize().hazeSource(haze)) {
            Backdrop(player.track?.imageUrl)
            AnimatedContent(tab, transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(150)) }, label = "tab") { t ->
                val pages by vm.stack(t).collectAsStateWithLifecycle()
                val top = pages.lastOrNull()
                AnimatedContent(
                    top,
                    transitionSpec = {
                        val forward = (targetState?.let { pages.indexOf(it) } ?: -1) > (initialState?.let { pages.indexOf(it) } ?: -1)
                        if (forward) slideInHorizontally { it / 3 } + fadeIn() togetherWith fadeOut(tween(150))
                        else fadeIn(tween(200)) togetherWith slideOutHorizontally { it / 3 } + fadeOut()
                    },
                    contentKey = { it?.request?.let { r -> System.identityHashCode(r) } ?: -1 },
                    label = "page",
                ) { page ->
                    // Each tab and page keeps its scroll position while you're elsewhere.
                    saveable.SaveableStateProvider(page?.let { "$t/${System.identityHashCode(it.request)}" } ?: "$t") {
                        if (page != null) {
                            val live = pages.firstOrNull { it.request === page.request } ?: page
                            PageScreen(live, vm)
                        } else when (t) {
                            Tab.Home -> HomeScreen(vm)
                            Tab.Explore -> ExploreScreen(vm)
                            Tab.Library -> LibraryScreen(vm)
                            Tab.Search -> SearchScreen(vm)
                        }
                    }
                }
            }
        }

        // Floating glass: mini player over the tab bar (with the round Search button beside it).
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(start = 14.dp, end = 14.dp, bottom = 6.dp)) {
            AnimatedVisibility(player.track != null, enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
                MiniPlayer(player, haze, vm)
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                TabBar(tab, haze, vm::selectTab, Modifier.weight(1f))
                Spacer(Modifier.width(10.dp))
                SearchButton(tab == Tab.Search, haze) { vm.selectTab(Tab.Search) }
            }
        }

        AnimatedVisibility(nowPlaying && player.track != null, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
            NowPlayingScreen(vm)
        }
    }
}

/** The playing song's cover, blurred and darkened behind everything (as on desktop). */
@Composable
fun Backdrop(imageUrl: String?, dim: Float = 0.6f) {
    val context = LocalContext.current
    Crossfade(imageUrl, animationSpec = tween(800), label = "backdrop") { url ->
        Box(Modifier.fillMaxSize()) {
            if (url != null) {
                val canBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                AsyncImage(
                    // Before Android 12 there's no blur: a tiny image stretched to full screen looks blurred anyway.
                    model = ImageRequest.Builder(context).data(url).size(if (canBlur) 160 else 16).build(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().then(if (canBlur) Modifier.blur(80.dp) else Modifier),
                )
            } else {
                // Nothing playing yet: the desktop's default purple-red backdrop.
                Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF5B0F3F), Color(0xFF2A1260), Color(0xFF0B0B0F)))))
            }
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                0f to Color.Black.copy(alpha = dim * 0.7f),
                0.5f to Color.Black.copy(alpha = dim),
                1f to Color.Black.copy(alpha = (dim + 0.25f).coerceAtMost(0.95f)),
            )))
        }
    }
}

// ==================================================================== liquid glass

@Composable
private fun rememberGlass(radius: Int): GlassStyle = remember(radius) {
    GlassStyle.regular.then {
        shape(RoundedCornerShape(radius.dp))
        tint(Color.Black.copy(alpha = 0.18f))
    }
}

@Composable
private fun TabBar(selected: Tab, haze: HazeState, onSelect: (Tab) -> Unit, modifier: Modifier) {
    Row(
        modifier.height(64.dp).hazeGlass(HazeInput.Backdrop(haze), rememberGlass(32)).padding(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TabItem(Icons.Rounded.Home, "Home", selected == Tab.Home, Modifier.weight(1f)) { onSelect(Tab.Home) }
        TabItem(Icons.Rounded.Explore, "Explore", selected == Tab.Explore, Modifier.weight(1f)) { onSelect(Tab.Explore) }
        TabItem(Icons.Rounded.LibraryMusic, "Library", selected == Tab.Library, Modifier.weight(1f)) { onSelect(Tab.Library) }
    }
}

@Composable
private fun TabItem(icon: ImageVector, label: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.fillMaxHeight().clip(RoundedCornerShape(27.dp))
            .then(if (on) Modifier.background(Color.White.copy(alpha = 0.16f)) else Modifier)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, label, tint = if (on) Color.White else Color.White.copy(alpha = 0.7f), modifier = Modifier.size(25.dp))
        Text(label, fontSize = 11.sp, fontWeight = if (on) FontWeight.ExtraBold else FontWeight.SemiBold, color = if (on) Color.White else Color.White.copy(alpha = 0.7f))
    }
}

@Composable
private fun SearchButton(on: Boolean, haze: HazeState, onClick: () -> Unit) {
    Box(
        Modifier.size(64.dp).hazeGlass(HazeInput.Backdrop(haze), rememberGlass(32))
            .clip(CircleShape).then(if (on) Modifier.background(Color.White.copy(alpha = 0.16f)) else Modifier).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(Icons.Rounded.Search, "Search", tint = Color.White, modifier = Modifier.size(28.dp)) }
}

@Composable
private fun MiniPlayer(p: PlayerUi, haze: HazeState, vm: MainViewModel) {
    val track = p.track ?: return
    Box(
        Modifier.fillMaxWidth().height(62.dp).hazeGlass(HazeInput.Backdrop(haze), rememberGlass(31))
            .clip(RoundedCornerShape(31.dp))
            .clickable { vm.openNowPlaying(NowPlayingMode.Cover) }
            .pointerInput(Unit) { detectVerticalDragGestures { _, d -> if (d < -12) vm.openNowPlaying() } },
    ) {
        Row(Modifier.fillMaxSize().padding(start = 8.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Cover(track.imageUrl, 46.dp, 23.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(track.title, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(p.error ?: track.artist, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = Glass.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box(Modifier.size(46.dp).clip(CircleShape).clickable(onClick = vm::togglePlay), Alignment.Center) {
                if (p.isBuffering && !p.isPlaying) CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp, modifier = Modifier.size(22.dp))
                else Icon(if (p.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (p.isPlaying) "Pause" else "Play", tint = Color.White, modifier = Modifier.size(32.dp))
            }
            Box(Modifier.size(46.dp).clip(CircleShape).clickable(enabled = p.hasNext, onClick = vm::next), Alignment.Center) {
                Icon(Icons.Rounded.SkipNext, "Next", tint = if (p.hasNext) Color.White else Glass.TextDim, modifier = Modifier.size(30.dp))
            }
        }
        // How far into the song, as a hairline along the bottom.
        val f = if (p.durationMs > 0) (p.positionMs.toFloat() / p.durationMs).coerceIn(0f, 1f) else 0f
        Box(Modifier.align(Alignment.BottomStart).padding(horizontal = 26.dp).fillMaxWidth().height(2.dp)) {
            Box(Modifier.fillMaxWidth(f).fillMaxHeight().clip(CircleShape).background(Color.White.copy(alpha = 0.7f)))
        }
    }
}
