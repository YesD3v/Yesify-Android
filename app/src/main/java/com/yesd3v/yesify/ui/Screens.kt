// SPDX-FileCopyrightText: 2026 YesD3v
// SPDX-License-Identifier: GPL-3.0-only

package com.yesd3v.yesify.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.remember
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import com.yesd3v.yesify.data.Prefs
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.yesd3v.yesify.data.HomeItem
import com.yesd3v.yesify.data.HomeSection
import com.yesd3v.yesify.data.ItemKind
import com.yesd3v.yesify.data.Library
import com.yesd3v.yesify.data.MusicPage
import com.yesd3v.yesify.data.Radios
import com.yesd3v.yesify.data.UserPlaylist
import com.yesd3v.yesify.data.entryKey
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem

@Composable
fun rememberSongMenu(vm: MainViewModel): SongMenuActions {
    val mine by vm.playlists.collectAsStateWithLifecycle()
    val saved by vm.saved.collectAsStateWithLifecycle()
    val lists = saved.filter { it.kind == ItemKind.Playlist && it.id != null }
    return SongMenuActions(
        playNext = vm::playNext,
        addToQueue = vm::addToQueue,
        startRadio = { vm.startRadio(it) },
        toggleLike = vm::toggleLike,
        isLiked = { vm.library.isLiked(it.videoId) },
        goToArtist = vm::openArtist,
        goToAlbum = vm::openAlbum,
        download = { vm.download(listOf(it)) },
        removeDownload = { vm.removeDownloads(listOf(it)) },
        playlists = PlaylistActions(mine, vm::addToPlaylist, { vm.newPlaylist(it) }, lists, vm::addToSaved),
        notInterested = { vm.notInterested(it) },
    )
}

/** Holding down a tile: add it to a playlist, save it, start it... */
@Composable
fun rememberItemMenu(vm: MainViewModel): ItemMenuActions {
    val songs = rememberSongMenu(vm)
    return ItemMenuActions(
        songs = songs,
        play = vm::openItem,
        isSaved = vm::isSaved,
        toggleSave = vm::toggleSave,
        deletePlaylist = { id -> vm.library.playlist(id)?.let(vm::askDeletePlaylist) },
        notInterested = { vm.notInterested(it) },
    )
}

// ==================================================================== Home

@Composable
fun HomeScreen(vm: MainViewModel) {
    val home by vm.home.collectAsStateWithLifecycle()
    val player by vm.player.collectAsStateWithLifecycle()
    val menu = rememberSongMenu(vm)
    val itemMenu = rememberItemMenu(vm)
    val history by vm.library.history.collectAsStateWithLifecycle()
    val hiddenSongs by Prefs.hiddenSongs.collectAsStateWithLifecycle()
    val hiddenItems by Prefs.hiddenItems.collectAsStateWithLifecycle()
    val sections = remember(home.sections, hiddenSongs, hiddenItems) { vm.visibleHome(home.sections) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = BottomChrome)) {
        item {
            Column(Modifier.statusBarsPadding()) {
                LargeTitle(home.greeting.ifEmpty { "Home" }) {
                    if (home.building) CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp, modifier = Modifier.size(22.dp).padding(end = 4.dp))
                    else IconButton(onClick = vm::buildHome) { Icon(Icons.Rounded.Refresh, "New picks", tint = Color.White) }
                    IconButton(onClick = vm::openSettings) { Icon(Icons.Rounded.Settings, "Settings", tint = Color.White) }
                }
                if (home.sections.isNotEmpty() || home.stats != null)
                    MyMixHero(player.track?.imageUrl ?: history.firstOrNull()?.track?.imageUrl, player.isPlaying, vm::playMyMix)
                home.stats?.let { Spacer(Modifier.height(8.dp)); StatsCard(it) }
            }
        }
        home.message?.let { item { Message(it) } }
        if (home.sections.isEmpty() && home.building) item { SkeletonRows() }
        if (home.stats == null && home.sections.isNotEmpty()) item {
            Text("Play a few songs and Home fills up with mixes and artists picked for you.",
                style = MaterialTheme.typography.bodyMedium, color = Glass.TextDim, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
        }
        items(sections, key = { "h:" + it.title }) { s ->
            SectionView(s, vm::openItem, { vm.openMore(s) }, menu, player.track?.videoId, itemMenu)
        }
    }
}

