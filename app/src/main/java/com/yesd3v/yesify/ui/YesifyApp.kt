// SPDX-FileCopyrightText: 2026 YesD3v
// SPDX-License-Identifier: GPL-3.0-only

package com.yesd3v.yesify.ui

import androidx.compose.ui.draw.alpha
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.Crossfade
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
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

/** The shared-element scopes the mini player and the full player use to morph into each other. */
@OptIn(ExperimentalSharedTransitionApi::class)
class PlayerMorph(val shared: SharedTransitionScope, val visibility: AnimatedVisibilityScope)

val LocalPlayerMorph = staticCompositionLocalOf<PlayerMorph?> { null }

/** How the player's pieces travel between the mini player and the full player. */
@OptIn(ExperimentalSharedTransitionApi::class)
val PlayerBounds = BoundsTransform { _, _ -> spring(dampingRatio = 0.86f, stiffness = 320f) }

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.playerShared(key: String, bounds: Boolean = false): Modifier {
    val morph = LocalPlayerMorph.current ?: return this
    return with(morph.shared) {
        if (bounds) this@playerShared.sharedBounds(rememberSharedContentState(key), morph.visibility, boundsTransform = PlayerBounds,
            enter = fadeIn(tween(220)), exit = fadeOut(tween(180)))
        else this@playerShared.sharedElement(rememberSharedContentState(key), morph.visibility, boundsTransform = PlayerBounds)
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun YesifyApp(vm: MainViewModel) {
    val tab by vm.tab.collectAsStateWithLifecycle()
    val player by vm.player.collectAsStateWithLifecycle()
    val nowPlaying by vm.nowPlaying.collectAsStateWithLifecycle()
    val stack by vm.stack(tab).collectAsStateWithLifecycle()
    val settingsOpen by vm.settings.collectAsStateWithLifecycle()
    val haze = rememberHazeState()
    val saveable = rememberSaveableStateHolder()
    val brightness by com.yesd3v.yesify.data.Prefs.brightness.collectAsStateWithLifecycle()
    LookSync(player.track?.imageUrl)

    BackHandler(enabled = settingsOpen || nowPlaying || stack.isNotEmpty() || tab != Tab.Home) { vm.back() }

    SharedTransitionLayout(Modifier.fillMaxSize().background(Glass.Backdrop)) {
        Box(Modifier.fillMaxSize()) {
            // Everything the glass pills sit on (and blur).
            Box(Modifier.fillMaxSize().hazeSource(haze)) {
                Backdrop(player.track?.imageUrl, dim = 0.85f - 0.5f * brightness)
                AnimatedContent(
                    tab,
                    transitionSpec = {
                        // Slide the way you moved along the tab bar, with a fade.
                        val dir = if (targetState.ordinal > initialState.ordinal) 1 else -1
                        (slideInHorizontally(spring(stiffness = 420f, dampingRatio = 0.9f)) { dir * it / 5 } + fadeIn(tween(260))) togetherWith
                            (slideOutHorizontally(tween(220)) { -dir * it / 8 } + fadeOut(tween(160)))
                    },
                    label = "tab",
                ) { t ->
                    val pages by vm.stack(t).collectAsStateWithLifecycle()
                    val top = pages.lastOrNull()
                    AnimatedContent(
                        top,
                        transitionSpec = {
                            val forward = (targetState?.let { pages.indexOf(it) } ?: -1) > (initialState?.let { pages.indexOf(it) } ?: -1)
                            if (forward) (slideInHorizontally(spring(stiffness = 380f, dampingRatio = 0.88f)) { it / 3 } + fadeIn()) togetherWith
                                (scaleOut(targetScale = 0.94f) + fadeOut(tween(180)))
                            else (scaleIn(initialScale = 0.94f) + fadeIn(tween(240))) togetherWith (slideOutHorizontally { it / 3 } + fadeOut())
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
                                Tab.Radio -> RadioScreen(vm)
                                Tab.Library -> LibraryScreen(vm)
                                Tab.Search -> SearchScreen(vm)
                            }
                        }
                    }
                }
            }

            // Two floating glass pills: the mini player over the tab bar.
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 4.dp)) {
                AnimatedVisibility(
                    player.track != null && !nowPlaying,
                    enter = slideInVertically(spring(dampingRatio = 0.75f, stiffness = 380f)) { it * 2 } + fadeIn(),
                    exit = fadeOut(tween(150)),
                ) {
                    CompositionLocalProvider(LocalPlayerMorph provides PlayerMorph(this@SharedTransitionLayout, this)) {
                        Column {
                            MiniPlayer(player, haze, vm)
                            Spacer(Modifier.height(10.dp))
                        }
                    }
                }
                TabBar(tab, haze, vm::selectTab)
            }

            AnimatedVisibility(nowPlaying && player.track != null, enter = fadeIn(tween(200)), exit = fadeOut(tween(220))) {
                CompositionLocalProvider(LocalPlayerMorph provides PlayerMorph(this@SharedTransitionLayout, this)) {
                    NowPlayingScreen(vm)
                }
            }

            SettingsScreen(vm)
            ImportSheet(vm)
            PlaylistDialogs(vm)
            ToastHost(vm)
            MoveScreen()
            UpdateScreen()
        }
    }
}

