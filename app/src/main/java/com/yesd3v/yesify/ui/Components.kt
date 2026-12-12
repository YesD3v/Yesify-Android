// SPDX-FileCopyrightText: 2026 YesD3v
// SPDX-License-Identifier: GPL-3.0-only

package com.yesd3v.yesify.ui

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.collectAsState
import com.yesd3v.yesify.data.Downloads

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.ripple
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.yesd3v.yesify.data.CoverUrls
import com.yesd3v.yesify.data.StreamResolver
import com.yesd3v.yesify.data.HomeItem
import com.yesd3v.yesify.data.HomeSection
import com.yesd3v.yesify.data.ItemKind
import com.yesd3v.yesify.data.Track
import com.yesd3v.yesify.data.UserPlaylist
import com.yesd3v.yesify.data.asEntry
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.LibraryAdd

/** Room left under scrolling content for the floating mini player and tab bar. */
val BottomChrome = 168.dp

@Composable
fun Cover(url: String?, size: Dp, radius: Dp = 10.dp, shape: Shape = RoundedCornerShape(radius), modifier: Modifier = Modifier, placeholder: ImageVector = Icons.Rounded.MusicNote) {
    Box(modifier.size(size).clip(shape).background(Glass.FillStrong), contentAlignment = Alignment.Center) {
        if (url == null) Icon(placeholder, null, tint = Glass.TextDim, modifier = Modifier.size(size / 2.6f))
        else if (CoverUrls.isOwn(url)) DotCoverImage(url)
        else AsyncImage(
            model = ImageRequest.Builder(LocalContext.current).data(url).crossfade(true).build(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/** A big page title ("Home", "Library"), Apple Music style. */
@Composable
fun LargeTitle(text: String, modifier: Modifier = Modifier, trailing: @Composable () -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(twoTone(text), style = MaterialTheme.typography.displaySmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        trailing()
    }
}

@Composable
fun SectionHeader(title: String, subtitle: String = "", onMore: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().then(if (onMore != null) Modifier.clickable(onClick = onMore) else Modifier)
            .padding(start = 20.dp, end = 12.dp, top = 22.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(twoTone(title), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (onMore != null) Icon(Icons.Rounded.ChevronRight, "See all", tint = Glass.TextDim)
            }
            if (subtitle.isNotEmpty()) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = Glass.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * A heading in two tones: its last word (the last two of a longer heading) in the accent color, as on
 * desktop. In liquid glass the accent is white, so it's all white.
 */
fun twoTone(text: String): androidx.compose.ui.text.AnnotatedString {
    val words = text.split(' ').filter { it.isNotEmpty() }
    val accent = if (!Look.halftone) 0 else if (words.size >= 4 && words[words.size - 2].any { it.isLetterOrDigit() }) 2 else if (words.size >= 2) 1 else 0
    return androidx.compose.ui.text.buildAnnotatedString {
        append(words.dropLast(accent).joinToString(" ") + if (accent > 0) " " else "")
        if (accent > 0) withStyle(androidx.compose.ui.text.SpanStyle(color = Look.accent)) { append(words.takeLast(accent).joinToString(" ")) }
    }
}

/** A row of tiles, songs as a short list, or genres as chips: whatever the section is. */
@Composable
fun SectionView(section: HomeSection, onItem: (HomeItem) -> Unit, onMore: () -> Unit, songMenu: SongMenuActions? = null, playingId: String? = null,
                itemMenu: ItemMenuActions? = null) {
    Column(Modifier.riseIn()) { SectionBody(section, onItem, onMore, songMenu, playingId, itemMenu) }
}

@Composable
private fun SectionBody(section: HomeSection, onItem: (HomeItem) -> Unit, onMore: () -> Unit, songMenu: SongMenuActions?, playingId: String?,
                        itemMenu: ItemMenuActions?) {
    SectionHeader(section.title, section.subtitle, if (section.moreId != null) onMore else null)
    when {
        section.asChips -> ChipGrid(section.items, onItem, itemMenu)
        section.asList -> {
            // Songs four to a column, swiped sideways, like Apple Music's song shelves.
            val columns = section.items.chunked(4)
            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp)) {
                items(columns) { col ->
                    Column(Modifier.width(320.dp)) {
                        col.forEach { item ->
                            val t = item.tracks?.getOrNull(item.index)
                            if (t != null) SongRow(t, onClick = { onItem(item) }, menu = songMenu, active = t.videoId == playingId)
                        }
                    }
                }
            }
        }
        else -> LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            itemsIndexed(section.items, key = { _, it -> it.key }) { i, it -> Tile(it, index = i, menu = itemMenu) { onItem(it) } }
        }
    }
}

@Composable
fun Tile(
    item: HomeItem,
    size: Dp = 156.dp,
    index: Int = 0,
    menu: ItemMenuActions? = null,
    /** What the menu acts on, when it isn't the tile itself (a station tile stands for a radio). */
    target: HomeItem = item,
    cover: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    val round = item.kind == ItemKind.Artist
    var menuOpen by remember { mutableStateOf(false) }
    Column(Modifier.riseIn(index).width(size).bounceClick(0.94f, onLongClick = menu?.let { { menuOpen = true } }, onClick = onClick)) {
        Box {
            if (cover != null) cover()
            else Cover(item.imageUrl, size, shape = if (round) CircleShape else RoundedCornerShape(12.dp),
                placeholder = when (item.kind) { ItemKind.Artist -> Icons.Rounded.Person; ItemKind.Album -> Icons.Rounded.Album; else -> Icons.Rounded.MusicNote })
            // Yesify's own mixes have their name in their cover already.
            if (item.kind == ItemKind.Mix && !CoverUrls.isOwn(item.imageUrl)) MixBadge(item.title, Modifier.align(Alignment.BottomStart))
            if (menu != null) ItemMenu(target, menu, menuOpen) { menuOpen = false }
        }
        Spacer(Modifier.height(8.dp))
        Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
            textAlign = if (round) TextAlign.Center else TextAlign.Start, modifier = Modifier.fillMaxWidth())
        if (item.subtitle.isNotEmpty()) Text(item.subtitle, style = MaterialTheme.typography.bodySmall, color = Glass.TextDim, maxLines = if (round) 1 else 2,
            overflow = TextOverflow.Ellipsis, textAlign = if (round) TextAlign.Center else TextAlign.Start, modifier = Modifier.fillMaxWidth())
    }
}

/** The mix's name over the bottom of its cover, on a dark fade. */
@Composable
private fun MixBadge(title: String, modifier: Modifier) {
    Box(
        modifier.fillMaxWidth().clip(RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp))
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f))))
            .padding(start = 10.dp, end = 10.dp, top = 24.dp, bottom = 8.dp),
    ) { Text(title, fontWeight = FontWeight.Black, fontSize = 18.sp, color = Color.White, maxLines = 1) }
}

