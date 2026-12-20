package com.example.audioplay.ui.common

import android.content.ClipData
import android.content.Context
import android.content.Intent
import com.example.audioplay.data.Song

/**
 * What Share does with [songs]: sends [files], their files; [skipped]
 * tracks of an album kept as one file aren't files of their own, so they're
 * left out. More than [MAX_SHARED] files are [tooMany]: none is sent.
 */
data class SharePlan(val files: List<Song>, val skipped: Int, val tooMany: Boolean)

/**
 * At most this many files at once: Android passes their addresses to the
 * other app in one message, which fails past about 1 MB.
 */
const val MAX_SHARED = 500

fun planShare(songs: List<Song>): SharePlan {
    val files = songs.filterNot { it.isCueTrack }
    return SharePlan(files, songs.size - files.size, tooMany = files.size > MAX_SHARED)
}

/**
 * Android's share sheet with the songs' files (from [planShare]): the app
 * picked gets to read just those, for this share.
 */
fun shareSongs(context: Context, files: List<Song>) {
    if (files.isEmpty()) return
    val uris = files.map { it.uri }
    val send = if (uris.size == 1) {
        Intent(Intent.ACTION_SEND)
            .setType(context.contentResolver.getType(uris[0]) ?: "audio/*")
            .putExtra(Intent.EXTRA_STREAM, uris[0])
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE)
            .setType("audio/*")
            .putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
    }
    // The addresses go as clip data too: what the read grant covers, through the chooser.
    send.clipData = ClipData.newRawUri(null, uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
    send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, null))
}
