package com.example.audioplay.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.audioplay.R
import com.example.audioplay.ui.navigation.Tab
import com.example.audioplay.ui.navigation.label

/** How much of the app stays visible beside the open sidebar (Material: 56dp). */
private val VISIBLE_APP_STRIP = 56.dp

/**
 * The sidebar: the [pages] in neither the bottom bar nor the header (see
 * NavLayout; Favorite and Queue unless changed), then Equalizer and Settings
 * (the theme is in Settings: rarely changed; not here while it's the header
 * button), then About Us, Support Us and Report Issue.
 * [onReportIssue] null = no address for it yet (see ProjectLinks): shown disabled.
 */
@Composable
fun AppDrawer(
    pages: List<Tab>,
    onPage: (Tab) -> Unit,
    onEqualizer: () -> Unit,
    /** null: Settings is the header button. */
    onSettings: (() -> Unit)?,
    onAbout: () -> Unit,
    onSupport: () -> Unit,
    onReportIssue: (() -> Unit)?,
) {
    // Material's drawer is up to 360dp wide, but never the whole screen: a
    // strip of the app stays visible beside it (tap it to close). On a
    // 360dp-wide phone the drawer would otherwise cover everything.
    val screenWidth = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    ModalDrawerSheet(Modifier.widthIn(max = screenWidth - VISIBLE_APP_STRIP)) {
        // Scrolls when the window is short (landscape, split screen).
        Column(Modifier.verticalScroll(rememberScrollState())) {
            // The app's logo and name.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 28.dp, vertical = 20.dp),
            ) {
                Icon(
                    painterResource(R.drawable.ic_logo),
                    contentDescription = null, // the name next to it says it
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(32.dp),
                )
                Spacer(Modifier.width(12.dp))
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge)
            }
            if (pages.isNotEmpty()) {
                pages.forEach { page -> DrawerItem(page.label, page.icon) { onPage(page) } }
                HorizontalDivider(Modifier.padding(horizontal = 28.dp, vertical = 8.dp))
            }
            DrawerItem(stringResource(R.string.eq_title), R.drawable.ic_equalizer, onEqualizer)
            if (onSettings != null) DrawerItem(stringResource(R.string.settings_title), R.drawable.ic_settings, onSettings)
            HorizontalDivider(Modifier.padding(horizontal = 28.dp, vertical = 8.dp))
            DrawerItem(stringResource(R.string.about_title), R.drawable.ic_info, onAbout)
            DrawerItem(stringResource(R.string.support_title), R.drawable.ic_volunteer_activism, onSupport)
            val reportIssue = stringResource(R.string.drawer_report_issue)
            if (onReportIssue != null) DrawerItem(reportIssue, R.drawable.ic_bug_report, onReportIssue)
            else DisabledDrawerItem(reportIssue, R.drawable.ic_bug_report)
        }
    }
}

@Composable
private fun DrawerItem(label: String, icon: Int, onClick: () -> Unit) {
    NavigationDrawerItem(
        label = { Text(label) },
        icon = { Icon(painterResource(icon), contentDescription = null) },
        selected = false,
        onClick = onClick,
        modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
    )
}

/** Looks like a drawer item, greyed out; screen readers announce it as disabled. */
@Composable
private fun DisabledDrawerItem(label: String, icon: Int) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(NavigationDrawerItemDefaults.ItemPadding)
            .padding(horizontal = 16.dp, vertical = 16.dp)
            .alpha(0.38f)
            .semantics(mergeDescendants = true) { disabled() },
    ) {
        Icon(painterResource(icon), contentDescription = null)
        Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 12.dp))
    }
}
