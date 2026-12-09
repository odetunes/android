package com.example.audioplay.data

import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * Text files from outside the app: a backup, a playlist, lyrics. Any file can
 * turn up where one is expected (a video picked by mistake), so each is read
 * only up to the size its kind can reasonably reach, never whole into memory.
 */
object TextFiles {

    /** The text in [input], or null when it's longer than [maxBytes]. */
    fun read(input: InputStream, maxBytes: Int): String? {
        val bytes = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            if (bytes.size() + read > maxBytes) return null
            bytes.write(buffer, 0, read)
        }
        return decode(bytes.toByteArray())
    }

    /** A text file's bytes: UTF-16 when it starts with a byte-order mark, else UTF-8. */
    fun decode(bytes: ByteArray): String = when {
        bytes.size >= 2 && (bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() ||
            bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) -> String(bytes, Charsets.UTF_16)
        else -> String(bytes, Charsets.UTF_8).removePrefix("\uFEFF")
    }
}
