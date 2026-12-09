package com.example.audioplay.ui.about

import com.example.audioplay.ui.common.miniPlayerSpace
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.audioplay.R
import com.example.audioplay.ui.common.DetailTopBar

/** Ways to help the app: donating, or for free (a star, a rating). */
@Composable
fun SupportScreen(onBack: () -> Unit) {
    Scaffold(topBar = { DetailTopBar("Support Us", null, onBack) }) { padding ->
        Column(
            Modifier
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(bottom = miniPlayerSpace),
        ) {
            Text(
                "Ode Tunes is free, with no ads and no tracking. If you enjoy it, you can help keep it going.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )

            SectionHeading("Donate")
            LinkRow("Buy Me a Coffee", R.drawable.ic_local_cafe, ProjectLinks.BUY_ME_A_COFFEE, "One-time, by card")
            LinkRow("Ko-fi", R.drawable.ic_local_cafe, ProjectLinks.KO_FI, "One-time or monthly")
            LinkRow("PayPal", R.drawable.ic_credit_card, ProjectLinks.PAYPAL, "Any amount")
            LinkRow("Patreon", R.drawable.ic_favorite, ProjectLinks.PATREON, "Monthly")
            LinkRow("GitHub Sponsors", R.drawable.ic_favorite, ProjectLinks.GITHUB_SPONSORS, "One-time or monthly")

            SectionHeading("Free ways to help")
            LinkRow("Star us on GitHub", R.drawable.ic_star, ProjectLinks.GITHUB_REPO)
            LinkRow("Rate on Google Play", R.drawable.ic_star, ProjectLinks.PLAY_STORE)
        }
    }
}