/** Your listening in numbers, like the desktop's landing ring. */
@Composable
private fun StatsCard(stats: Library.Stats) {
    val hours = when {
        stats.hours < 1 -> "${(stats.hours * 60).toInt()} min"
        stats.hours < 10 -> "%.1fh".format(stats.hours)
        else -> "${stats.hours.toInt()}h"
    }
    Row(Modifier.padding(horizontal = 16.dp).fillMaxWidth().glass(22.dp).padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("${stats.songs} ${if (stats.songs == 1) "song" else "songs"}", fontWeight = FontWeight.Black, fontSize = 26.sp)
            Text("$hours of music", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Glass.TextDim)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text("${stats.plays} ${if (stats.plays == 1) "play" else "plays"}", fontWeight = FontWeight.Bold)
            stats.onRepeat?.let { Text("On repeat: $it", color = Glass.TextDim, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

/** Placeholder rows while the first Home is on its way. */
@Composable
private fun SkeletonRows() {
    Column {
        repeat(3) {
            Box(Modifier.padding(start = 20.dp, top = 26.dp, bottom = 12.dp).size(180.dp, 22.dp).clip(RoundedCornerShape(8.dp)).background(Glass.Fill))
            Row(Modifier.padding(start = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                repeat(3) { Box(Modifier.size(156.dp).clip(RoundedCornerShape(12.dp)).background(Glass.Fill)) }
            }
        }
    }
}

// ==================================================================== Explore

@Composable
fun ExploreScreen(vm: MainViewModel) {
    val sections by vm.explore.collectAsStateWithLifecycle()
    val error by vm.exploreError.collectAsStateWithLifecycle()
    val player by vm.player.collectAsStateWithLifecycle()
    val menu = rememberSongMenu(vm)
    val itemMenu = rememberItemMenu(vm)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = BottomChrome)) {
        item { LargeTitle("Explore", Modifier.statusBarsPadding()) }
        item {
            Text("New releases, charts, moods and genres from YouTube Music", style = MaterialTheme.typography.bodyMedium,
                color = Glass.TextDim, modifier = Modifier.padding(horizontal = 20.dp))
        }
        error?.let { item { Message(it, Modifier.clickable { vm.loadExplore() }) } }
        if (sections.isEmpty() && error == null) item { SkeletonRows() }
        items(sections, key = { "e:" + it.title }) { s -> SectionView(s, vm::openItem, { vm.openMore(s) }, menu, player.track?.videoId, itemMenu) }
    }
}

// ==================================================================== Library

@Composable
fun LibraryScreen(vm: MainViewModel) {
    val liked by vm.liked.collectAsStateWithLifecycle()
    val saved by vm.saved.collectAsStateWithLifecycle()
    val history by vm.library.history.collectAsStateWithLifecycle()
    val downloaded by vm.downloads.tracks.collectAsStateWithLifecycle()
    val importing by vm.importJobs.collectAsStateWithLifecycle()
    val mine by vm.playlists.collectAsStateWithLifecycle()
    val itemMenu = rememberItemMenu(vm)
    var filter by rememberSaveable { mutableStateOf<ItemKind?>(null) }
    val shown = saved.filter { filter == null || it.kind == filter }
    val mineShown = if (filter == null || filter == ItemKind.Playlist) mine else emptyList()
    val recent = history.map { it.track }.distinctBy { it.videoId }.take(20)

    LazyVerticalGrid(GridCells.Adaptive(156.dp), Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = BottomChrome),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            LargeTitle("Library", Modifier.statusBarsPadding().offset(x = (-16).dp)) {
                IconButton(onClick = vm::openSettings, modifier = Modifier.offset(x = 16.dp)) { Icon(Icons.Rounded.Settings, "Settings", tint = Color.White) }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LibraryRow("New playlist", "Songs, radios, albums and playlists, together", {
                    Box(Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)).background(Brush.linearGradient(listOf(Color(0xFF3B2A7A), Color(0xFF7A2A5E)))), Alignment.Center) {
                        Icon(Icons.Rounded.Add, null, tint = Color.White)
                    }
                }) { vm.newPlaylist() }
                LibraryRow("Liked Songs", "${liked.size} ${if (liked.size == 1) "song" else "songs"}", { LikedCover(52.dp) }) { vm.openLiked() }
                if (recent.isNotEmpty()) LibraryRow("Recently played", "${recent.size} songs", {
                    Box(Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)).background(Glass.FillStrong), Alignment.Center) { Icon(Icons.Rounded.History, null, tint = Color.White) }
                }) { vm.open(PageRequest(ItemKind.Playlist, "recent", "Recently played", subtitle = "What you've played lately", tracks = recent)) }
                LibraryRow("Downloads", if (downloaded.isEmpty()) "Songs you download play without internet" else "${downloaded.size} ${if (downloaded.size == 1) "song" else "songs"} on this phone", {
                    Box(Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)).background(Brush.linearGradient(listOf(Color(0xFF0E7C66), Color(0xFF2BB673)))), Alignment.Center) {
                        Icon(Icons.Rounded.DownloadForOffline, null, tint = Color.White)
                    }
                }) { vm.openDownloads() }
                // Imports running in the background, with how far along they are.
                importing.filter { it.kind != "track" }.forEach { job ->
                    androidx.compose.runtime.key(job.key) {
                        val f by animateFloatAsState(if (job.total > 0) job.done.toFloat() / job.total else 0f, label = "importRow")
                        LibraryRow(job.name ?: "Importing from Spotify",
                            if (job.total > 0) "Importing \u00b7 ${job.done} of ${job.total} songs" else "Reading from Spotify\u2026", {
                                Box(Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)).background(Glass.FillStrong), Alignment.Center) {
                                    if (job.total > 0) CircularProgressIndicator(progress = { f }, color = Color.White, trackColor = Color.White.copy(alpha = 0.2f),
                                        strokeWidth = 3.dp, modifier = Modifier.size(28.dp))
                                    else CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp, modifier = Modifier.size(28.dp))
                                }
                            }) { }
                    }
                }
                LibraryRow("Import from Spotify", "Paste a playlist, album or song link", {
                    Box(Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)).background(Glass.FillStrong), Alignment.Center) { Icon(Icons.Rounded.Link, null, tint = Color.White) }
                }) { vm.showImport() }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                listOf(null to "All", ItemKind.Playlist to "Playlists", ItemKind.Album to "Albums", ItemKind.Artist to "Artists").forEach { (k, label) ->
                    val on = filter == k
                    val bg by animateColorAsState(if (on) Color.White else Glass.Fill, label = "chip")
                    val fg by animateColorAsState(if (on) Color.Black else Color.White, label = "chipText")
                    Text(label, fontWeight = FontWeight.Bold, color = fg,
                        modifier = Modifier.bounceClick(0.9f) { filter = k }.clip(RoundedCornerShape(18.dp)).background(bg)
                            .then(if (on) Modifier else Modifier.glass(18.dp)).padding(horizontal = 14.dp, vertical = 8.dp))
                }
            }
        }
        if (shown.isEmpty() && mineShown.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
            Message("Albums, playlists and artists you save show up here. Tap + on their page to save one, or make your own with New playlist.")
        }
        gridItemsIndexed(mineShown, key = { _, it -> "u:" + it.id }) { i, pl ->
            val tile = HomeItem(ItemKind.Playlist, pl.name, summary(pl), pl.id)
            Tile(tile, 156.dp, i, menu = itemMenu, cover = { PlaylistCover(pl, 156.dp, 12.dp) }) { vm.openUserPlaylist(pl) }
        }
        gridItemsIndexed(shown, key = { _, it -> "l:" + it.key }) { i, item -> Tile(item, 156.dp, i + mineShown.size, menu = itemMenu) { vm.openItem(item) } }
    }
}

