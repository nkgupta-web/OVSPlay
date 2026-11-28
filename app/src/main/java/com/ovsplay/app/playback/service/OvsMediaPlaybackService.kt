package com.ovsplay.app.playback.service

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.ovsplay.app.MainActivity
import com.ovsplay.app.OVSPlayApplication
import com.ovsplay.app.playback.model.PlaybackMedia
import com.ovsplay.app.playback.repository.PlaybackRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Foreground Media3 MediaSessionService backing lockscreen, notification, and
 * Bluetooth headset AVRCP media controls (Play/Pause, +/-10s seek, Next/Previous).
 * Strictly enforces Vault Privacy by masking metadata to "Private Media" with zero artwork.
 */
@UnstableApi
class OvsMediaPlaybackService : MediaSessionService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaSession: MediaSession? = null

    private val app: OVSPlayApplication
        get() = application as OVSPlayApplication

    override fun onCreate() {
        super.onCreate()
        setMediaNotificationProvider(DefaultMediaNotificationProvider.Builder(this).build())

        val initialPlayer = app.playbackRepository.activePlayerFlow.value
        if (initialPlayer != null) {
            attachOrUpdateSession(initialPlayer)
        }

        serviceScope.launch {
            app.playbackRepository.activePlayerFlow.collectLatest { player ->
                if (player != null) {
                    attachOrUpdateSession(player)
                }
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        val current = mediaSession
        if (current != null) return current
        val activePlayer = app.playbackRepository.activePlayerFlow.value ?: return null
        return attachOrUpdateSession(activePlayer)
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val repo = app.playbackRepository
        val player = mediaSession?.player
        if (repo.isCurrentMediaPrivate() || player == null || !player.playWhenReady) {
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        mediaSession?.run {
            release()
            mediaSession = null
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun attachOrUpdateSession(player: Player): MediaSession {
        val wrapped = SessionForwardingPlayer(player, app.playbackRepository)
        val existing = mediaSession
        if (existing != null) {
            existing.player = wrapped
            return existing
        }
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivityPendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return MediaSession.Builder(this, wrapped)
            .setSessionActivity(sessionActivityPendingIntent)
            .build()
            .also { mediaSession = it }
    }

    private class SessionForwardingPlayer(
        delegate: Player,
        private val playbackRepository: PlaybackRepository
    ) : ForwardingPlayer(delegate) {

        override fun getMediaMetadata(): MediaMetadata = buildSanitizedMediaMetadata(
            media = playbackRepository.currentMedia.value,
            isPrivate = playbackRepository.isCurrentMediaPrivate(),
            base = super.getMediaMetadata()
        )

        override fun getPlaylistMetadata(): MediaMetadata = buildSanitizedMediaMetadata(
            media = playbackRepository.currentMedia.value,
            isPrivate = playbackRepository.isCurrentMediaPrivate(),
            base = super.getPlaylistMetadata()
        )

        override fun getAvailableCommands(): Player.Commands {
            val builder = super.getAvailableCommands().buildUpon()
                .add(COMMAND_PLAY_PAUSE)
                .add(COMMAND_SEEK_BACK)
                .add(COMMAND_SEEK_FORWARD)
            if (playbackRepository.hasNext()) {
                builder.add(COMMAND_SEEK_TO_NEXT)
                builder.add(COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
            } else {
                builder.remove(COMMAND_SEEK_TO_NEXT)
                builder.remove(COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
            }
            if (playbackRepository.hasPrevious()) {
                builder.add(COMMAND_SEEK_TO_PREVIOUS)
                builder.add(COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
            } else {
                builder.remove(COMMAND_SEEK_TO_PREVIOUS)
                builder.remove(COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
            }
            return builder.build()
        }

        override fun isCommandAvailable(command: Int): Boolean =
            availableCommands.contains(command)

        override fun play() {
            playbackRepository.play()
        }

        override fun pause() {
            playbackRepository.pause()
        }

        override fun setPlayWhenReady(playWhenReady: Boolean) {
            if (playWhenReady) {
                playbackRepository.play()
            } else {
                playbackRepository.pause()
            }
        }

        override fun getSeekBackIncrement(): Long = SEEK_STEP_MS

        override fun getSeekForwardIncrement(): Long = SEEK_STEP_MS

        override fun seekBack() {
            playbackRepository.seekByDeltaMs(-SEEK_STEP_MS)
        }

        override fun seekForward() {
            playbackRepository.seekByDeltaMs(SEEK_STEP_MS)
        }

        override fun hasNextMediaItem(): Boolean = playbackRepository.hasNext()

        override fun hasPreviousMediaItem(): Boolean = playbackRepository.hasPrevious()

        override fun seekToNext() {
            playbackRepository.playNextAsync()
        }

        override fun seekToNextMediaItem() {
            playbackRepository.playNextAsync()
        }

        override fun seekToPrevious() {
            playbackRepository.playPreviousAsync()
        }

        override fun seekToPreviousMediaItem() {
            playbackRepository.playPreviousAsync()
        }
    }

    companion object {
        const val PRIVATE_MEDIA_TITLE = "Private Media"
        private const val SEEK_STEP_MS = 10_000L

        internal fun buildSanitizedMediaMetadata(
            media: PlaybackMedia?,
            isPrivate: Boolean,
            base: MediaMetadata? = null
        ): MediaMetadata {
            if (isPrivate || media?.isPrivate == true) {
                return MediaMetadata.Builder()
                    .setTitle(PRIVATE_MEDIA_TITLE)
                    .setDisplayTitle(PRIVATE_MEDIA_TITLE)
                    .setArtist(null)
                    .setAlbumTitle(null)
                    .setSubtitle(null)
                    .setArtworkUri(null)
                    .setArtworkData(null, MediaMetadata.PICTURE_TYPE_OTHER)
                    .build()
            }
            val builder = base?.buildUpon() ?: MediaMetadata.Builder()
            if (base?.title.isNullOrBlank() && !media?.title.isNullOrBlank()) {
                builder.setTitle(media?.title)
            }
            if (base?.displayTitle.isNullOrBlank() && !media?.displayName.isNullOrBlank()) {
                builder.setDisplayTitle(media?.displayName)
            }
            if (base?.artist.isNullOrBlank() && !media?.artist.isNullOrBlank()) {
                builder.setArtist(media?.artist)
            }
            if (base?.albumTitle.isNullOrBlank() && !media?.album.isNullOrBlank()) {
                builder.setAlbumTitle(media?.album)
            }
            return builder.build()
        }
    }
}
