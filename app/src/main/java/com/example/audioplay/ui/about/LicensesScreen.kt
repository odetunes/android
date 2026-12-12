package com.example.audioplay.ui.about

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.audioplay.R
import com.example.audioplay.ui.common.AppDialog
import com.example.audioplay.ui.common.BarScaffold
import com.example.audioplay.ui.common.DetailTopBar
import com.example.audioplay.ui.common.formatCount
import com.example.audioplay.ui.common.pageCoverPadding

/**
 * About → Open source licenses: what the app ships with (see
 * [loadOpenSourceLibraries]), grouped by maker and licence (see
 * [groupLibraries]), by name, with each group's licences. Tapping a group
 * shows its packages with their versions, and its links; View license shows
 * the licence text in a dialog, from the app itself, so it works offline (a
 * licence the app has no text for opens its web address instead).
 */
@Composable
fun LicensesScreen(onBack: () -> Unit) {
    val resources = LocalResources.current
    val groups by produceState<List<OpenSourceGroup>?>(null, resources) {
        value = groupLibraries(loadOpenSourceLibraries(resources))
    }
    // The group showing its details, and the one whose licence is open: by id, so both survive rotation.
    var detailsOf by rememberSaveable { mutableStateOf<String?>(null) }
    var licenseOf by rememberSaveable { mutableStateOf<String?>(null) }
    BarScaffold(topBar = { DetailTopBar(stringResource(R.string.about_licenses), null, onBack, look = it) }) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pageCoverPadding()) {
            items(groups.orEmpty(), key = { it.id }) { group ->
                GroupRow(
                    group,
                    detailsShown = detailsOf == group.id,
                    onToggleDetails = { detailsOf = if (detailsOf == group.id) null else group.id },
                    onViewLicense = { licenseOf = group.id },
                )
            }
        }
    }
    groups?.firstOrNull { it.id == licenseOf }?.let { group ->
        LicenseDialog(group, onDismiss = { licenseOf = null })
    }
}

@Composable
private fun GroupRow(group: OpenSourceGroup, detailsShown: Boolean, onToggleDetails: () -> Unit, onViewLicense: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    val single = group.libraries.singleOrNull()
    Column(
        Modifier
            .fillMaxWidth()
            .then(if (detailsShown) Modifier.background(MaterialTheme.colorScheme.surfaceContainer) else Modifier)
            .clickable(
                onClickLabel = stringResource(if (detailsShown) R.string.licenses_hide_details else R.string.licenses_show_details),
                onClick = onToggleDetails,
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(group.name, style = MaterialTheme.typography.titleMedium)
        // "Chris Banes · 3 libraries", or for one library "Calvin Liang · 3.1.0".
        val details = listOfNotNull(
            group.maker?.takeIf { it != group.name },
            if (single != null) single.version
            else pluralStringResource(R.plurals.licenses_library_count, group.libraries.size, formatCount(group.libraries.size)),
        )
        if (details.isNotEmpty()) {
            Text(details.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (group.licenses.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 8.dp),
            ) {
                group.licenses.forEach { license ->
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
        AnimatedVisibility(detailsShown) {
            Column {
                // Each package in the group, with its version.
                if (single == null) {
                    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        group.libraries.forEach { library ->
                            Text(
                                listOfNotNull(library.name, library.version).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 12.dp),
                ) {
                    group.source?.let { url ->
                        OutlinedButton(onClick = { uriHandler.openUri(url) }) { Text(stringResource(R.string.licenses_source)) }
                    }
                    group.website?.let { url ->
                        OutlinedButton(onClick = { uriHandler.openUri(url) }) { Text(stringResource(R.string.licenses_website)) }
                    }
                    group.sponsor?.let { url ->
                        OutlinedButton(onClick = { uriHandler.openUri(url) }) { Text(stringResource(R.string.licenses_sponsor)) }
                    }
                    val licenseUrl = group.licenses.firstNotNullOfOrNull { it.url }
                    when {
                        group.licenses.any { it.text != null } ->
                            Button(onClick = onViewLicense) { Text(stringResource(R.string.licenses_view_license)) }
                        licenseUrl != null ->
                            Button(onClick = { uriHandler.openUri(licenseUrl) }) { Text(stringResource(R.string.licenses_view_license)) }
                    }
                }
            }
        }
    }
}

/**
 * [group]'s licence text, titled with the licence's name. A group under
 * more than one licence shows each, under its own name.
 */
@Composable
private fun LicenseDialog(group: OpenSourceGroup, onDismiss: () -> Unit) {
    val licenses = group.licenses.filter { it.text != null }
    AppDialog(
        title = licenses.singleOrNull()?.name ?: group.name,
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