@Composable
fun ChipGrid(items: List<HomeItem>, onItem: (HomeItem) -> Unit, menu: ItemMenuActions? = null) {
    // Two rows that scroll sideways: genres and moods as dotted cards, as on desktop.
    val rows = items.chunked((items.size + 1) / 2).let { if (it.size == 1) it else it.take(2) }
    val cols = (0 until (rows.maxOfOrNull { it.size } ?: 0)).map { c -> rows.mapNotNull { it.getOrNull(c) } }
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(cols) { col ->
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { col.forEach { GenreCard(it, Modifier.width(176.dp), menu = menu) { onItem(it) } } }
        }
    }
}

/** A mood or genre: a picture of it as dots in its color, with its name in big wide letters (the desktop's genre cards). */
@Composable
fun GenreCard(item: HomeItem, modifier: Modifier = Modifier, menu: ItemMenuActions? = null, onClick: () -> Unit) {
    var menuOpen by remember { mutableStateOf(false) }
    val url = item.imageUrl?.takeIf { CoverUrls.isGenre(it) } ?: CoverUrls.genre(item.title)
    Box(
        modifier.riseIn().aspectRatio(1.6f).bounceClick(0.94f, onLongClick = menu?.let { { menuOpen = true } }, onClick = onClick)
            .clip(RoundedCornerShape(12.dp)).background(Glass.FillStrong),
    ) {
        DotCoverImage(url)
        if (menu != null) ItemMenu(item, menu, menuOpen) { menuOpen = false }
    }
}

