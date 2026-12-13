package com.example.audioplay.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.ForwardingSimpleBasePlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/**
 * The player as everything outside the service sees it (our UI, the system's
 * media controls, headphones, Bluetooth): ExoPlayer, plus the queue's rules
 * (see QueueScope), which ExoPlayer doesn't know:
 *
 * - Adding songs (Play next, Add to queue, from any controller) goes to
 *   [addItems], which starts the queue if there's none.
 * - On the queue's last song (repeat off) ExoPlayer has no next song, but
 *   ours does: the list behind the queue continues. So while
 *   [canLeaveQueue], Next stays available, and pressing it calls [leaveQueue].
 * - Repeat one repeats a song that ends by itself; Next and Previous still
 *   move on. At the ends (in play order, shuffled or not) Media3 treats
 *   repeat one as repeat off: no next song after the last, no previous
 *   before the first. Ours wraps around, as repeat all does: Next on the
 *   last song goes to the first; Previous on the first (in its first
 *   seconds, when Previous goes back a song rather than restarting it) goes
 *   to the last.
 *
 * - Back and forward jump by the seek step in Settings ([seekStepMs]), not
 *   ExoPlayer's own (fixed when it's built): every controller reads the
 *   step from here, and every seek back or forward comes through here.
 *
 * - While [hidesDetails] (Settings: song in system controls), what's
 *   playing shows as [plainTitle] alone: no artist, no artwork. Only the
 *   now-playing details change, which the system's controls, the
 *   notification, cars and watches show; each song's own details (which our
 *   UI reads) stay.
 *
 * Media3's ForwardingSimpleBasePlayer: it forwards everything else and
 * re-reads [getState] whenever the wrapped player changes; call [refresh]
 * when the queue or the seek step changes without the player changing.
 */
@OptIn(UnstableApi::class)
class ScopedPlayer(
    player: Player,
    private val canLeaveQueue: () -> Boolean,
    private val leaveQueue: () -> Unit,
    private val addItems: (index: Int, items: List<MediaItem>) -> Unit,
    private val seekStepMs: () -> Long,
    private val hidesDetails: () -> Boolean,
    private val plainTitle: CharSequence,
) : ForwardingSimpleBasePlayer(player) {

    override fun handleAddMediaItems(index: Int, mediaItems: List<MediaItem>): ListenableFuture<*> {
        addItems(index, mediaItems)
        return Futures.immediateVoidFuture()
    }

    override fun getState(): State {
        val state = super.getState()
        val step = seekStepMs()
        val built = state.buildUpon().setSeekBackIncrementMs(step).setSeekForwardIncrementMs(step)
        // The timeline's count, not playlist.size: the playlist is built item by item on each read.
        val wraps = wrapsAround(state.repeatMode, state.timeline.windowCount)
        if (canLeaveQueue() || wraps) {
            val commands = state.availableCommands.buildUpon()
                .addAll(Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                .apply { if (wraps) add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM) }
                .build()
            built.setAvailableCommands(commands)
        }
        if (hidesDetails()) {
            val plain = MediaMetadata.Builder()
                .setTitle(plainTitle)
                .setDurationMs(state.currentMetadata.durationMs)
                .build()
            built.setPlaylist(state.timeline, state.currentTracks, plain)
        }
        return built.build()
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        // Next with no next song in the playlist arrives as a seek to "no song".
        val isNext = seekCommand == Player.COMMAND_SEEK_TO_NEXT || seekCommand == Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM
        if (isNext && mediaItemIndex == C.INDEX_UNSET) {
            if (canLeaveQueue()) {
                leaveQueue()
                return Futures.immediateVoidFuture()
            }
            if (wrapsAround(repeatMode, mediaItemCount)) {
                return seekToSong(currentTimeline.getFirstWindowIndex(shuffleModeEnabled))
            }
        }
        if (wrapsAround(repeatMode, mediaItemCount) && isPreviousWithNoneBefore(mediaItemIndex, seekCommand)) {
            return seekToSong(currentTimeline.getLastWindowIndex(shuffleModeEnabled))
        }
        // Back and forward arrive here already worked out with our step (see
        // getState); passed on as such, ExoPlayer would jump by its own.
        if (seekCommand == Player.COMMAND_SEEK_BACK || seekCommand == Player.COMMAND_SEEK_FORWARD) {
            return super.handleSeek(mediaItemIndex, positionMs, Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
        }
        return super.handleSeek(mediaItemIndex, positionMs, seekCommand)
    }

    /**
     * Previous on the first song, where Media3 finds no song before it.
     * Previous (the button) then arrives as a restart of the current song, as
     * it does past the first seconds; only within them is it a going back.
     * Previous song (e.g. a swipe) arrives as a seek to "no song".
     */
    private fun isPreviousWithNoneBefore(mediaItemIndex: Int, seekCommand: Int) = when (seekCommand) {
        Player.COMMAND_SEEK_TO_PREVIOUS ->
            !hasPreviousMediaItem() && currentPosition <= maxSeekToPreviousPosition
        Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> mediaItemIndex == C.INDEX_UNSET
        else -> false
    }

    /**
     * As a seek to that song: passed on as Next or Previous, ExoPlayer would
     * do its own Next or Previous, which finds none.
     */
    private fun seekToSong(index: Int) = super.handleSeek(index, C.TIME_UNSET, Player.COMMAND_SEEK_TO_MEDIA_ITEM)

    private fun wrapsAround(repeatMode: Int, songCount: Int) =
        repeatMode == Player.REPEAT_MODE_ONE && songCount > 0

    /** The queue, the seek step or [hidesDetails] changed: re-read them. */
    fun refresh() = invalidateState()
}
