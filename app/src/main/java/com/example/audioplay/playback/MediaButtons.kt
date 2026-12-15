package com.example.audioplay.playback

import android.content.Context
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.SessionCommand
import com.example.audioplay.R
import com.example.audioplay.data.LockScreenButton
import com.example.audioplay.data.LockScreenButtons

/**
 * The extra buttons in the system's media controls (notification, lock
 * screen, quick settings), in the two spots beside previous and next: the
 * two [LockScreenButtons] chosen in Settings (shuffle, repeat, close).
 *
 * Each button's slots: the secondary spot beside previous / next where a
 * Media3 controller can place it, else overflow. The system's controls only
 * take overflow buttons (as the platform's "custom actions"; Media3 skips
 * buttons without that slot) and lay them out in their own free spots.
 *
 * Shuffle and repeat show their state (shuffle lit while on; repeat's icon
 * for off, all or one) and change it, repeat in the full player's order:
 * off → one → all. Close stops the music and ends the service, keeping the
 * song, queue and position (see PlaybackService.stop); only the app's own ✕
 * empties the player, as it can ask first.
 */
@OptIn(UnstableApi::class)
object MediaButtons {
    val SHUFFLE_ON = SessionCommand("com.example.audioplay.SHUFFLE_ON", Bundle.EMPTY)
    val SHUFFLE_OFF = SessionCommand("com.example.audioplay.SHUFFLE_OFF", Bundle.EMPTY)
    val REPEAT = SessionCommand("com.example.audioplay.REPEAT", Bundle.EMPTY)
    val CLOSE = SessionCommand("com.example.audioplay.CLOSE", Bundle.EMPTY)

    /** What the buttons send; a controller must be allowed these to show them. */
    val commands = listOf(SHUFFLE_ON, SHUFFLE_OFF, REPEAT, CLOSE)

    /** The chosen [buttons], for the player's current shuffle and repeat. */
    fun preferences(context: Context, buttons: LockScreenButtons, shuffleOn: Boolean, repeatMode: Int): List<CommandButton> = listOf(
        button(context, buttons.first, shuffleOn, repeatMode, CommandButton.SLOT_BACK_SECONDARY),
        button(context, buttons.second, shuffleOn, repeatMode, CommandButton.SLOT_FORWARD_SECONDARY),
    )

    private fun button(context: Context, kind: LockScreenButton, shuffleOn: Boolean, repeatMode: Int, slot: Int): CommandButton {
        val builder = when (kind) {
            LockScreenButton.SHUFFLE ->
                CommandButton.Builder(if (shuffleOn) CommandButton.ICON_SHUFFLE_ON else CommandButton.ICON_SHUFFLE_OFF)
                    // Says what a press does (read out by TalkBack).
                    .setDisplayName(context.getString(if (shuffleOn) R.string.playback_shuffle_turn_off else R.string.playback_shuffle_turn_on))
                    .setSessionCommand(if (shuffleOn) SHUFFLE_OFF else SHUFFLE_ON)
            LockScreenButton.REPEAT ->
                CommandButton.Builder(
                    when (repeatMode) {
                        Player.REPEAT_MODE_ONE -> CommandButton.ICON_REPEAT_ONE
                        Player.REPEAT_MODE_ALL -> CommandButton.ICON_REPEAT_ALL
                        else -> CommandButton.ICON_REPEAT_OFF
                    },
                )
                    .setDisplayName(
                        context.getString(
                            when (nextRepeatMode(repeatMode)) {
                                Player.REPEAT_MODE_ONE -> R.string.playback_repeat_this_song
                                Player.REPEAT_MODE_ALL -> R.string.player_repeat_all
                                else -> R.string.playback_repeat_turn_off
                            },
                        ),
                    )
                    .setSessionCommand(REPEAT)
            LockScreenButton.CLOSE ->
                CommandButton.Builder(CommandButton.ICON_UNDEFINED)
                    .setCustomIconResId(R.drawable.ic_close)
                    .setDisplayName(context.getString(R.string.player_close))
                    .setSessionCommand(CLOSE)
        }
        return builder.setSlots(slot, CommandButton.SLOT_OVERFLOW).build()
    }
}

/** The repeat mode after [mode], as the full player's button cycles: off → one → all. */
fun nextRepeatMode(mode: Int) = when (mode) {
    Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ONE
    Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_ALL
    else -> Player.REPEAT_MODE_OFF
}
