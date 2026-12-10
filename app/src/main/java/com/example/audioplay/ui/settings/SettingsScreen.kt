package com.example.audioplay.ui.settings

import com.example.audioplay.data.ArtworkColors
import com.example.audioplay.data.BITRATE_AVAILABLE
import com.example.audioplay.data.MiniPlayerStyle
import com.example.audioplay.ui.common.ChoiceDialog
import com.example.audioplay.ui.common.LocalHidingLock
import android.net.Uri
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.example.audioplay.ui.navigation.Tab
import com.example.audioplay.data.LockScreenButtons
import com.example.audioplay.data.SeekStep
import com.example.audioplay.data.VolumeLevelling
import com.example.audioplay.data.Crossfade
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.example.audioplay.ui.common.ScrollingContent
import androidx.compose.ui.res.painterResource
import com.example.audioplay.R
import com.example.audioplay.ui.common.DetailTopBar
import com.example.audioplay.ui.theme.ThemePreference

/** App settings: the theme, the start screen, the mini player, what the library includes, lyrics folders, and backup. */
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    startScreen: Tab?,
    onStartScreen: (Tab?) -> Unit,
    /** The bottom bar's pages: the start screen is one of them. */
    barTabs: List<Tab>,
    onNavigation: () -> Unit,
    miniPlayerStyle: MiniPlayerStyle,
    onMiniPlayerStyle: (MiniPlayerStyle) -> Unit,
    lockScreenButtons: LockScreenButtons,
    onLockScreenButtons: (LockScreenButtons) -> Unit,
    barsBlur: Boolean,
    artworkColors: ArtworkColors,
    blurAvailable: Boolean,
    onBarsBlur: (Boolean) -> Unit,
    onArtworkColors: (ArtworkColors) -> Unit,
    showBitrate: Boolean,
    onShowBitrate: (Boolean) -> Unit,
    skipSilence: Boolean,
    onSkipSilence: (Boolean) -> Unit,
    volumeLevelling: VolumeLevelling,
    onVolumeLevelling: (VolumeLevelling) -> Unit,
    crossfade: Crossfade,
    onCrossfade: (Crossfade) -> Unit,
    seekStep: SeekStep,
    onSeekStep: (SeekStep) -> Unit,
    onIncludeExclude: () -> Unit,
    lockHiding: Boolean,
    onLockHiding: (Boolean) -> Unit,
    includeExcludeSummary: String,
    onBackup: () -> Unit,
    onRestore: () -> Unit,
    lyricsFolders: List<Uri>?,
    onAddLyricsFolder: (Uri) -> Boolean,
    onRemoveLyricsFolder: (Uri) -> Unit,
) {
    val activity = LocalActivity.current
    var themeOpen by rememberSaveable { mutableStateOf(false) }
    var miniStyleOpen by rememberSaveable { mutableStateOf(false) }
    var artworkColorsOpen by rememberSaveable { mutableStateOf(false) }
    var startOpen by rememberSaveable { mutableStateOf(false) }
    var lockOpen by rememberSaveable { mutableStateOf(false) }
    var levellingOpen by rememberSaveable { mutableStateOf(false) }
    var crossfadeOpen by rememberSaveable { mutableStateOf(false) }
    var seekStepOpen by rememberSaveable { mutableStateOf(false) }
    var lyricsOpen by rememberSaveable { mutableStateOf(false) }

    Scaffold(topBar = { DetailTopBar("Settings", null, onBack) }) { padding ->
        ScrollingContent(padding) {
            ListItem(
                onClick = { themeOpen = true },
                leadingContent = { Icon(painterResource(R.drawable.ic_brightness_6), contentDescription = null) },
                supportingContent = { activity?.let { Text(ThemePreference.get(it).label) } },
            ) { Text("Theme") }
            ListItem(
                onClick = { startOpen = true },
                leadingContent = { Icon(painterResource(R.drawable.ic_home), contentDescription = null) },
                // A start page since taken out of the bar: the app opens on the bar's first.
                supportingContent = { Text(startScreenLabel(startScreen?.let { if (it in barTabs) it else barTabs.first() })) },
            ) { Text("Start screen") }
            ListItem(
                onClick = onNavigation,
                leadingContent = { Icon(painterResource(R.drawable.ic_bottom_bar), contentDescription = null) },
                supportingContent = { Text("Choose and order the bottom bar, and the header button") },
            ) { Text("Navigation") }
            ListItem(
                onClick = { miniStyleOpen = true },
                leadingContent = { Icon(painterResource(R.drawable.ic_play), contentDescription = null) },
                supportingContent = { Text(miniPlayerStyle.label) },
            ) { Text("Mini player style") }
            // Where Android doesn't allow blurs now, it's off and says why.
            SwitchRow(
                title = "Blur behind bars",
                summary = if (blurAvailable) "Soften the page behind the top bar, bottom bar and mini player" else "Not available now (Android 12+, off in battery saver)",
                icon = R.drawable.ic_blur_on,
                checked = barsBlur && blurAvailable,
                enabled = blurAvailable,
                onCheckedChange = onBarsBlur,
            )
            ListItem(
                onClick = { artworkColorsOpen = true },
                leadingContent = { Icon(painterResource(R.drawable.ic_palette), contentDescription = null) },
                supportingContent = { Text(artworkColors.label) },
            ) { Text("Colours from artwork") }
            // Only where Android has songs' bitrate: elsewhere there's nothing to show.
            if (BITRATE_AVAILABLE) {
                SwitchRow(
                    title = "Bitrate in song lists",
                    summary = "Each song's kbps under its length",
                    icon = R.drawable.ic_high_quality,
                    checked = showBitrate,
                    onCheckedChange = onShowBitrate,
                )
            }
            ListItem(
                onClick = { lockOpen = true },
                leadingContent = { Icon(painterResource(R.drawable.ic_lock), contentDescription = null) },
                supportingContent = { Text(lockScreenButtons.label) },
            ) { Text("Lock screen buttons") }
            SwitchRow(
                title = "Skip silence",
                summary = "Skip quiet stretches, like long gaps between tracks",
                icon = R.drawable.ic_fast_forward,
                checked = skipSilence,
                onCheckedChange = onSkipSilence,
            )
            ListItem(
                onClick = { levellingOpen = true },
                leadingContent = { Icon(painterResource(R.drawable.ic_volume_up), contentDescription = null) },
                supportingContent = { Text(volumeLevelling.label + " · uses the songs' ReplayGain tags") },
            ) { Text("Volume levelling") }
            ListItem(
                onClick = { crossfadeOpen = true },
                leadingContent = { Icon(painterResource(R.drawable.ic_crossfade), contentDescription = null) },
                supportingContent = { Text(crossfade.label + " · each song fades into the next as it ends") },
            ) { Text("Crossfade") }
            ListItem(
                onClick = { seekStepOpen = true },
                leadingContent = { Icon(painterResource(R.drawable.ic_seek_back), contentDescription = null) },
                supportingContent = { Text(seekStep.label + " · how far back and forward jump") },
            ) { Text("Seek step") }
            ListItem(
                onClick = onIncludeExclude,
                leadingContent = { Icon(painterResource(R.drawable.ic_folder), contentDescription = null) },
                supportingContent = { Text(includeExcludeSummary) },
            ) { Text("Include & exclude") }
            // Changed only with the phone's screen lock, so it can't be switched off without it.
            val hidingLock = LocalHidingLock.current
            SwitchRow(
                title = "Lock hidden songs",
                summary = if (hidingLock.available) {
                    "Ask for your screen lock to see or change what's excluded, back up or restore"
                } else {
                    "Needs a screen lock on this phone"
                },
                icon = R.drawable.ic_lock_password,
                checked = lockHiding && hidingLock.available,
                enabled = hidingLock.available,
                onCheckedChange = { on -> hidingLock.confirm { onLockHiding(on) } },
            )
            // null: Android before 10, where .lrc files need no folders picked.
            if (lyricsFolders != null) {
                ListItem(
                    onClick = { lyricsOpen = true },
                    leadingContent = { Icon(painterResource(R.drawable.ic_lyrics), contentDescription = null) },
                    supportingContent = {
                        Text(
                            if (lyricsFolders.isEmpty()) "Pick the folders your .lrc files are in"
                            else lyricsFolders.joinToString(", ", transform = ::folderLabel),
                        )
                    },
                ) { Text("Lyrics folders") }
            }
            ListItem(
                onClick = onBackup,
                leadingContent = { Icon(painterResource(R.drawable.ic_file_upload), contentDescription = null) },
                supportingContent = { Text("Save playlists, favourites, history and settings to a file") },
            ) { Text("Back up") }
            ListItem(
                onClick = onRestore,
                leadingContent = { Icon(painterResource(R.drawable.ic_file_download), contentDescription = null) },
                supportingContent = { Text("Add a backup's playlists, favourites and history, and use its settings") },
            ) { Text("Restore") }
        }
    }

    if (themeOpen) ThemeDialog(onDismiss = { themeOpen = false })
    if (lyricsOpen && lyricsFolders != null) {
        LyricsFoldersDialog(lyricsFolders, onAddLyricsFolder, onRemoveLyricsFolder, onDismiss = { lyricsOpen = false })
    }
    if (startOpen) {
        ChoiceDialog(
            title = "Start screen",
            options = barTabs + listOf(null),
            selected = startScreen?.let { if (it in barTabs) it else barTabs.first() },
            label = ::startScreenLabel,
            onSelect = onStartScreen,
            onDismiss = { startOpen = false },
        )
    }
    if (lockOpen) {
        ChoiceDialog(
            title = "Lock screen buttons",
            options = LockScreenButtons.entries,
            selected = lockScreenButtons,
            label = { it.label },
            onSelect = onLockScreenButtons,
            onDismiss = { lockOpen = false },
        )
    }
    if (levellingOpen) {
        ChoiceDialog(
            title = "Volume levelling",
            options = VolumeLevelling.entries,
            selected = volumeLevelling,
            label = { it.label },
            onSelect = onVolumeLevelling,
            onDismiss = { levellingOpen = false },
        )
    }
    if (crossfadeOpen) {
        ChoiceDialog(
            title = "Crossfade",
            options = Crossfade.entries,
            selected = crossfade,
            label = { it.label },
            onSelect = onCrossfade,
            onDismiss = { crossfadeOpen = false },
        )
    }
    if (seekStepOpen) {
        ChoiceDialog(
            title = "Seek step",
            options = SeekStep.entries,
            selected = seekStep,
            label = { it.label },
            onSelect = onSeekStep,
            onDismiss = { seekStepOpen = false },
        )
    }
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
    if (artworkColorsOpen) {
        ChoiceDialog(
            title = "Colours from artwork",
            options = ArtworkColors.entries,
            selected = artworkColors,
            label = {
                when (it) {
                    ArtworkColors.OFF -> "Off (your theme's colours)"
                    ArtworkColors.PLAYER -> "Player only (mini and full player)"
                    ArtworkColors.APP -> "Whole app (every screen)"
                }
            },
            onSelect = onArtworkColors,
            onDismiss = { artworkColorsOpen = false },
        )
    }
}

/** A tab's name, or "Last used" for null. */
private fun startScreenLabel(tab: Tab?): String = tab?.label ?: "Last used"
