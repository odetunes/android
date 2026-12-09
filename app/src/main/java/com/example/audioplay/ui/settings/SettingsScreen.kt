package com.example.audioplay.ui.settings

import com.example.audioplay.data.MiniPlayerStyle
import com.example.audioplay.ui.common.ChoiceDialog
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import com.example.audioplay.R
import com.example.audioplay.ui.common.DetailTopBar
import com.example.audioplay.ui.theme.ThemePreference

/** App settings: the theme, the mini player's look, and what the library includes. */
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    miniPlayerStyle: MiniPlayerStyle,
    onMiniPlayerStyle: (MiniPlayerStyle) -> Unit,
    onIncludeExclude: () -> Unit,
    includeExcludeSummary: String,
) {
    val activity = LocalActivity.current
    var themeOpen by rememberSaveable { mutableStateOf(false) }
    var miniStyleOpen by rememberSaveable { mutableStateOf(false) }

    Scaffold(topBar = { DetailTopBar("Settings", null, onBack) }) { padding ->
        Column(Modifier.padding(padding)) {
            ListItem(
                onClick = { themeOpen = true },
                leadingContent = { Icon(painterResource(R.drawable.ic_brightness_6), contentDescription = null) },
                supportingContent = { activity?.let { Text(ThemePreference.get(it).label) } },
            ) { Text("Theme") }
            ListItem(
                onClick = { miniStyleOpen = true },
                leadingContent = { Icon(painterResource(R.drawable.ic_play), contentDescription = null) },
                supportingContent = { Text(miniPlayerStyle.label) },
            ) { Text("Mini player style") }
            ListItem(
                onClick = onIncludeExclude,
                leadingContent = { Icon(painterResource(R.drawable.ic_folder), contentDescription = null) },
                supportingContent = { Text(includeExcludeSummary) },
            ) { Text("Include & exclude") }
        }
    }

    if (themeOpen) ThemeDialog(onDismiss = { themeOpen = false })
    if (miniStyleOpen) {
        ChoiceDialog(
            title = "Mini player style",
            options = MiniPlayerStyle.entries,
            selected = miniPlayerStyle,
            label = { if (it == MiniPlayerStyle.BAR) "Bar (along the bottom)" else "Card (in a corner, drag to move)" },
            onSelect = onMiniPlayerStyle,
            onDismiss = { miniStyleOpen = false },
        )
    }
}