@Composable
private fun LibraryRow(title: String, subtitle: String, cover: @Composable () -> Unit, onClick: () -> Unit) {
    Row(Modifier.riseIn().fillMaxWidth().bounceClick(0.97f, onClick = onClick).glass(18.dp).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
        cover()
        Spacer(Modifier.width(14.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = Glass.TextDim)
        }
    }
}

/** Liked Songs' own cover: a heart on a purple-blue gradient (in Halftone, the accent darkening away), as on desktop. */
@Composable
fun LikedCover(size: androidx.compose.ui.unit.Dp) {
    val colors = if (Look.halftone) listOf(androidx.compose.ui.graphics.lerp(Look.accent, Color.Black, 0.25f), androidx.compose.ui.graphics.lerp(Look.accent, Color.Black, 0.8f))
        else listOf(Color(0xFF4A2BD8), Color(0xFF8C7BFF), Color(0xFFB9F3E4))
    Box(
        Modifier.size(size).clip(RoundedCornerShape(size / 6))
            .background(Brush.linearGradient(colors)),
        contentAlignment = Alignment.Center,
    ) { Icon(Icons.Rounded.Favorite, null, tint = Color.White, modifier = Modifier.size(size * 0.42f)) }
}

// ==================================================================== Search

@Composable
fun SearchScreen(vm: MainViewModel) {
    val search by vm.search.collectAsStateWithLifecycle()
    val player by vm.player.collectAsStateWithLifecycle()
    val menu = rememberSongMenu(vm)
    val itemMenu = rememberItemMenu(vm)
    val focus = LocalFocusManager.current

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = BottomChrome)) {
        item {
            Column(Modifier.statusBarsPadding()) {
                LargeTitle("Search")
                TextField(
                    value = search.query,
                    onValueChange = vm::onQueryChange,
                    singleLine = true,
                    placeholder = { Text("Artists, songs, albums, playlists", color = Glass.TextDim) },
                    leadingIcon = { Icon(Icons.Rounded.Search, null, tint = Color.White) },
                    trailingIcon = if (search.query.isNotEmpty()) {
                        { IconButton(onClick = { vm.onQueryChange("") }) { Icon(Icons.Rounded.Close, "Clear", tint = Glass.TextDim) } }
                    } else null,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focus.clearFocus(); vm.runSearch() }),
                    shape = RoundedCornerShape(16.dp),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Glass.FillStrong, unfocusedContainerColor = Glass.Fill,
                        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, cursorColor = Color.White,
                    ),
                    textStyle = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth().glass(16.dp),
                )
            }
        }
        val r = search.results
        when {
            search.loading -> item { Box(Modifier.fillMaxWidth().padding(40.dp), Alignment.Center) { CircularProgressIndicator(color = Color.White) } }
            search.error != null -> item { Message(search.error!!) }
            r == null -> {
                // Nothing searched yet: browse moods and genres, like Apple Music's categories.
                items(search.browse, key = { "b:" + it.title }) { s ->
                    SectionHeader(s.title)
                    CategoryGrid(s.items) { vm.openItem(it) }
                }
            }
            else -> {
                if (r.songs.isNotEmpty()) {
                    item { SectionHeader("Songs") }
                    itemsIndexed(r.songs.take(8), key = { _, t -> "s:" + t.videoId }) { i, t ->
                        SongRow(t, onClick = { vm.playSong(t) }, menu = menu, active = t.videoId == player.track?.videoId, index = i)
                    }
                }
                fun row(title: String, list: List<HomeItem>) {
                    if (list.isEmpty()) return
                    item(key = "r:$title") {
                        SectionHeader(title)
                        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            itemsIndexed(list, key = { _, it -> it.key }) { i, it -> Tile(it, 140.dp, i, menu = itemMenu) { vm.openItem(it) } }
                        }
                    }
                }
                row("Artists", r.artists)
                row("Albums", r.albums)
                row("Playlists", r.playlists)
                row("Community playlists", r.communityPlaylists)
                if (r.songs.size > 8) {
                    item { SectionHeader("More songs") }
                    items(r.songs.drop(8), key = { "s2:" + it.videoId }) { t ->
                        SongRow(t, onClick = { vm.playSong(t) }, menu = menu, active = t.videoId == player.track?.videoId)
                    }
                }
            }
        }
    }
}

