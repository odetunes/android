package com.example.audioplay.ui.common

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * The title over a group of rows on a page: small, in the accent colour, and
 * a heading for TalkBack (so its "headings" navigation jumps between groups).
 * Spacing comes from [modifier]: [SectionHeadingDefaults.PagePadding] on a plain
 * page, or the page's own where the heading sits in a row or padded block.
 */
@Composable
fun SectionHeading(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.semantics { heading() },
    )
}

object SectionHeadingDefaults {
    /** Between groups of rows on a plain page: inset like the rows, with room above. */
    val PagePadding = PaddingValues(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 4.dp)
}
