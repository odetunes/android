package com.example.audioplay.ui.about

import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.example.audioplay.R
import com.example.audioplay.ui.common.CenteredListItem

/**
 * A row that opens [url] in the browser (or its app). With no address yet
 * (see ProjectLinks) it shows greyed out and says so.
 */
@Composable
fun LinkRow(label: String, icon: Int, url: String?, description: String? = null) {
    val uriHandler = LocalUriHandler.current
    CenteredListItem(
        onClick = { url?.let(uriHandler::openUri) },
        enabled = url != null,
        leadingContent = { Icon(painterResource(icon), contentDescription = null) },
        trailingContent = { Icon(painterResource(R.drawable.ic_open_in_new), contentDescription = null) },
        supportingContent = (if (url == null) stringResource(R.string.about_link_coming_soon) else description)?.let { { Text(it) } },
    ) { Text(label) }
}