/** Genres and moods as two columns of dotted cards. */
@Composable
private fun CategoryGrid(items: List<HomeItem>, onItem: (HomeItem) -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { item -> GenreCard(item, Modifier.weight(1f)) { onItem(item) } }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

// ==================================================================== Album / artist / playlist / mix page

@Composable
fun PageScreen(state: PageState, vm: MainViewModel) {
    if (UserPlaylist.isOwn(state.request.id)) { UserPlaylistScreen(state.request.id!!, vm); return }
    val player by vm.player.collectAsStateWithLifecycle()
    val saved by vm.saved.collectAsStateWithLifecycle()
    val baseMenu = rememberSongMenu(vm)
    val itemMenu = rememberItemMenu(vm)
    val r = state.request
    val isSavedList = r.kind == ItemKind.Playlist && saved.any { it.id == r.id && it.kind == ItemKind.Playlist }
    val menu = if (!isSavedList) baseMenu else baseMenu.copy(
        removeFromPlaylist = { vm.removeFromSaved(r.id!!, it) },
        canRemove = { vm.canRemoveFromSaved(r.id, it) },
    )
    val page = state.page

    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = BottomChrome)) {
            item { PageHeader(r, page, saved.any { it.id == page?.id && page?.id != null }, vm, itemMenu) }
            when {
                state.error != null -> item { Message(state.error) }
                page == null -> item { Box(Modifier.fillMaxWidth().padding(40.dp), Alignment.Center) { CircularProgressIndicator(color = Color.White) } }
                else -> {
                    if (page.songs.isNotEmpty()) {
                        if (page.kind == ItemKind.Artist) item { SectionHeader(page.songsTitle) }
                        val songs = if (page.kind == ItemKind.Artist) page.songs.take(10) else page.songs
                        itemsIndexed(songs, key = { i, t -> "p:$i:${t.videoId}" }) { i, t ->
                            SongRow(t, onClick = { vm.play(page.songs, i) }, menu = menu, active = t.videoId == player.track?.videoId,
                                number = if (page.kind == ItemKind.Album) i + 1 else null, showCover = page.kind != ItemKind.Album, index = i)
                        }
                    } else if (page.sections.isEmpty()) item { Message(if (r.liked) "Songs you like show up here. Tap ♡ on a song to add it." else "Nothing here.") }
                    if (page.description.isNotEmpty() && page.kind == ItemKind.Artist) item {
                        SectionHeader("About")
                        Text(page.description, style = MaterialTheme.typography.bodyMedium, color = Glass.TextDim,
                            modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth().glass(18.dp).padding(16.dp))
                    }
                    items(page.sections, key = { "ps:" + it.title + it.items.size }) { s ->
                        SectionView(s, vm::openItem, { vm.openMore(s) }, menu, player.track?.videoId, itemMenu)
                    }
                }
            }
        }
        // Back, floating over the header.
        Box(Modifier.statusBarsPadding().padding(8.dp).size(42.dp).bounceClick { vm.back() }.glass(21.dp, strong = true), Alignment.Center) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Color.White)
        }
    }
}

