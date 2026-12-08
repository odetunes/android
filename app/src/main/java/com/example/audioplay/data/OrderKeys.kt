package com.example.audioplay.data

/**
 * Fractional order keys: sortable strings where [between] places a new key
 * strictly between two neighbours without changing either. Inserting or
 * moving an item in an ordered list is then a single row write.
 * (Ported from Lekhansa's src/lib/utils/order.ts.)
 *
 * SHAPE: an INTEGER part, then an optional FRACTION.
 *
 *   "a0" "a1" ... "az" "b00" ... "bzz" "c000" ...
 *    ^ marker: how many digits follow ('a' = 1, 'b' = 2, ...; 'Z' = 1, 'Y' = 2, ... going down)
 *
 * The marker keeps appends short: adding at the end increments the integer and
 * only widens when a whole digit space is used, so thousands of appends stay at
 * 3-4 characters.
 *
 * Keys compare as plain strings, byte by byte. That relies on '0' < 'A' < 'a',
 * so never compare them case-insensitively (SQLite's default BINARY collation
 * is correct; NOCASE would break the order).
 *
 * Unlike Lekhansa (many devices writing into the same gap), AudioPlay has one
 * writer, so the midpoint digit is chosen deterministically, not randomly.
 */
object OrderKeys {

    private const val DIGITS = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"
    private val ZERO = DIGITS.first()
    private val LAST = DIGITS.last()
    private val MID = DIGITS[DIGITS.length / 2]

    private fun rank(c: Char) = DIGITS.indexOf(c)

    /** marker -> digit count. Positive magnitudes count up from 'a', negative ones down from 'Z'. */
    private fun widthOf(marker: Char) = if (marker >= 'a') marker.code - 96 else 91 - marker.code

    private fun intPart(key: String) = key.substring(0, 1 + widthOf(key[0]))

    /** The integer one step up, or null when the space is exhausted. */
    private fun incInteger(x: String): String? {
        val marker = x[0]
        val digits = x.substring(1).toMutableList()
        var carry = true
        var i = digits.lastIndex
        while (carry && i >= 0) {
            val d = rank(digits[i]) + 1
            if (d == DIGITS.length) digits[i] = ZERO else { digits[i] = DIGITS[d]; carry = false }
            i--
        }
        if (!carry) return "$marker${digits.joinToString("")}"
        if (marker == 'Z') return "a$ZERO" // from the negative space into the positive one
        if (marker == 'z') return null
        val next = marker + 1
        if (next > 'a') digits.add(ZERO) else digits.removeAt(digits.lastIndex)
        return "$next${digits.joinToString("")}"
    }

    /** The integer one step down, or null when the space is exhausted. */
    private fun decInteger(x: String): String? {
        val marker = x[0]
        val digits = x.substring(1).toMutableList()
        var borrow = true
        var i = digits.lastIndex
        while (borrow && i >= 0) {
            val d = rank(digits[i]) - 1
            if (d < 0) digits[i] = LAST else { digits[i] = DIGITS[d]; borrow = false }
            i--
        }
        if (!borrow) return "$marker${digits.joinToString("")}"
        if (marker == 'a') return "Z$LAST"
        if (marker == 'A') return null
        val next = marker - 1
        if (next < 'Z') digits.add(LAST) else digits.removeAt(digits.lastIndex)
        return "$next${digits.joinToString("")}"
    }

    /** The middle digit strictly between two ranks, or null if none fits. */
    private fun midDigit(loRank: Int, hiRank: Int): Char? {
        val lo = loRank + 1
        val hi = hiRank - 1
        return if (hi < lo) null else DIGITS[(lo + hi) / 2]
    }

    /** A fraction strictly between [a] and [b]; an empty [b] means no upper bound. */
    private fun fracBetween(a: String, b: String): String? {
        var i = 0
        while (true) {
            val ac = if (i < a.length) a[i] else ZERO // digits past the end read as the lowest
            val bc = if (i < b.length) b[i] else null
            // Include the implied zeros when `a` is shorter than the walk position;
            // slicing `a` alone would shorten the key and put it outside the gap.
            val head = a.take(i).padEnd(i, ZERO)
            if (bc == null) {
                midDigit(rank(ac), DIGITS.length)?.let { return head + it }
                // a's digit is the highest there is: keep it and look at the next
                // position. (Appending a fixed digit here instead can rebuild `a`
                // itself, e.g. "zU" -> "z" + "U"; this always ends, because past
                // the end of `a` every digit reads as the lowest.)
                i++
                continue
            }
            if (ac == bc) { i++; continue }
            midDigit(rank(ac), rank(bc))?.let { return head + it }
            // Adjacent digits: keep a's digit and go deeper; anything above a's rest is still below b.
            val tail = fracBetween(a.drop(i + 1), "")
            return "$head$ac${tail ?: MID}"
        }
    }

    /**
     * A key strictly between [a] and [b]. null for an open end:
     * between(null, first) prepends, between(last, null) appends,
     * between(null, null) is the first key of an empty list.
     *
     * Returns null only when no key fits; the caller then re-spaces the list
     * with [spaced] and retries.
     */
    fun between(a: String?, b: String?): String? {
        val lo = a?.takeIf { it.isNotEmpty() }
        val hi = b?.takeIf { it.isNotEmpty() }
        if (lo != null && hi != null && lo >= hi) return null // out of order: refuse rather than corrupt
        val key = compute(lo, hi) ?: return null
        // Checked rather than trusted: a wrong key silently corrupts the order; refusing is recoverable.
        if ((lo != null && key <= lo) || (hi != null && key >= hi)) return null
        return key
    }

    private fun compute(lo: String?, hi: String?): String? {
        if (lo == null && hi == null) return "a$ZERO"
        if (lo == null) {
            val hiInt = intPart(hi!!)
            // "a0V" -> "a0": a prefix sorts before its extensions, so the bare integer is the closest key below.
            if (hi.length > hiInt.length) return hiInt
            return decInteger(hiInt)
        }
        if (hi == null) {
            val loInt = intPart(lo)
            incInteger(loInt)?.let { return it } // the cheap path: appends walk the integer
            return fracBetween(lo.substring(loInt.length), "")?.let { loInt + it }
        }
        val loInt = intPart(lo)
        val hiInt = intPart(hi)
        if (loInt == hiInt) {
            return fracBetween(lo.substring(loInt.length), hi.substring(hiInt.length))?.let { loInt + it }
        }
        val next = incInteger(loInt)
        if (next != null && next < hi) return next // a whole integer fits in the gap
        return fracBetween(lo.substring(loInt.length), "")?.let { loInt + it }
    }

    /** [count] evenly spaced keys, for (re)ordering a whole list in one pass. */
    fun spaced(count: Int): List<String> {
        val out = ArrayList<String>(count)
        var key: String? = "a$ZERO"
        while (out.size < count && key != null) {
            out += key
            key = incInteger(key)
        }
        return out
    }
}
