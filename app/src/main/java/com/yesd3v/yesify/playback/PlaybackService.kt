// SPDX-FileCopyrightText: 2026 YesD3v
// SPDX-License-Identifier: GPL-3.0-only

package com.yesd3v.yesify.playback

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.yesd3v.yesify.R
import com.yesd3v.yesify.data.Downloads
import com.yesd3v.yesify.data.StreamResolver
import com.yesd3v.yesify.data.Track
import com.yesd3v.yesify.ui.MainActivity
import okhttp3.OkHttpClient

/**
 * Plays the queue in the background with ExoPlayer, and shows it on the lock screen and in the
 * notification through a MediaSession. Queue items carry a `yesify://<videoId>` URI that's turned
 * into a real YouTube audio link only when ExoPlayer loads it, so a long queue costs nothing up front.
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

    private var session: MediaSession? = null
    private var retried: String? = null

    override fun onCreate() {
        super.onCreate()

        Downloads.init(filesDir)
        val http = OkHttpDataSource.Factory(OkHttpClient()).setUserAgent(StreamResolver.USER_AGENT)
        // Downloaded songs play from the phone; the rest stream.
        val resolving = ResolvingDataSource.Factory(DefaultDataSource.Factory(this, http)) { spec ->
            if (spec.uri.scheme != SCHEME) return@Factory spec
            val id = spec.uri.lastPathSegment!!
            Downloads.file(id)?.let { spec.withUri(Uri.fromFile(it)) } ?: spec.withUri(StreamResolver.audioUrl(id).toUri())
        }

        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(resolving))
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        // A link can expire or be refused (403): look it up again once, then skip the song.
        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                val id = player.currentMediaItem?.mediaId ?: return
                StreamResolver.forget(id)
                if (retried != id) {
                    retried = id
                    player.prepare()
                    player.play()
                } else if (player.hasNextMediaItem()) {
                    player.seekToNextMediaItem()
                    player.prepare()
                    player.play()
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (mediaItem?.mediaId != retried) retried = null
            }
        })

        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        session = MediaSession.Builder(this, player)
            .setSessionActivity(open)
            .setCallback(object : MediaSession.Callback {
                // Items sent by the UI's MediaController arrive without their URI: rebuild it from the id.
                override fun onAddMediaItems(
                    mediaSession: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    mediaItems: MutableList<MediaItem>,
                ): ListenableFuture<MutableList<MediaItem>> =
                    Futures.immediateFuture(mediaItems.map { it.buildUpon().setUri(uriFor(it.mediaId)).build() }.toMutableList())
            })
            .build()

        setMediaNotificationProvider(DefaultMediaNotificationProvider.Builder(this).build().apply {
            setSmallIcon(R.drawable.ic_notification)
        })
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    /**
     * Swiping Yesify away from recent apps closes it, music included. (Playing on after the window is
     * closed is a PC thing, where Yesify lives in the tray.) Locking the phone or switching apps keeps playing.
     */
    override fun onTaskRemoved(rootIntent: Intent?) {
        pauseAllPlayersAndStopSelf()
    }

    override fun onDestroy() {
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }

    companion object {
        const val SCHEME = "yesify"

        fun uriFor(videoId: String): Uri = "$SCHEME://track/$videoId".toUri()

        fun mediaItem(track: Track): MediaItem = MediaItem.Builder()
            .setMediaId(track.videoId)
            .setUri(uriFor(track.videoId))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(track.title)
                    .setArtist(track.artist)
                    .setAlbumTitle(track.album.ifEmpty { null })
                    .setArtworkUri(track.imageUrl?.toUri())
                    .setDurationMs(track.durationMs.takeIf { it > 0 })
                    .setIsPlayable(true)
                    .setIsBrowsable(false)
                    .setExtras(Bundle().apply { putString(EXTRA_TRACK, track.toJson().toString()) })
                    .build()
            )
            .build()

        private const val EXTRA_TRACK = "yesify.track"

        /** The song behind a queue item (all of it: ids for its artist and album pages too). */
        fun trackOf(item: MediaItem): Track {
            item.mediaMetadata.extras?.getString(EXTRA_TRACK)?.let { json ->
                runCatching { return Track.fromJson(org.json.JSONObject(json)) }
            }
            val md = item.mediaMetadata
            return Track(
                videoId = item.mediaId,
                title = md.title?.toString().orEmpty(),
                artist = md.artist?.toString().orEmpty(),
                album = md.albumTitle?.toString().orEmpty(),
                durationMs = md.durationMs ?: 0,
                imageUrl = md.artworkUri?.toString(),
            )
        }
    }
}