@Composable
private fun PageHeader(r: PageRequest, page: MusicPage?, isSaved: Boolean, vm: MainViewModel, itemMenu: ItemMenuActions) {
    val title = page?.title?.ifEmpty { null } ?: r.title
    val subtitle = page?.subtitle?.ifEmpty { null } ?: r.subtitle
    val image = page?.imageUrl ?: r.imageUrl
    // Holding the cover: add this album, playlist, artist or mix to a playlist of yours.
    val self = HomeItem(page?.kind ?: r.kind, title, subtitle, page?.id ?: r.id, r.params, image,
        tracks = r.tracks?.takeIf { r.id?.startsWith("sp:") == true || r.id == null })
    val canHold = !r.liked && r.id != "recent" && r.id != MainViewModel.DOWNLOADS && (self.id != null || self.kind == ItemKind.Mix)
    var menuOpen by remember { mutableStateOf(false) }
    val hold = if (canHold) Modifier.bounceClick(0.97f, onLongClick = { menuOpen = true }) {} else Modifier
    val songs = page?.songs.orEmpty()
    val canSave = page != null && page.id != null && !r.liked && r.id != "recent" && page.kind in setOf(ItemKind.Album, ItemKind.Playlist, ItemKind.Artist)

    @Composable
    fun Buttons() {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (songs.isNotEmpty()) {
                PillButton("Play", Icons.Rounded.PlayArrow, true, Modifier.weight(1f)) { vm.play(songs) }
                PillButton("Shuffle", Icons.Rounded.Shuffle, false, Modifier.weight(1f)) { vm.play(songs, shuffle = true) }
            }
            if (page?.radioVideoId != null || page?.radioPlaylistId != null) {
                Box(Modifier.size(46.dp).bounceClick { vm.playPageRadio(page!!) }.glass(23.dp, strong = true), Alignment.Center) { Icon(Icons.Rounded.Radio, "Radio", tint = Color.White) }
            }
            if (songs.isNotEmpty() && page?.kind != ItemKind.Artist) DownloadAllButton(songs, page?.kind ?: r.kind, vm)
            if (canSave) {
                Box(Modifier.size(46.dp).bounceClick { vm.toggleSave(page!!) }.glass(23.dp, strong = true), Alignment.Center) {
                    AnimatedContent(isSaved, transitionSpec = {
                        (scaleIn(bouncy()) + fadeIn()) togetherWith (scaleOut() + fadeOut())
                    }, label = "saved") { on ->
                        Icon(if (on) Icons.Rounded.Check else Icons.Rounded.Add, if (on) "Saved" else "Save to library", tint = Color.White)
                    }
                }
            }
        }
    }

    if ((page?.kind ?: r.kind) == ItemKind.Artist) Column(Modifier.riseIn()) {
        // Artists: their photo edge to edge with the name over it.
        Box(Modifier.fillMaxWidth().aspectRatio(1.05f).then(hold)) {
            if (canHold) ItemMenu(self, itemMenu, menuOpen) { menuOpen = false }
            if (image != null) AsyncImage(ImageRequest.Builder(LocalContext.current).data(image).build(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.8f))))
            Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 20.dp, vertical = 6.dp)) {
                Text(title, fontWeight = FontWeight.Black, fontSize = 40.sp, lineHeight = 42.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (subtitle.isNotEmpty()) Text(subtitle, fontWeight = FontWeight.Bold, color = Glass.TextDim)
            }
        }
        Buttons()
    } else Column(Modifier.riseIn().fillMaxWidth().statusBarsPadding().padding(top = 52.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (r.liked) LikedCover(240.dp) else Box(hold) {
            Cover(image, 240.dp, 16.dp)
            if (canHold) ItemMenu(self, itemMenu, menuOpen) { menuOpen = false }
        }
        Spacer(Modifier.height(18.dp))
        Text(title, fontWeight = FontWeight.Black, fontSize = 24.sp, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 24.dp))
        if (subtitle.isNotEmpty()) Text(subtitle, fontWeight = FontWeight.SemiBold, color = Glass.TextDim, textAlign = TextAlign.Center, maxLines = 2,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp))
        Buttons()
        if (page != null && page.description.isNotEmpty()) Text(page.description, style = MaterialTheme.typography.bodySmall, color = Glass.TextDim,
            maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 20.dp).padding(bottom = 8.dp))
    }
}

