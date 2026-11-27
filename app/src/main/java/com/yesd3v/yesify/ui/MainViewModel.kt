package com.yesd3v.yesify.ui

import android.app.Application
import android.content.ComponentName
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.yesd3v.yesify.data.Track
import com.yesd3v.yesify.data.YouTubeMusic
import com.yesd3v.yesify.playback.PlaybackService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class QueueEntry(val index: Int, val videoId: String, val title: String, val artist: String, val imageUrl: String?)

data class PlayerUi(
    val title: String = "",
    val artist: String = "",
    val imageUrl: String? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val hasPrevious: Boolean = false,
    val hasNext: Boolean = false,
    val queue: List<QueueEntry> = emptyList(),
    val currentIndex: Int = -1,
    val error: String? = null,
) {
    val hasTrack get() = currentIndex >= 0
}

data class SearchUi(
    val query: String = "",
    val loading: Boolean = false,
    val results: List<Track> = emptyList(),
    val error: String? = null,
)

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val music = YouTubeMusic()
    private var controller: MediaController? = null
    private var searchJob: Job? = null

    private val _search = MutableStateFlow(SearchUi())
    val search: StateFlow<SearchUi> = _search

    private val _player = MutableStateFlow(PlayerUi())
    val player: StateFlow<PlayerUi> = _player

    init {
        viewModelScope.launch {
            val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
            val c = MediaController.Builder(app, token).buildAsync().await()
            controller = c
            c.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) = refresh()
            })
            refresh()
            // The seek bar's position.
            while (isActive) {
                delay(500)
                if (c.isPlaying) refresh()
            }
        }
    }

    // ================================================================ search

    fun onQueryChange(q: String) {
        _search.value = _search.value.copy(query = q)
    }

    fun runSearch() {
        val q = _search.value.query.trim()
        if (q.isEmpty()) return
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _search.value = _search.value.copy(loading = true, error = null)
            _search.value = try {
                _search.value.copy(loading = false, results = music.searchSongs(q))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _search.value.copy(loading = false, error = "Search failed: ${e.message}")
            }
        }
    }

    // ================================================================ playback

    /** Plays a search result, then keeps going with its radio, as YouTube Music does. */
    fun play(track: Track) {
        val c = controller ?: return
        c.setMediaItem(PlaybackService.mediaItem(track))
        c.prepare()
        c.play()
        appendRadio(track.videoId)
    }

    fun addToQueue(track: Track) {
        val c = controller ?: return
        c.addMediaItem(PlaybackService.mediaItem(track))
        if (c.mediaItemCount == 1) { c.prepare(); c.play() }
    }

    private fun appendRadio(videoId: String) = viewModelScope.launch {
        val more = runCatching { music.radio(videoId) }.getOrNull() ?: return@launch
        val c = controller ?: return@launch
        if (c.mediaItemCount == 0 || c.getMediaItemAt(0).mediaId != videoId) return@launch // another song was tapped meanwhile
        val have = (0 until c.mediaItemCount).map { c.getMediaItemAt(it).mediaId }.toSet()
        c.addMediaItems(more.filter { it.videoId !in have }.map(PlaybackService::mediaItem))
    }

    fun togglePlay() {
        val c = controller ?: return
        if (c.isPlaying) c.pause() else {
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            c.play()
        }
    }

    fun next() { controller?.seekToNextMediaItem() }

    fun previous() { controller?.seekToPrevious() }

    fun seekTo(ms: Long) { controller?.seekTo(ms); refresh() }

    fun jumpTo(index: Int) { controller?.run { seekTo(index, 0); play() } }

    fun removeFromQueue(index: Int) { controller?.removeMediaItem(index) }

    private fun refresh() {
        val c = controller ?: return
        val md = c.mediaMetadata
        val queue = (0 until c.mediaItemCount).map { i ->
            val item: MediaItem = c.getMediaItemAt(i)
            QueueEntry(i, item.mediaId, item.mediaMetadata.title?.toString().orEmpty(),
                item.mediaMetadata.artist?.toString().orEmpty(), item.mediaMetadata.artworkUri?.toString())
        }
        _player.value = PlayerUi(
            title = md.title?.toString().orEmpty(),
            artist = md.artist?.toString().orEmpty(),
            imageUrl = md.artworkUri?.toString(),
            isPlaying = c.isPlaying,
            isBuffering = c.playbackState == Player.STATE_BUFFERING,
            positionMs = c.currentPosition.coerceAtLeast(0),
            durationMs = c.duration.takeIf { it > 0 } ?: (md.durationMs ?: 0),
            hasPrevious = c.mediaItemCount > 0,
            hasNext = c.hasNextMediaItem(),
            queue = queue,
            currentIndex = if (c.mediaItemCount == 0) -1 else c.currentMediaItemIndex,
            error = c.playerError?.let { "Couldn't play: ${it.errorCodeName}" },
        )
    }

    override fun onCleared() {
        controller?.release()
        controller = null
    }
}
