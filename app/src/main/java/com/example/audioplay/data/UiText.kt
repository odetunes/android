package com.example.audioplay.data

import androidx.annotation.PluralsRes
import androidx.annotation.StringRes

/**
 * Text for the user, decided where Android's resources aren't at hand: in
 * plain logic (so it stays testable without Android) or in the playback
 * service's data. Either the user's own words as they are, or the app's, by
 * string id, put into the app's language only where it's shown (resolve, in
 * ui/common/UiTexts.kt).
 */
sealed interface UiText {
    /** As it is: a name, a title, a path. */
    data class Plain(val text: String) : UiText

    /** The app's text, R.string.[id], with [args] filled in (each may be a UiText too). */
    data class Res(@StringRes val id: Int, val args: List<Any> = emptyList()) : UiText

    /** A count, by R.plurals.[id]: "1 song", "1,248 songs". */
    data class Count(@PluralsRes val id: Int, val n: Int) : UiText
}