/**
 * Downloads every song of an album or playlist. While they come in it shows how far along it is (tap to
 * stop); once all are on the phone, tapping offers to remove them.
 */
@Composable
private fun DownloadAllButton(songs: List<com.yesd3v.yesify.data.Track>, kind: ItemKind, vm: MainViewModel) {
    val ids by vm.downloads.ids.collectAsStateWithLifecycle()
    val progress by vm.downloads.progress.collectAsStateWithLifecycle()
    val unique = songs.distinctBy { it.videoId }
    val have = unique.count { it.videoId in ids }
    val active = unique.filter { it.videoId in progress }
    val state = when { have == unique.size -> 2; active.isNotEmpty() -> 1; else -> 0 }
    var confirm by remember { mutableStateOf(false) }
    Box(
        Modifier.size(46.dp).bounceClick {
            when (state) {
                2 -> confirm = true
                1 -> vm.removeDownloads(active)
                else -> vm.download(unique)
            }
        }.glass(23.dp, strong = true),
        Alignment.Center,
    ) {
        AnimatedContent(state, transitionSpec = { (scaleIn(bouncy()) + fadeIn()) togetherWith (scaleOut() + fadeOut()) }, label = "dlAll") { st ->
            when (st) {
                2 -> Icon(Icons.Rounded.DownloadDone, "Downloaded", tint = Color.White)
                1 -> {
                    val f = ((have + active.sumOf { (progress[it.videoId] ?: 0f).toDouble() }) / unique.size).toFloat()
                    val shown by animateFloatAsState(f, label = "dlAllProgress")
                    Box(contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(progress = { shown }, color = Color.White, trackColor = Color.White.copy(alpha = 0.2f),
                            strokeWidth = 3.dp, modifier = Modifier.size(28.dp))
                        Icon(Icons.Rounded.Stop, "Stop downloading", tint = Color.White, modifier = Modifier.size(14.dp))
                    }
                }
                else -> Icon(Icons.Rounded.Download, "Download", tint = Color.White)
            }
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        containerColor = Glass.Menu,
        title = { Text("Remove downloads?", fontWeight = FontWeight.Bold) },
        text = { Text("The ${unique.size} songs of this ${if (kind == ItemKind.Album) "album" else "playlist"} will be removed from your phone. You can download them again any time.") },
        confirmButton = { TextButton({ confirm = false; vm.removeDownloads(unique) }) { Text("Remove", color = Color(0xFFFF6B6B), fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton({ confirm = false }) { Text("Cancel", color = Color.White) } },
    )
}

// ==================================================================== Radio

/**
 * Radio: endless stations. Your Station (from what you play most), one from each song you've played
 * lately, your top artists' Mixes, and genre and mood stations.
 */
@Composable
fun RadioScreen(vm: MainViewModel) {
    val radio by vm.radio.collectAsStateWithLifecycle()
    val search by vm.search.collectAsStateWithLifecycle()
    val itemMenu = rememberItemMenu(vm)
    var stationMenu by remember { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = BottomChrome)) {
        item { LargeTitle("Radio", Modifier.statusBarsPadding()) }
        item {
            // Your Station: a big card, blurred from the cover of the song it starts from.
            val seed = radio.seed
            Box(
                Modifier.riseIn().padding(horizontal = 16.dp).fillMaxWidth().height(200.dp)
                    .bounceClick(0.97f, onLongClick = { stationMenu = true }) { vm.playYourStation() }.clip(RoundedCornerShape(22.dp)),
            ) {
                ItemMenu(Radios.yourStation, itemMenu, stationMenu) { stationMenu = false }
                if (seed?.imageUrl != null) AsyncImage(
                    ImageRequest.Builder(LocalContext.current).data(seed.imageUrl).size(96).build(), null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().then(if (android.os.Build.VERSION.SDK_INT >= 31) Modifier.blur(24.dp) else Modifier),
                )
                else Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF5B0F3F), Color(0xFF2A1260)))))
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.1f), Color.Black.copy(alpha = 0.65f)))))
                Column(Modifier.align(Alignment.BottomStart).padding(20.dp).padding(end = 70.dp)) {
                    Text("Your Station", fontWeight = FontWeight.Black, fontSize = 30.sp)
                    Text(
                        if (seed != null) "Endless music like ${seed.primaryArtist} and more" else "Endless music from today's trending songs",
                        fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(Modifier.align(Alignment.BottomEnd).padding(18.dp).size(54.dp).clip(CircleShape).background(Color.White), Alignment.Center) {
                    if (radio.starting) CircularProgressIndicator(color = Color.Black, strokeWidth = 2.5.dp, modifier = Modifier.size(24.dp))
                    else Icon(Icons.Rounded.PlayArrow, "Play Your Station", tint = Color.Black, modifier = Modifier.size(32.dp))
                }
            }
        }
        if (radio.songs.isNotEmpty()) item {
            Column(Modifier.riseIn()) {
                SectionHeader("Stations from songs you played")
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    itemsIndexed(radio.songs, key = { _, t -> "rs:" + t.videoId }) { i, t ->
                        Tile(HomeItem(ItemKind.Mix, "Radio", "${t.title} · ${t.primaryArtist}", imageUrl = t.imageUrl), 140.dp, i,
                            menu = itemMenu, target = Radios.song(t)) { vm.startRadio(t) }
                    }
                }
            }
        }
        if (radio.artists.isNotEmpty()) item {
            Column(Modifier.riseIn()) {
                SectionHeader("Artist stations", "Their Mix: their songs and artists like them")
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    itemsIndexed(radio.artists, key = { _, a -> "ra:" + a.key }) { i, a ->
                        Tile(a.copy(subtitle = "${a.title} Mix"), 130.dp, i, menu = itemMenu, target = Radios.artist(a)) { vm.startArtistRadio(a) }
                    }
                }
            }
        }
        items(search.browse, key = { "rg:" + it.title }) { s ->
            Column(Modifier.riseIn()) {
                SectionHeader(if (s.title.startsWith("Genres")) "Genre stations" else "Mood stations")
                ChipGrid(s.items, { vm.openItem(it) }, itemMenu)
            }
        }
    }
}

