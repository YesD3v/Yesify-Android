// SPDX-FileCopyrightText: 2026 YesD3v
// SPDX-License-Identifier: GPL-3.0-only

package com.yesd3v.yesify.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yesd3v.yesify.data.HomeItem
import com.yesd3v.yesify.data.ItemKind
import com.yesd3v.yesify.data.UserPlaylist
import com.yesd3v.yesify.data.entryKey
import kotlinx.coroutines.delay

/** Your playlists, for the "Add to playlist" list of a menu. */
class PlaylistActions(
    val list: List<UserPlaylist>,
    val add: (UserPlaylist, HomeItem) -> Unit,
    val create: (HomeItem) -> Unit,
    /** Saved YouTube Music playlists and imported ones: what's added goes in as songs. */
    val saved: List<HomeItem> = emptyList(),
    val addToSaved: (HomeItem, HomeItem) -> Unit = { _, _ -> },
)

/**
 * The second page of a song or tile menu: back, "New playlist…", then your playlists (a tick on those
 * it's already in). [entry] is what gets added, already made an entry.
 */
@Composable
fun PlaylistPickerItems(entry: HomeItem, actions: PlaylistActions, onBack: () -> Unit, onDone: () -> Unit) {
    DropdownMenuItem(
        text = { Text("Add to playlist", fontWeight = FontWeight.Bold) },
        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Glass.TextDim) },
        onClick = onBack,
    )
    HorizontalDivider(color = Glass.Fill, modifier = Modifier.padding(horizontal = 12.dp))
    DropdownMenuItem(
        text = { Text("New playlist…", fontWeight = FontWeight.SemiBold) },
        leadingIcon = {
            Box(Modifier.size(30.dp).clip(RoundedCornerShape(7.dp)).background(Glass.FillStrong), Alignment.Center) {
                Icon(Icons.Rounded.Add, null, tint = Color.White, modifier = Modifier.size(20.dp))
            }
        },
        onClick = { onDone(); actions.create(entry) },
    )
    actions.list.filter { it.id != entry.id }.forEach { pl ->
        val has = pl.entries.any { it.entryKey == entry.entryKey }
        DropdownMenuItem(
            text = { Text(pl.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(170.dp)) },
            leadingIcon = { PlaylistCover(pl, 30.dp, 7.dp) },
            trailingIcon = if (has) { { Icon(Icons.Rounded.Check, "Already in it", tint = Glass.TextDim) } } else null,
            onClick = { onDone(); actions.add(pl, entry) },
        )
    }
    val saved = actions.saved.filter { it.id != entry.id }
    if (saved.isNotEmpty()) {
        Text("Saved & imported", style = MaterialTheme.typography.labelMedium, color = Glass.TextDim,
            modifier = Modifier.padding(start = 16.dp, top = 10.dp, bottom = 4.dp))
        val song = if (entry.kind == ItemKind.Track) entry.tracks?.getOrNull(entry.index) else null
        saved.forEach { target ->
            val has = song != null && target.tracks.orEmpty().any { it.videoId == song.videoId }
            DropdownMenuItem(
                text = { Text(target.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(170.dp)) },
                leadingIcon = { Cover(target.imageUrl, 30.dp, 7.dp, placeholder = Icons.AutoMirrored.Rounded.QueueMusic) },
                trailingIcon = if (has) { { Icon(Icons.Rounded.Check, "Already in it", tint = Glass.TextDim) } } else null,
                onClick = { onDone(); actions.addToSaved(target, entry) },
            )
        }
    }
}

/** A playlist of yours: four covers of what's in it, or the first one, or a note. */
@Composable
fun PlaylistCover(pl: UserPlaylist, size: Dp, radius: Dp = size / 12) {
    val images = pl.images
    Box(Modifier.size(size).clip(RoundedCornerShape(radius)).background(
        Brush.linearGradient(listOf(Color(0xFF3B2A7A), Color(0xFF7A2A5E))))) {
        when {
            images.size >= 4 -> Column {
                images.take(4).chunked(2).forEach { row ->
                    Row { row.forEach { Cover(it, size / 2, 0.dp) } }
                }
            }
            images.isNotEmpty() -> Cover(images.first(), size, 0.dp)
            else -> Icon(Icons.AutoMirrored.Rounded.QueueMusic, null, tint = Color.White,
                modifier = Modifier.align(Alignment.Center).size(size * 0.42f))
        }
    }
}

