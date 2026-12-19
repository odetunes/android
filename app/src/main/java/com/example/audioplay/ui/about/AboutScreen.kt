package com.example.audioplay.ui.about

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.audioplay.R
import com.example.audioplay.ui.common.BarScaffold
import com.example.audioplay.ui.common.CenteredListItem
import com.example.audioplay.ui.common.DetailTopBar
import com.example.audioplay.ui.common.OpensPageIcon
import com.example.audioplay.ui.common.ScrollingContent
import com.example.audioplay.ui.common.SectionHeading
import com.example.audioplay.ui.common.SectionHeadingDefaults

/** The app (logo, name, what it is, version), its user guide, open source licenses, privacy policy, acknowledgements, and who makes it. */
@Composable
fun AboutScreen(onBack: () -> Unit, onLicenses: () -> Unit) {
    val context = LocalContext.current
    val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName }

    BarScaffold(topBar = { DetailTopBar(stringResource(R.string.about_title), null, onBack, look = it) }) {
        ScrollingContent {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 16.dp),
            ) {
                Icon(
                    painterResource(R.drawable.ic_logo),
                    contentDescription = null, // the name under it says it
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(72.dp),
                )
                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(R.string.about_description),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                version?.let {
                    Spacer(Modifier.height(4.dp))
                    Text(stringResource(R.string.about_version, it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            LinkRow(stringResource(R.string.about_user_guide), R.drawable.ic_guide, ProjectLinks.USER_GUIDE)
            CenteredListItem(
                onClick = onLicenses,
                leadingContent = { Icon(painterResource(R.drawable.ic_license), contentDescription = null) },
                supportingContent = { Text(stringResource(R.string.about_licenses_summary)) },
                trailingContent = { OpensPageIcon() },
            ) { Text(stringResource(R.string.about_licenses)) }
            LinkRow(stringResource(R.string.about_privacy_policy), R.drawable.ic_privacy, ProjectLinks.PRIVACY_POLICY)
            LinkRow(stringResource(R.string.about_acknowledgements), R.drawable.ic_favorite_border, ProjectLinks.ACKNOWLEDGEMENTS)

            SectionHeading(stringResource(R.string.about_developer), Modifier.padding(SectionHeadingDefaults.PagePadding))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                // A placeholder until there's a photo.
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(56.dp)
                        .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
                ) {
                    Icon(
                        painterResource(R.drawable.ic_person),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(32.dp),
                    )
                }
                Spacer(Modifier.width(16.dp))
                Text(stringResource(R.string.about_developer_name), style = MaterialTheme.typography.titleMedium)
            }
            LinkRow("GitHub", R.drawable.ic_code, ProjectLinks.DEVELOPER_GITHUB)
        }
    }
}