// ==================================================================== a playlist of yours

/**
 * A playlist you made: whatever you put in it, in order. Play plays it all (radios, albums and
 * playlists in it bring their songs); tap a song to play from there, a radio to start it.
 */
@Composable
fun UserPlaylistScreen(id: String, vm: MainViewModel) {
    val mine by vm.playlists.collectAsStateWithLifecycle()
    val player by vm.player.collectAsStateWithLifecycle()
    val itemMenu = rememberItemMenu(vm)
    val pl = mine.firstOrNull { it.id == id }
    val songMenu = rememberSongMenu(vm)
    androidx.compose.runtime.LaunchedEffect(pl?.entries) { pl?.let { vm.resolveEntries(it) } }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = BottomChrome)) {
            if (pl == null) item { Message("This playlist was deleted.", Modifier.statusBarsPadding().padding(top = 60.dp)) }
            else {
                item { UserPlaylistHeader(pl, vm) }
                if (pl.entries.isEmpty()) item {
                    Message("Nothing here yet. Hold down a song, radio, album or playlist anywhere in Yesify, then choose Add to playlist.")
                }
                pl.entries.forEachIndexed { i, e ->
                    item(key = "u:$i:${e.entryKey}") {
                        val track = if (e.kind == ItemKind.Track) e.tracks?.firstOrNull() else null
                        EntryRow(pl, i, e, active = track != null && track.videoId == player.track?.videoId,
                            own = if (UserPlaylist.isOwn(e.id)) mine.firstOrNull { it.id == e.id } else null, vm = vm, menu = itemMenu)
                    }
                    // A radio shows the songs it has now, under it: tap one to play from there.
                    if (e.kind == ItemKind.Radio) e.tracks?.let { songs ->
                        itemsIndexed(songs, key = { j, t -> "u:$i:${e.entryKey}:$j:${t.videoId}" }) { j, t ->
                            Box(Modifier.padding(start = 22.dp)) {
                                SongRow(t, onClick = { vm.playEntries(pl.entries, i, skip = j) }, menu = songMenu,
                                    active = t.videoId == player.track?.videoId, index = j.coerceAtMost(8))
                            }
                        }
                    }
                }
            }
        }
        Box(Modifier.statusBarsPadding().padding(8.dp).size(42.dp).bounceClick { vm.back() }.glass(21.dp, strong = true), Alignment.Center) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Color.White)
        }
    }
}