/** "3 songs · 1 radio · 1 album" */
fun summary(pl: UserPlaylist): String {
    if (pl.entries.isEmpty()) return "Empty"
    val counts = pl.entries.groupingBy { it.kind }.eachCount()
    fun n(kind: ItemKind, one: String, many: String) = counts[kind]?.let { "$it ${if (it == 1) one else many}" }
    return listOfNotNull(
        n(ItemKind.Track, "song", "songs"), n(ItemKind.Radio, "radio", "radios"), n(ItemKind.Playlist, "playlist", "playlists"),
        n(ItemKind.Album, "album", "albums"), n(ItemKind.Artist, "artist", "artists"), n(ItemKind.Mix, "mix", "mixes"),
        n(ItemKind.Category, "genre", "genres"),
    ).joinToString(" · ")
}

private fun label(e: HomeItem): String = when (e.kind) {
    ItemKind.Track -> listOf("Song", e.subtitle)
    ItemKind.Radio -> listOf("Radio", e.tracks?.let { "${it.size} songs" } ?: "getting its songs…", e.subtitle)
    ItemKind.Album -> listOf("Album", e.subtitle)
    ItemKind.Playlist -> listOf("Playlist", if (UserPlaylist.isOwn(e.id)) "Yours" else e.subtitle)
    ItemKind.Artist -> listOf("Artist")
    ItemKind.Mix -> listOf("Mix", e.subtitle)
    ItemKind.Category -> listOf("Genre / mood")
}.filter { it.isNotEmpty() }.joinToString(" · ")

