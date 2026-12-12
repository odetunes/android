package com.example.audioplay.ui.about

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.audioplay.R
import com.example.audioplay.ui.common.BarScaffold
import com.example.audioplay.ui.common.DetailTopBar
import com.example.audioplay.ui.common.ScrollingContent
import com.example.audioplay.ui.common.SectionHeading
import com.example.audioplay.ui.common.SectionHeadingDefaults

/** Ways to help the app: donating, or for free (a star, a rating). */
@Composable
fun SupportScreen(onBack: () -> Unit) {
    BarScaffold(topBar = { DetailTopBar(stringResource(R.string.support_title), null, onBack, look = it) }) {
        ScrollingContent {
            Text(
                stringResource(R.string.support_intro, stringResource(R.string.app_name)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )

            SectionHeading(stringResource(R.string.support_donate), Modifier.padding(SectionHeadingDefaults.PagePadding))
            LinkRow("Buy Me a Coffee", R.drawable.ic_brand_buy_me_a_coffee, ProjectLinks.BUY_ME_A_COFFEE, stringResource(R.string.support_one_time_or_monthly))
            LinkRow("Patreon", R.drawable.ic_brand_patreon, ProjectLinks.PATREON, stringResource(R.string.support_monthly))
            LinkRow("Liberapay", R.drawable.ic_brand_liberapay, ProjectLinks.LIBERAPAY, stringResource(R.string.support_weekly_to_yearly))
            // Off until each has an account: set its ProjectLinks value and bring its row back.
            // LinkRow("Ko-fi", R.drawable.ic_brand_kofi, ProjectLinks.KO_FI, stringResource(R.string.support_one_time_or_monthly))
            // LinkRow("PayPal", R.drawable.ic_brand_paypal, ProjectLinks.PAYPAL, stringResource(R.string.support_any_amount))
            // LinkRow("GitHub Sponsors", R.drawable.ic_brand_github_sponsors, ProjectLinks.GITHUB_SPONSORS, stringResource(R.string.support_one_time_or_monthly))

            SectionHeading(stringResource(R.string.support_free_ways), Modifier.padding(SectionHeadingDefaults.PagePadding))
            LinkRow(stringResource(R.string.support_star_on_github), R.drawable.ic_star, ProjectLinks.GITHUB_REPO)
            // Off until the app is on Google Play: set ProjectLinks.PLAY_STORE and bring this row back.
            // LinkRow(stringResource(R.string.support_rate_on_google_play), R.drawable.ic_star, ProjectLinks.PLAY_STORE)
        }
    }
}
