package com.example.audioplay.data

import java.text.Collator
import androidx.annotation.StringRes
import com.example.audioplay.R

/** The ways a list can be sorted (the Sort sheet's options). */
enum class SortField(@StringRes val labelRes: Int) {
    DATE_ADDED(R.string.sort_date_added),
    ALPHABETICAL(R.string.sort_alphabetical),
    DURATION(R.string.sort_duration),
    RELEASE_DATE(R.string.sort_release_date),
}

data class SortOrder(val field: SortField, val ascending: Boolean) {
    /** Stored form, e.g. "ALPHABETICAL:asc". */
    fun encode() = "${field.name}:${if (ascending) "asc" else "desc"}"

    companion object {
        val DEFAULT = SortOrder(SortField.ALPHABETICAL, ascending = true)

        fun decode(s: String?): SortOrder? {
            val (field, dir) = s?.split(':')?.takeIf { it.size == 2 } ?: return null
            val f = SortField.entries.firstOrNull { it.name == field } ?: return null
            return SortOrder(f, dir == "asc")
        }
    }
}

/**
 * What a list item offers to sort on. Values a kind of item doesn't have
 * (an artist has no duration) are null, and unknown values (no year in the
 * tags) are null too: both always sort last, whatever the direction.
 */
class SortKeys<T>(
    val title: (T) -> String,
    val dateAddedSec: (T) -> Long? = { null },
    val durationMs: (T) -> Long? = { null },
    val year: (T) -> Int? = { null },
)

/**
 * Sorts by [order], then alphabetically to break ties.
 *
 * Alphabetical uses a Collator: language-aware comparison, so "Émile" sorts
 * with "Emile" and case is ignored, unlike plain string comparison.
 */
fun <T> List<T>.sortedBy(order: SortOrder, keys: SortKeys<T>): List<T> {
    // A Collator isn't thread-safe; one per sort keeps this safe to call anywhere.
    val collator = Collator.getInstance().apply { strength = Collator.SECONDARY }
    // Each title's collation key made once, not two titles compared afresh in
    // each of a sort's n·log n comparisons. Items are sorted by their index.
    val titles = map { collator.getCollationKey(keys.title(it)) }
    val byTitle = Comparator<Int> { a, b -> titles[a].compareTo(titles[b]) }
    fun <K : Comparable<K>> by(key: (T) -> K?) = nullsLast(order.ascending) { i: Int -> key(this[i]) }

    val primary: Comparator<Int> = when (order.field) {
        SortField.ALPHABETICAL -> if (order.ascending) byTitle else byTitle.reversed()
        SortField.DATE_ADDED -> by(keys.dateAddedSec)
        SortField.DURATION -> by(keys.durationMs)
        SortField.RELEASE_DATE -> by(keys.year)
    }
    return indices.sortedWith(primary.then(byTitle)).map(::get)
}

private fun <T, K : Comparable<K>> nullsLast(ascending: Boolean, key: (T) -> K?) = Comparator<T> { a, b ->
    val ka = key(a)
    val kb = key(b)
    when {
        ka == null && kb == null -> 0
        ka == null -> 1
        kb == null -> -1
        ascending -> ka.compareTo(kb)
        else -> kb.compareTo(ka)
    }
}

/** Sort keys for each kind of list. */
object SortKeysFor {
    val songs = SortKeys<Song>(
        title = { it.title },
        dateAddedSec = { it.dateAddedSec },
        durationMs = { it.durationMs },
        year = { it.year },
    )
    val artists = SortKeys<ArtistGroup>(title = { it.name ?: "" }, dateAddedSec = { it.latestAddedSec })
    val albums = SortKeys<AlbumGroup>(
        title = { it.title ?: "" },
        dateAddedSec = { it.latestAddedSec },
        year = { it.year },
    )
    val folders = SortKeys<FolderGroup>(title = { it.name }, dateAddedSec = { it.latestAddedSec })
    val genres = SortKeys<GenreGroup>(title = { it.name ?: "" }, dateAddedSec = { it.latestAddedSec })
}
