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
 * A bottom sheet's title: large (below a dialog's, above a page's
 * [SectionHeading]), and a heading for TalkBack. Spacing comes from
 * [modifier]: [SheetTitleDefaults.Padding] on its own line, or the row's
 * where the title shares one with other controls (Sort's Asc / Desc).
 */
@Composable
fun SheetTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.titleLarge, modifier = modifier.semantics { heading() })
}

object SheetTitleDefaults {
    /** Inset like the sheet's rows, with a little room above and below. */
    val Padding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
}
