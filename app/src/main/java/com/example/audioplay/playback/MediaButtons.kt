package com.example.audioplay.playback

import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.SessionCommand
import com.example.audioplay.R

/**
 * The extra buttons in the system's media controls (notification, lock
 * screen, quick settings), in the empty spots beside previous and next:
 * shuffle on the left, close on the right.
 *
 * Each button's slots: the secondary spot beside previous / next where a
 * Media3 controller can place it, else overflow. The system's controls only
 * take overflow buttons (as the platform's "custom actions"; Media3 skips
 * buttons without that slot) and lay them out in their own free spots.
 *
 * Shuffle shows its state (lit while on) and switches it. Close stops and
 * clears the queue, like ✕ on the mini player; the system controls can't
 * show a dialog, so it doesn't ask first.
 */
@OptIn(UnstableApi::class)
object MediaButtons {
    val SHUFFLE_ON = SessionCommand("com.example.audioplay.SHUFFLE_ON", Bundle.EMPTY)
    val SHUFFLE_OFF = SessionCommand("com.example.audioplay.SHUFFLE_OFF", Bundle.EMPTY)
    val CLOSE = SessionCommand("com.example.audioplay.CLOSE", Bundle.EMPTY)

    /** What the buttons send; a controller must be allowed these to show them. */
    val commands = listOf(SHUFFLE_ON, SHUFFLE_OFF, CLOSE)

    /** The buttons, for the player's current shuffle state. */
    fun preferences(shuffleOn: Boolean): List<CommandButton> = listOf(
        CommandButton.Builder(if (shuffleOn) CommandButton.ICON_SHUFFLE_ON else CommandButton.ICON_SHUFFLE_OFF)
            // Says what a press does (read out by TalkBack).
            .setDisplayName(if (shuffleOn) "Turn shuffle off" else "Turn shuffle on")
            .setSessionCommand(if (shuffleOn) SHUFFLE_OFF else SHUFFLE_ON)
            .setSlots(CommandButton.SLOT_BACK_SECONDARY, CommandButton.SLOT_OVERFLOW)
            .build(),
        CommandButton.Builder(CommandButton.ICON_UNDEFINED)
            .setCustomIconResId(R.drawable.ic_close)
            .setDisplayName("Close player")
            .setSessionCommand(CLOSE)
            .setSlots(CommandButton.SLOT_FORWARD_SECONDARY, CommandButton.SLOT_OVERFLOW)
            .build(),
    )
}
