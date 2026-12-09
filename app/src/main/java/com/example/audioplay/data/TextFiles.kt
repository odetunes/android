package com.example.audioplay.data

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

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

    /**
     * A text file's bytes: UTF-16 when it starts with a byte-order mark;
     * UTF-8 when they are valid UTF-8 (as every file from the last two
     * decades is, and plain ASCII too); else Windows-1252, the Latin-1
     * superset older Windows tools save in (a Winamp .m3u, an old .lrc).
     * Read as UTF-8, those would turn every accented letter into "�".
     */
    fun decode(bytes: ByteArray): String = when {
        bytes.size >= 2 && (bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() ||
            bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) -> String(bytes, Charsets.UTF_16)
        else -> (strictUtf8(bytes) ?: String(bytes, WINDOWS_1252)).removePrefix("\uFEFF")
    }

    /** [bytes] as UTF-8, or null if they aren't valid UTF-8. */
    private fun strictUtf8(bytes: ByteArray): String? = try {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString()
    } catch (_: CharacterCodingException) {
        null
    }

    private val WINDOWS_1252: Charset = Charset.forName("windows-1252")
}