/** Import from Spotify: paste a link, then watch its songs being found on YouTube Music. */
@Composable
private fun ImportSheet(vm: MainViewModel) {
    val ui by vm.import.collectAsStateWithLifecycle()
    val jobs by vm.importJobs.collectAsStateWithLifecycle()
    val job = jobs.firstOrNull { it.key == ui.watching }
    // Android 13+: ask once to show notifications, so a finished import can say so.
    val askNotify = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { vm.runImport() }
    val context = LocalContext.current
    fun startImport() {
        val needs = Build.VERSION.SDK_INT >= 33 && androidx.core.content.ContextCompat.checkSelfPermission(
            context, android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        if (needs && com.yesd3v.yesify.data.Spotify.parseLink(ui.link) != null) askNotify.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        else vm.runImport()
    }
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    // A Spotify link already copied fills itself in.
    androidx.compose.runtime.LaunchedEffect(ui.open) {
        if (ui.open && ui.link.isEmpty()) {
            @Suppress("DEPRECATION")
            clipboard.getText()?.text?.takeIf { com.yesd3v.yesify.data.Spotify.parseLink(it) != null }?.let(vm::onImportLink)
        }
    }
    if (ui.open) BackHandler { vm.dismissImport() }

    AnimatedVisibility(ui.open, enter = fadeIn(tween(200)), exit = fadeOut(tween(200))) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).pointerInput(Unit) { detectTapGestures { vm.dismissImport() } })
    }
    Box(Modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(
            ui.open,
            enter = slideInVertically(spring(dampingRatio = 0.82f, stiffness = 380f)) { it } + fadeIn(),
            exit = slideOutVertically(tween(220)) { it } + fadeOut(tween(200)),
        ) {
            Column(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(10.dp)
                    .clip(RoundedCornerShape(30.dp)).background(Color(0xF2181820))
                    .pointerInput(Unit) { detectTapGestures { } } // taps inside don't close it
                    .padding(22.dp),
            ) {
                Text("Import from Spotify", fontWeight = FontWeight.Black, fontSize = 24.sp)
                Text("Paste a link to a public playlist, album or song. Its songs are found on YouTube Music and saved to your Library.",
                    color = Glass.TextDim, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp, bottom = 16.dp))
                AnimatedContent(ui.watching != null, transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(150)) using SizeTransform(clip = false) }, label = "importStage") { running ->
                    if (!running) Column {
                        androidx.compose.material3.TextField(
                            ui.link, vm::onImportLink, singleLine = true, placeholder = { Text("open.spotify.com/playlist/…") },
                            shape = RoundedCornerShape(16.dp),
                            colors = androidx.compose.material3.TextFieldDefaults.colors(
                                focusedContainerColor = Glass.FillStrong, unfocusedContainerColor = Glass.Fill,
                                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, cursorColor = Color.White,
                            ),
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Go),
                            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onGo = { startImport() }),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        AnimatedVisibility(ui.error != null) {
                            Text(ui.error.orEmpty(), color = Color(0xFFFF8A80), fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.padding(top = 10.dp))
                        }
                        Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PillButton("Paste", Icons.Rounded.ContentPaste, false, Modifier.weight(1f)) {
                                @Suppress("DEPRECATION")
                                clipboard.getText()?.text?.let(vm::onImportLink)
                            }
                            PillButton("Import", Icons.Rounded.Download, true, Modifier.weight(1f)) { startImport() }
                        }
                    } else Column {
                        job?.name?.let { Text(it, fontWeight = FontWeight.Black, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        Text(job?.stage.orEmpty(), fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Glass.TextDim)
                        val total = job?.total ?: 0
                        val done = job?.done ?: 0
                        val f = if (total > 0) done.toFloat() / total else 0f
                        val shown by animateFloatAsState(f, tween(300), label = "importProgress")
                        if (total > 0) {
                            androidx.compose.material3.LinearProgressIndicator(
                                progress = { shown }, color = Color.White, trackColor = Color.White.copy(alpha = 0.18f),
                                modifier = Modifier.fillMaxWidth().padding(top = 14.dp).height(6.dp).clip(CircleShape),
                            )
                            Text("$done of $total songs", color = Glass.TextDim, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                        } else androidx.compose.material3.LinearProgressIndicator(
                            color = Color.White, trackColor = Color.White.copy(alpha = 0.18f),
                            modifier = Modifier.fillMaxWidth().padding(top = 14.dp).height(6.dp).clip(CircleShape),
                        )
                        Text("You can leave this: the import carries on in the background and you'll get a notification when it's done.",
                            color = Glass.TextDim, fontSize = 13.sp, modifier = Modifier.padding(top = 14.dp))
                        Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PillButton("Cancel", Icons.Rounded.Close, false, Modifier.weight(1f)) { ui.watching?.let(vm::cancelImport) }
                            PillButton("Hide", Icons.Rounded.KeyboardArrowDown, true, Modifier.weight(1f)) { vm.dismissImport() }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Behind everything. Liquid glass: the playing song's cover, blurred and darkened (as on desktop). Halftone:
 * near black, with a wash of the cover in the accent color at the top.
 */
@Composable
fun Backdrop(imageUrl: String?, dim: Float = 0.6f) {
    val context = LocalContext.current
    if (Look.halftone) {
        val accent by androidx.compose.animation.animateColorAsState(Look.accent, tween(700), label = "wash")
        Box(Modifier.fillMaxSize().background(Glass.Backdrop)) {
            Crossfade(imageUrl, animationSpec = tween(900), label = "wash") { url ->
                if (url != null) AsyncImage(
                    model = ImageRequest.Builder(context).data(url).size(96).build(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    // The cover's light and dark, in the accent color.
                    colorFilter = androidx.compose.ui.graphics.ColorFilter.colorMatrix(washMatrix(accent)),
                    alpha = 0.42f,
                    modifier = Modifier.fillMaxWidth().fillMaxHeight(0.7f)
                        .then(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Modifier.blur(70.dp) else Modifier),
                )
            }
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                0f to Glass.Backdrop.copy(alpha = 0.1f), 0.45f to Glass.Backdrop.copy(alpha = 0.75f), 0.7f to Glass.Backdrop,
            )))
        }
        return
    }
    Crossfade(imageUrl, animationSpec = tween(900), label = "backdrop") { url ->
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

/** Grey from a picture's brightness, then that grey in [c]. */
private fun washMatrix(c: Color) = androidx.compose.ui.graphics.ColorMatrix(floatArrayOf(
    0.299f * c.red, 0.587f * c.red, 0.114f * c.red, 0f, 0f,
    0.299f * c.green, 0.587f * c.green, 0.114f * c.green, 0f, 0f,
    0.299f * c.blue, 0.587f * c.blue, 0.114f * c.blue, 0f, 0f,
    0f, 0f, 0f, 1f, 0f,
))

// ==================================================================== glass pills

/** Dark liquid glass: what scrolls under it shows through, blurred and darkened. */
@Composable
private fun rememberGlass(radius: Int): GlassStyle = remember(radius) {
    GlassStyle.regular.then {
        shape(RoundedCornerShape(radius.dp))
        tint(Color.Black.copy(alpha = 0.42f))
    }
}

/** A floating bar: liquid glass over what scrolls under it, or Halftone's solid dark pill. */
@Composable
private fun Modifier.bar(haze: HazeState, radius: Int): Modifier =
    if (Look.halftone) this.clip(RoundedCornerShape(radius.dp)).background(Glass.Bar)
    else this.hazeGlass(HazeInput.Backdrop(haze), rememberGlass(radius))

private data class TabSpec(val tab: Tab, val icon: ImageVector, val label: String)

private val Tabs = listOf(
    TabSpec(Tab.Home, Icons.Rounded.Home, "Home"),
    TabSpec(Tab.Explore, Icons.Rounded.Explore, "Explore"),
    TabSpec(Tab.Radio, Icons.Rounded.Radio, "Radio"),
    TabSpec(Tab.Library, Icons.Rounded.LibraryMusic, "Library"),
    TabSpec(Tab.Search, Icons.Rounded.Search, "Search"),
)

/** Five tabs, icon over label; the selected one sits in a darker pill that slides between them. */
@Composable
private fun TabBar(selected: Tab, haze: HazeState, onSelect: (Tab) -> Unit) {
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(66.dp).bar(haze, 33).padding(5.dp),
    ) {
        val slot = maxWidth / Tabs.size
        val index = Tabs.indexOfFirst { it.tab == selected }
        val x by animateDpAsState(slot * index, spring(dampingRatio = 0.72f, stiffness = 380f), label = "tabPill")
        Box(
            Modifier.offset(x = x).width(slot).fillMaxHeight().clip(RoundedCornerShape(28.dp))
                .background(if (Look.halftone) Glass.Selected else Color.Black.copy(alpha = 0.38f)),
        )
        Row(Modifier.fillMaxSize()) {
            Tabs.forEach { spec -> TabItem(spec, spec.tab == selected, Modifier.weight(1f)) { onSelect(spec.tab) } }
        }
    }
}

@Composable
private fun TabItem(spec: TabSpec, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val tint by androidx.compose.animation.animateColorAsState(if (on) Glass.Accent else Color.White.copy(alpha = 0.6f), tween(250), label = "tabTint")
    // The newly selected icon gives a little hop.
    val hop by animateFloatAsState(if (on) 1.12f else 1f, spring(dampingRatio = 0.4f, stiffness = Spring.StiffnessMedium), label = "tabHop")
    Column(
        modifier.fillMaxHeight().bounceClick(0.82f, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(spec.icon, spec.label, tint = tint, modifier = Modifier.size(25.dp).graphicsLayer { scaleX = hop; scaleY = hop })
        Text(spec.label, fontSize = 10.5.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.SemiBold, color = tint, maxLines = 1)
    }
}

/** Cover, title over artist, then play/pause and next. Tap (or swipe up) for the full player. */
@Composable
private fun MiniPlayer(p: PlayerUi, haze: HazeState, vm: MainViewModel) {
    val track = p.track ?: return
    Box(
        Modifier.playerShared("player", bounds = true).fillMaxWidth().height(60.dp)
            .bar(haze, 30)
            .bounceClick(0.97f) { vm.openNowPlaying(NowPlayingMode.Cover) }
            .pointerInput(Unit) { detectVerticalDragGestures { _, d -> if (d < -12) vm.openNowPlaying() } },
    ) {
        Row(Modifier.fillMaxSize().padding(start = 10.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            // Cover and title slide to the next song's when it changes.
            AnimatedContent(
                track,
                Modifier.weight(1f),
                transitionSpec = {
                    (slideInVertically(spring(dampingRatio = 0.8f, stiffness = 400f)) { it / 2 } + fadeIn()) togetherWith
                        (slideOutVertically { -it / 2 } + fadeOut()) using SizeTransform(clip = false)
                },
                contentKey = { it.videoId },
                label = "miniTrack",
            ) { t ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Cover(t.imageUrl, 42.dp, 8.dp, modifier = Modifier.playerShared("cover:" + t.videoId))
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(t.title, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(p.error ?: t.artist, fontWeight = FontWeight.Medium, fontSize = 13.sp, color = Glass.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Box(Modifier.size(48.dp).bounceClick(0.8f, onClick = vm::togglePlay), Alignment.Center) {
                val spin = slowLoadingAlpha(p.isBuffering && !p.isPlaying, p.track?.videoId)
                if (spin < 1f) PlayPauseIcon(p.isPlaying, Glass.Accent, Modifier.size(28.dp).alpha(1f - spin))
                if (spin > 0f) CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp, modifier = Modifier.size(22.dp).alpha(spin))
            }
            Box(Modifier.size(48.dp).bounceClick(0.8f, enabled = p.hasNext, onClick = vm::next), Alignment.Center) {
                Icon(Icons.Rounded.FastForward, "Next", tint = if (p.hasNext) Color.White else Glass.TextDim, modifier = Modifier.size(34.dp))
            }
        }
    }
}

@Suppress("unused")
private val keepCircle = CircleShape