@Composable
private fun UserPlaylistHeader(pl: UserPlaylist, vm: MainViewModel) {
    // Everything it plays: its songs, the radios' songs, and the albums' and playlists' once looked up.
    val cache by vm.entrySongs.collectAsStateWithLifecycle()
    val songs = remember(pl, cache) { pl.entries.flatMap { vm.knownSongs(it, cache) }.distinctBy { it.videoId } }
    var menuOpen by remember { mutableStateOf(false) }
    Column(Modifier.riseIn().fillMaxWidth().statusBarsPadding().padding(top = 52.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        PlaylistCover(pl, 240.dp, 16.dp)
        Spacer(Modifier.height(18.dp))
        Text(pl.name, fontWeight = FontWeight.Black, fontSize = 24.sp, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 24.dp).clickable { vm.renamePlaylist(pl) })
        Text("Your playlist · ${summary(pl)}", fontWeight = FontWeight.SemiBold, color = Glass.TextDim, textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (pl.entries.isNotEmpty()) {
                PillButton("Play", Icons.Rounded.PlayArrow, true, Modifier.weight(1f)) { vm.playEntries(pl.entries) }
                PillButton("Shuffle", Icons.Rounded.Shuffle, false, Modifier.weight(1f)) { vm.playEntries(pl.entries, shuffle = true) }
            } else Spacer(Modifier.weight(1f))
            if (songs.isNotEmpty()) DownloadAllButton(songs, ItemKind.Playlist, vm)
            Box {
                Box(Modifier.size(46.dp).bounceClick { menuOpen = true }.glass(23.dp, strong = true), Alignment.Center) {
                    Icon(Icons.Rounded.MoreHoriz, "More", tint = Color.White)
                }
                DropdownMenu(menuOpen, onDismissRequest = { menuOpen = false }, containerColor = Glass.Menu, shape = RoundedCornerShape(16.dp)) {
                    DropdownMenuItem(text = { Text("Rename", fontWeight = FontWeight.SemiBold) }, leadingIcon = { Icon(Icons.Rounded.Edit, null, tint = Color.White) },
                        onClick = { menuOpen = false; vm.renamePlaylist(pl) })
                    DropdownMenuItem(text = { Text("Delete playlist", fontWeight = FontWeight.SemiBold, color = Color(0xFFFF6B6B)) },
                        leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = Color(0xFFFF6B6B)) },
                        onClick = { menuOpen = false; vm.askDeletePlaylist(pl) })
                }
            }
        }
    }
}
