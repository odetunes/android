package com.example.audioplay.ui.about

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.audioplay.R

/**
 * A row that opens [url] in the browser (or its app). With no address yet
 * (see ProjectLinks) it shows greyed out and says so.
 */
@Composable
fun LinkRow(label: String, icon: Int, url: String?, description: String? = null) {
    val uriHandler = LocalUriHandler.current
    ListItem(
        onClick = { url?.let(uriHandler::openUri) },
        enabled = url != null,
        leadingContent = { Icon(painterResource(icon), contentDescription = null) },
        trailingContent = { Icon(painterResource(R.drawable.ic_open_in_new), contentDescription = null) },
        supportingContent = (if (url == null) "Link coming soon" else description)?.let { { Text(it) } },
    ) { Text(label) }
}

/** A small titled group on the About and Support pages. */
@Composable
fun SectionHeading(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 4.dp)
            .semantics { heading() },
    )
}
