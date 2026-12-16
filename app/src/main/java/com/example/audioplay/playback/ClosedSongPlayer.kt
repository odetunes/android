package com.example.audioplay.playback

import androidx.annotation.OptIn
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi

/**
 * The empty player as the mini and full player see it while they show the
 * song closed by ✕ in the system's media controls (see ResumeProtocol): that
 * song is current, and Play, Next and Previous are offered and [resume] it
 * first. The empty player itself offers none of them (Media3's buttons need
 * a current song), and loading it on show would bring the system's media
 * card straight back.
 */
@OptIn(UnstableApi::class) // ForwardingPlayer
internal class ClosedSongPlayer(
    player: Player,
    private val song: MediaItem,
    private val resume: (ResumeProtocol.Then) -> Unit,
) : ForwardingPlayer(player) {

    override fun getCurrentMediaItem(): MediaItem = song

    override fun getMediaMetadata(): MediaMetadata = song.mediaMetadata

    override fun isCommandAvailable(command: Int): Boolean = command in OFFERED || super.isCommandAvailable(command)

    override fun getAvailableCommands(): Player.Commands = super.getAvailableCommands().buildUpon().addAll(*OFFERED).build()

    // Media3's Play button prepares an idle player first: the loading does that.
    override fun prepare() = Unit

    override fun play() = resume(ResumeProtocol.Then.PLAY)

    override fun setPlayWhenReady(playWhenReady: Boolean) {
        if (playWhenReady) play()
    }

    override fun seekToNext() = resume(ResumeProtocol.Then.NEXT)

    override fun seekToNextMediaItem() = seekToNext()

    override fun seekToPrevious() = resume(ResumeProtocol.Then.PREVIOUS)

    override fun seekToPreviousMediaItem() = seekToPrevious()

    private companion object {
        val OFFERED = intArrayOf(
            Player.COMMAND_PLAY_PAUSE,
            Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_NEXT,
            Player.COMMAND_SEEK_TO_PREVIOUS,
        )
    }
}
