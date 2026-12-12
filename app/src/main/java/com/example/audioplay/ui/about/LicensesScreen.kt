package com.example.audioplay.ui.about

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.example.audioplay.R
import com.example.audioplay.ui.common.AppDialog
import com.example.audioplay.ui.common.BarScaffold
import com.example.audioplay.ui.common.DetailTopBar
import com.example.audioplay.ui.common.pageCoverPadding

/**
 * About → Open source licenses: every library the app ships with (see
 * [loadOpenSourceLibraries]), by name, with who makes it, its version and
 * its licences. Tapping a library shows its links; View license shows the
 * licence text in a dialog, from the app itself, so it works offline (a
 * licence the app has no text for opens its web address instead).
 */
@Composable
fun LicensesScreen(onBack: () -> Unit) {
    val resources = LocalResources.current
    val libraries by produceState<List<OpenSourceLibrary>?>(null, resources) { value = loadOpenSourceLibraries(resources) }
    // The library showing its links, and the one whose licence is open: by id, so both survive rotation.
    var linksOf by rememberSaveable { mutableStateOf<String?>(null) }
    var licenseOf by rememberSaveable { mutableStateOf<String?>(null) }
    BarScaffold(topBar = { DetailTopBar(stringResource(R.string.about_licenses), null, onBack, look = it) }) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pageCoverPadding()) {
            items(libraries.orEmpty(), key = { it.id }) { library ->
                LibraryRow(
                    library,
                    linksShown = linksOf == library.id,
                    onToggleLinks = { linksOf = if (linksOf == library.id) null else library.id },
                    onViewLicense = { licenseOf = library.id },
                )
            }
        }
    }
    libraries?.firstOrNull { it.id == licenseOf }?.let { library ->
        LicenseDialog(library, onDismiss = { licenseOf = null })
    }
}

@Composable
private fun LibraryRow(library: OpenSourceLibrary, linksShown: Boolean, onToggleLinks: () -> Unit, onViewLicense: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    Column(
        Modifier
            .fillMaxWidth()
            .then(if (linksShown) Modifier.background(MaterialTheme.colorScheme.surfaceContainer) else Modifier)
            .clickable(
                onClickLabel = stringResource(if (linksShown) R.string.licenses_hide_links else R.string.licenses_show_links),
                onClick = onToggleLinks,
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Text(library.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            library.version?.let {
                Spacer(Modifier.width(12.dp))
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        library.author?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (library.licenses.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 8.dp),
            ) {
                library.licenses.forEach { license ->
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
                        Text(
                            license.name,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }
        AnimatedVisibility(linksShown) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 12.dp),
            ) {
                library.source?.let { url ->
                    OutlinedButton(onClick = { uriHandler.openUri(url) }) { Text(stringResource(R.string.licenses_source)) }
                }
                library.website?.let { url ->
                    OutlinedButton(onClick = { uriHandler.openUri(url) }) { Text(stringResource(R.string.licenses_website)) }
                }
                library.sponsor?.let { url ->
                    OutlinedButton(onClick = { uriHandler.openUri(url) }) { Text(stringResource(R.string.licenses_sponsor)) }
                }
                val licenseUrl = library.licenses.firstNotNullOfOrNull { it.url }
                when {
                    library.licenses.any { it.text != null } ->
                        Button(onClick = onViewLicense) { Text(stringResource(R.string.licenses_view_license)) }
                    licenseUrl != null ->
                        Button(onClick = { uriHandler.openUri(licenseUrl) }) { Text(stringResource(R.string.licenses_view_license)) }
                }
            }
        }
    }
}

/**
 * [library]'s licence text, titled with the licence's name. A library under
 * more than one licence shows each, under its own name.
 */
@Composable
private fun LicenseDialog(library: OpenSourceLibrary, onDismiss: () -> Unit) {
    val licenses = library.licenses.filter { it.text != null }
    AppDialog(
        title = licenses.singleOrNull()?.name ?: library.name,
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.ok)) } },
    ) {
        licenses.forEachIndexed { index, license ->
            if (licenses.size > 1) {
                Text(
                    license.name,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier
                        .padding(top = if (index > 0) 24.dp else 0.dp, bottom = 8.dp)
                        .semantics { heading() },
                )
            }
            Text(license.text.orEmpty())
        }
    }
}