/** What a song's "…" menu can do. */
data class SongMenuActions(
    val playNext: (Track) -> Unit,
    val addToQueue: (Track) -> Unit,
    val startRadio: (Track) -> Unit,
    val toggleLike: (Track) -> Unit,
    val isLiked: (Track) -> Boolean,
    val goToArtist: (Track) -> Unit,
    val goToAlbum: (Track) -> Unit,
    val download: (Track) -> Unit = {},
    val removeDownload: (Track) -> Unit = {},
    val playlists: PlaylistActions? = null,
    /** On a saved or imported playlist's page: take a song out of it (only those [canRemove] allows). */
    val removeFromPlaylist: ((Track) -> Unit)? = null,
    val canRemove: (Track) -> Boolean = { true },
    /** Keep it off Home and out of mixes and radio. */
    val notInterested: ((Track) -> Unit)? = null,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SongRow(
    track: Track,
    onClick: () -> Unit,
    menu: SongMenuActions?,
    active: Boolean = false,
    number: Int? = null,
    showCover: Boolean = true,
    dim: Boolean = false,
    index: Int = 0,
    trailing: (@Composable () -> Unit)? = null,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val source = remember { MutableInteractionSource() }
    // A finger on a song: look it up already, so it starts sooner when the tap lands.
    LaunchedEffect(source, track.videoId) {
        source.interactions.collect { if (it is androidx.compose.foundation.interaction.PressInteraction.Press) StreamResolver.warm(track.videoId) }
    }
    val highlight by animateColorAsState(if (active) Glass.Selected else Color.Transparent, tween(400), label = "rowActive")
    Row(
        Modifier.riseIn(index).pressScale(source).fillMaxWidth().padding(horizontal = 4.dp).clip(RoundedCornerShape(12.dp))
            .background(highlight)
            .combinedClickable(interactionSource = source, indication = ripple(), onClick = onClick, onLongClick = { if (menu != null) menuOpen = true })
            .padding(start = 12.dp, top = 7.dp, bottom = 7.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (number != null) {
            Box(Modifier.width(30.dp), contentAlignment = Alignment.CenterStart) {
                if (active) Icon(Icons.Rounded.GraphicEq, null, tint = Glass.Accent, modifier = Modifier.size(18.dp))
                else Text("$number", color = Glass.TextDim, style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (showCover) {
            Cover(track.imageUrl, 48.dp, 8.dp)
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AnimatedVisibility(active && number == null, enter = expandHorizontally() + fadeIn(), exit = shrinkHorizontally() + fadeOut()) {
                    Row {
                        Icon(Icons.Rounded.GraphicEq, null, tint = Glass.Accent, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                    }
                }
                Text(track.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (dim) Glass.TextDim else if (active && Look.halftone) Glass.Accent else Color.White, modifier = Modifier.weight(1f, fill = false))
                if (track.explicit) {
                    Spacer(Modifier.width(6.dp))
                    ExplicitBadge()
                }
            }
            val sub = listOf(track.artist, formatTime(track.durationMs).takeIf { track.durationMs > 0 && number != null })
                .filter { !it.isNullOrEmpty() }.joinToString(" · ")
            val downloaded by Downloads.ids.collectAsState()
            val progress by Downloads.progress.collectAsState()
            val p = progress[track.videoId]
            Row(verticalAlignment = Alignment.CenterVertically) {
                // On the phone: a small arrow; downloading: a filling ring.
                AnimatedContent(if (track.videoId in downloaded) 2 else if (p != null) 1 else 0, transitionSpec = {
                    (scaleIn(bouncy()) + fadeIn()) togetherWith (scaleOut() + fadeOut()) using SizeTransform(clip = false)
                }, label = "dl") { st ->
                    when (st) {
                        2 -> Icon(Icons.Rounded.DownloadForOffline, "Downloaded", tint = Glass.TextDim, modifier = Modifier.padding(end = 5.dp).size(15.dp))
                        1 -> CircularProgressIndicator(progress = { p ?: 0f }, color = Color.White, trackColor = Color.White.copy(alpha = 0.2f),
                            strokeWidth = 2.dp, modifier = Modifier.padding(end = 6.dp).size(13.dp))
                        else -> Spacer(Modifier.size(0.dp))
                    }
                }
                if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodyMedium, color = Glass.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        trailing?.invoke()
        if (menu != null) Box {
            IconButton(onClick = { menuOpen = true }) { Icon(Icons.Rounded.MoreHoriz, "More", tint = Glass.TextDim) }
            SongMenu(track, menu, menuOpen) { menuOpen = false }
        }
    }
}

@Composable
fun SongMenu(track: Track, menu: SongMenuActions, open: Boolean, onDismiss: () -> Unit) {
    var picking by remember { mutableStateOf(false) }
    val close = { picking = false; onDismiss() }
    DropdownMenu(open, onDismissRequest = close, containerColor = Glass.Menu, shape = RoundedCornerShape(16.dp)) {
        if (picking && menu.playlists != null) {
            PlaylistPickerItems(track.asEntry(), menu.playlists, onBack = { picking = false }, onDone = close)
            return@DropdownMenu
        }
        @Composable
        fun item(label: String, icon: ImageVector, action: () -> Unit) = DropdownMenuItem(
            text = { Text(label, fontWeight = FontWeight.SemiBold) },
            leadingIcon = { Icon(icon, null, tint = Color.White) },
            onClick = { close(); action() },
        )
        item("Play next", Icons.AutoMirrored.Rounded.QueueMusic) { menu.playNext(track) }
        item("Add to queue", Icons.AutoMirrored.Rounded.PlaylistAdd) { menu.addToQueue(track) }
        if (menu.playlists != null) AddToPlaylistItem { picking = true }
        item("Start radio", Icons.Rounded.Radio) { menu.startRadio(track) }
        val liked = menu.isLiked(track)
        item(if (liked) "Remove from Liked Songs" else "Add to Liked Songs", if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder) { menu.toggleLike(track) }
        if (track.artist.isNotEmpty()) item("Go to artist", Icons.Rounded.Person) { menu.goToArtist(track) }
        if (track.albumId != null) item("Go to album", Icons.Rounded.Album) { menu.goToAlbum(track) }
        if (Downloads.isDownloaded(track.videoId)) item("Remove download", Icons.Rounded.RemoveCircleOutline) { menu.removeDownload(track) }
        else item("Download", Icons.Rounded.Download) { menu.download(track) }
        menu.notInterested?.let { hide -> item("Not interested", Icons.Rounded.Block) { hide(track) } }
        menu.removeFromPlaylist?.takeIf { menu.canRemove(track) }?.let { remove ->
            DropdownMenuItem(
                text = { Text("Remove from this playlist", fontWeight = FontWeight.SemiBold, color = Color(0xFFFF6B6B)) },
                leadingIcon = { Icon(Icons.Rounded.RemoveCircleOutline, null, tint = Color(0xFFFF6B6B)) },
                onClick = { close(); remove(track) },
            )
        }
    }
}

/** What holding down a tile (an album, playlist, artist, radio, song...) can do. */
class ItemMenuActions(
    val songs: SongMenuActions,
    val play: (HomeItem) -> Unit,
    val isSaved: (HomeItem) -> Boolean,
    val toggleSave: (HomeItem) -> Unit,
    val deletePlaylist: (String) -> Unit,
    val notInterested: ((HomeItem) -> Unit)? = null,
)

@Composable
fun ItemMenu(item: HomeItem, menu: ItemMenuActions, open: Boolean, onDismiss: () -> Unit) {
    var picking by remember { mutableStateOf(false) }
    val close = { picking = false; onDismiss() }
    val playlists = menu.songs.playlists
    DropdownMenu(open, onDismissRequest = close, containerColor = Glass.Menu, shape = RoundedCornerShape(16.dp)) {
        if (picking && playlists != null) {
            PlaylistPickerItems(item.asEntry(), playlists, onBack = { picking = false }, onDone = close)
            return@DropdownMenu
        }
        @Composable
        fun entry(label: String, icon: ImageVector, action: () -> Unit) = DropdownMenuItem(
            text = { Text(label, fontWeight = FontWeight.SemiBold) },
            leadingIcon = { Icon(icon, null, tint = Color.White) },
            onClick = { close(); action() },
        )
        val track = if (item.kind == ItemKind.Track) item.tracks?.getOrNull(item.index) else null
        when {
            track != null -> {
                entry("Play next", Icons.AutoMirrored.Rounded.QueueMusic) { menu.songs.playNext(track) }
                entry("Add to queue", Icons.AutoMirrored.Rounded.PlaylistAdd) { menu.songs.addToQueue(track) }
            }
            item.kind == ItemKind.Radio -> entry("Play radio", Icons.Rounded.Radio) { menu.play(item) }
        }
        if (playlists != null) AddToPlaylistItem { picking = true }
        if (track != null) entry("Start radio", Icons.Rounded.Radio) { menu.songs.startRadio(track) }
        val own = UserPlaylist.isOwn(item.id)
        if (!own && item.id != null && item.kind in setOf(ItemKind.Album, ItemKind.Playlist, ItemKind.Artist)) {
            val saved = menu.isSaved(item)
            entry(if (saved) "Remove from Library" else "Save to Library", if (saved) Icons.Rounded.RemoveCircleOutline else Icons.Rounded.LibraryAdd) { menu.toggleSave(item) }
        }
        if (own) entry("Delete playlist", Icons.Rounded.Delete) { menu.deletePlaylist(item.id!!) }
        else menu.notInterested?.let { hide ->
            if (item.kind != ItemKind.Mix || !CoverUrls.isOwn(item.imageUrl))
                entry(if (item.kind == ItemKind.Artist) "Don't recommend this artist" else "Not interested", Icons.Rounded.Block) { hide(item) }
        }
    }
}

/** "Add to playlist ›": turns the menu into the list of your playlists. */
@Composable
fun AddToPlaylistItem(onClick: () -> Unit) = DropdownMenuItem(
    text = { Text("Add to playlist", fontWeight = FontWeight.SemiBold) },
    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null, tint = Color.White) },
    trailingIcon = { Icon(Icons.Rounded.ChevronRight, null, tint = Glass.TextDim) },
    onClick = onClick,
)

@Composable
fun ExplicitBadge() {
    Text("E", fontSize = 10.sp, fontWeight = FontWeight.Black, color = Color.Black,
        modifier = Modifier.clip(RoundedCornerShape(3.dp)).background(Glass.TextDim).padding(horizontal = 4.dp))
}

/** A white pill (Play) or a glass one (Shuffle) for page headers. */
@Composable
fun PillButton(label: String, icon: ImageVector, primary: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier.height(46.dp).bounceClick(0.93f, onClick = onClick).clip(RoundedCornerShape(23.dp))
            .then(if (primary) Modifier.background(Glass.Accent) else Modifier.glass(23.dp, strong = true))
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, tint = if (primary) Color.Black else Color.White, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, color = if (primary) Color.Black else Color.White)
    }
}

@Composable
fun Message(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.titleMedium, color = Glass.TextDim, textAlign = TextAlign.Center, modifier = modifier.padding(28.dp))
}

fun formatTime(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

/**
 * How visible a play button's loading spinner is: 0 for the first 1.5 s of loading (most songs start well
 * before), then it fades in. [key] restarts the wait for each new song.
 */
@Composable
fun slowLoadingAlpha(loading: Boolean, key: Any?): Float {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(loading, key) {
        shown = false
        if (loading) {
            kotlinx.coroutines.delay(1500)
            shown = true
        }
    }
    val visible = shown && loading
    return androidx.compose.animation.core.animateFloatAsState(
        if (visible) 1f else 0f, tween(if (visible) 400 else 150), label = "slowLoading",
    ).value
}