/**
 * One thing in your playlist. A song plays the playlist from there, a radio starts, the rest open.
 * Hold it (or "…") to move it, remove it, or add it to another playlist.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun EntryRow(pl: UserPlaylist, index: Int, e: HomeItem, active: Boolean, own: UserPlaylist?, vm: MainViewModel, menu: ItemMenuActions) {
    var open by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    val close = { open = false; picking = false }
    val highlight by animateColorAsState(if (active) Glass.FillStrong else Color.Transparent, tween(400), label = "entryActive")
    val source = remember { MutableInteractionSource() }
    Row(
        Modifier.riseIn(index).pressScale(source).fillMaxWidth().padding(horizontal = 4.dp).clip(RoundedCornerShape(12.dp)).background(highlight)
            .combinedClickable(interactionSource = source, indication = ripple(), onClick = { vm.openEntry(pl, index) }, onLongClick = { open = true })
            .padding(start = 12.dp, top = 7.dp, bottom = 7.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            if (own != null) PlaylistCover(own, 48.dp, 8.dp)
            else Cover(e.imageUrl, 48.dp, 8.dp, shape = if (e.kind == ItemKind.Artist) CircleShape else RoundedCornerShape(8.dp),
                placeholder = when (e.kind) { ItemKind.Artist -> Icons.Rounded.Person; ItemKind.Album -> Icons.Rounded.Album; ItemKind.Radio -> Icons.Rounded.Radio; else -> Icons.Rounded.MusicNote })
            // Radios get a small badge, so they read as stations rather than songs.
            if (e.kind == ItemKind.Radio) Box(
                Modifier.align(Alignment.BottomEnd).padding(2.dp).size(18.dp).clip(CircleShape).background(Color.White),
                Alignment.Center,
            ) { Icon(Icons.Rounded.Radio, null, tint = Color.Black, modifier = Modifier.size(12.dp)) }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (active) { Icon(Icons.Rounded.GraphicEq, null, tint = Color.White, modifier = Modifier.size(15.dp)); Spacer(Modifier.width(4.dp)) }
                Text(own?.name ?: e.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(if (own != null) "Playlist · ${summary(own)}" else label(e), style = MaterialTheme.typography.bodyMedium, color = Glass.TextDim,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box {
            IconButton(onClick = { open = true }) { Icon(Icons.Rounded.MoreHoriz, "More", tint = Glass.TextDim) }
            DropdownMenu(open, onDismissRequest = close, containerColor = Color(0xF0202028), shape = RoundedCornerShape(16.dp)) {
                val playlists = menu.songs.playlists
                if (picking && playlists != null) {
                    PlaylistPickerItems(e, playlists, onBack = { picking = false }, onDone = close)
                    return@DropdownMenu
                }
                @Composable
                fun item(text: String, icon: ImageVector, tint: Color = Color.White, action: () -> Unit) = DropdownMenuItem(
                    text = { Text(text, fontWeight = FontWeight.SemiBold, color = tint) },
                    leadingIcon = { Icon(icon, null, tint = tint) },
                    onClick = { close(); action() },
                )
                val track = if (e.kind == ItemKind.Track) e.tracks?.firstOrNull() else null
                if (track != null) {
                    item("Play next", Icons.AutoMirrored.Rounded.QueueMusic) { menu.songs.playNext(track) }
                    item("Add to queue", Icons.AutoMirrored.Rounded.PlaylistAdd) { menu.songs.addToQueue(track) }
                }
                if (playlists != null) AddToPlaylistItem { picking = true }
                if (e.kind == ItemKind.Radio) {
                    item("Play radio", Icons.Rounded.Radio) { vm.playRadio(e) }
                    item("Get new songs", Icons.Rounded.Refresh) { vm.refreshRadio(pl, e) }
                }
                if (index > 0) item("Move up", Icons.Rounded.KeyboardArrowUp) { vm.moveEntry(pl, index, index - 1) }
                if (index < pl.entries.lastIndex) item("Move down", Icons.Rounded.KeyboardArrowDown) { vm.moveEntry(pl, index, index + 1) }
                item("Remove from this playlist", Icons.Rounded.Close, Color(0xFFFF6B6B)) { vm.removeEntry(pl, index) }
            }
        }
    }
}

/** New playlist (and what to add to it), rename, delete. */
@Composable
fun PlaylistDialogs(vm: MainViewModel) {
    val dialog by vm.playlistDialog.collectAsStateWithLifecycle()
    when (val d = dialog) {
        is PlaylistDialog.New -> NameDialog("New playlist", d.suggested, if (d.adding != null) "Create and add" else "Create",
            onDone = { vm.createPlaylist(it, d.adding) }, onDismiss = vm::dismissPlaylistDialog)
        is PlaylistDialog.Rename -> NameDialog("Rename playlist", d.name, "Rename",
            onDone = { vm.confirmRename(d.id, it) }, onDismiss = vm::dismissPlaylistDialog)
        is PlaylistDialog.Delete -> AlertDialog(
            onDismissRequest = vm::dismissPlaylistDialog,
            containerColor = Color(0xF0202028),
            title = { Text("Delete “${d.name}”?", fontWeight = FontWeight.Bold) },
            text = { Text("The playlist goes away. The songs, radios and albums in it stay where they are.") },
            confirmButton = { TextButton({ vm.confirmDelete(d.id) }) { Text("Delete", color = Color(0xFFFF6B6B), fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton(vm::dismissPlaylistDialog) { Text("Cancel", color = Color.White) } },
        )
        null -> Unit
    }
}

@Composable
private fun NameDialog(title: String, initial: String, action: String, onDone: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length))) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(100); runCatching { focus.requestFocus() } }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xF0202028),
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            TextField(
                name, { name = it }, singleLine = true,
                placeholder = { Text("Playlist name", color = Glass.TextDim) },
                shape = RoundedCornerShape(14.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Glass.FillStrong, unfocusedContainerColor = Glass.Fill,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, cursorColor = Color.White,
                ),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { if (name.text.isNotBlank()) onDone(name.text) }),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        },
        confirmButton = {
            TextButton({ onDone(name.text) }, enabled = name.text.isNotBlank()) {
                Text(action, color = if (name.text.isNotBlank()) Color.White else Glass.TextDim, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancel", color = Glass.TextDim) } },
    )
}

/** A glass pill at the top for a couple of seconds: "Added to Road trip". */
@Composable
fun ToastHost(vm: MainViewModel) {
    val toast by vm.toast.collectAsStateWithLifecycle()
    var shown by remember { mutableStateOf(toast) }
    LaunchedEffect(toast) {
        val t = toast ?: return@LaunchedEffect
        shown = t
        delay(2200)
        vm.clearToast(t)
    }
    Box(Modifier.fillMaxSize().statusBarsPadding().padding(top = 8.dp), contentAlignment = Alignment.TopCenter) {
        AnimatedVisibility(
            toast != null,
            enter = slideInVertically(spring(dampingRatio = 0.7f, stiffness = 420f)) { -it * 2 } + fadeIn(),
            exit = slideOutVertically(tween(200)) { -it } + fadeOut(tween(200)),
        ) {
            Text(
                shown?.text.orEmpty(), fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 24.dp).clip(RoundedCornerShape(22.dp)).background(Color(0xF0262630))
                    .padding(horizontal = 18.dp, vertical = 11.dp),
            )
        }
    }
}
