package com.example.audioplay.ui.settings

import android.net.Uri
import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.example.audioplay.R
import com.example.audioplay.data.ArtworkColors
import com.example.audioplay.data.BITRATE_AVAILABLE
import com.example.audioplay.data.Crossfade
import com.example.audioplay.data.LockScreenButtons
import com.example.audioplay.data.MiniPlayerStyle
import com.example.audioplay.data.SeekStep
import com.example.audioplay.data.SongPrivacy
import com.example.audioplay.data.VolumeLevelling
import com.example.audioplay.ui.common.BarScaffold
import com.example.audioplay.ui.common.CenteredListItem
import com.example.audioplay.ui.common.ChoiceDialog
import com.example.audioplay.ui.common.DetailTopBar
import com.example.audioplay.ui.common.LocalHidingLock
import com.example.audioplay.ui.common.OpensPageIcon
import com.example.audioplay.ui.common.ScrollingContent
import com.example.audioplay.ui.common.label
import com.example.audioplay.ui.navigation.Tab
import com.example.audioplay.ui.navigation.label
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
    songPrivacy: SongPrivacy,
    onSongPrivacy: (SongPrivacy) -> Unit,
    barsBlur: Boolean,
    artworkColors: ArtworkColors,
    blurAvailable: Boolean,
    onBarsBlur: (Boolean) -> Unit,
    onArtworkColors: (ArtworkColors) -> Unit,
    showBitrate: Boolean,
    onShowBitrate: (Boolean) -> Unit,
    hiResOutput: Boolean,
    onHiResOutput: (Boolean) -> Unit,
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
    var languageOpen by rememberSaveable { mutableStateOf(false) }
    var miniStyleOpen by rememberSaveable { mutableStateOf(false) }
    var artworkColorsOpen by rememberSaveable { mutableStateOf(false) }
    var startOpen by rememberSaveable { mutableStateOf(false) }
    var lockOpen by rememberSaveable { mutableStateOf(false) }
    var privacyOpen by rememberSaveable { mutableStateOf(false) }
    var levellingOpen by rememberSaveable { mutableStateOf(false) }
    var crossfadeOpen by rememberSaveable { mutableStateOf(false) }
    var seekStepOpen by rememberSaveable { mutableStateOf(false) }
    var lyricsOpen by rememberSaveable { mutableStateOf(false) }

    BarScaffold(topBar = { DetailTopBar(stringResource(R.string.settings_title), null, onBack, look = it) }) {
        ScrollingContent {
            CenteredListItem(
                onClick = { themeOpen = true },
                leadingContent = { Icon(painterResource(R.drawable.ic_brightness_6), contentDescription = null) },
                supportingContent = { activity?.let { Text(ThemePreference.get(it).label) } },
            ) { Text(stringResource(R.string.settings_theme_title)) }
            // Android 13+ only: earlier versions have no per-app language (the app follows the phone's).
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val context = LocalContext.current
                CenteredListItem(
                    onClick = { languageOpen = true },
                    leadingContent = { Icon(painterResource(R.drawable.ic_language), contentDescription = null) },
                    supportingContent = {
                        Text(AppLanguage.get(context)?.let(AppLanguage::nativeName) ?: stringResource(R.string.settings_language_system))
                    },
                ) { Text(stringResource(R.string.settings_language_title)) }
            }
            CenteredListItem(
                onClick = { startOpen = true },
                leadingContent = { Icon(painterResource(R.drawable.ic_home), contentDescription = null) },
                // A start page since taken out of the bar: the app opens on the bar's first.
                supportingContent = { Text(startScreenLabel(startScreen?.let { if (it in barTabs) it else barTabs.first() })) },
            ) { Text(stringResource(R.string.settings_start_screen_title)) }
            CenteredListItem(
                onClick = onNavigation,
                leadingContent = { Icon(painterResource(R.drawable.ic_bottom_bar), contentDescription = null) },
                supportingContent = { Text(stringResource(R.string.settings_navigation_summary)) },
                trailingContent = { OpensPageIcon() },
            ) { Text(stringResource(R.string.settings_navigation_title)) }
            CenteredListItem(
                onClick = { miniStyleOpen = true },
                leadingContent = { Icon(painterResource(R.drawable.ic_play), contentDescription = null) },
                supportingContent = { Text(miniPlayerStyle.label) },
            ) { Text(stringResource(R.string.settings_mini_player_title)) }
            // Where Android doesn't allow blurs now, it's off and says why.
            SwitchRow(
                title = stringResource(R.string.settings_blur_title),
                summary = if (blurAvailable) stringResource(R.string.settings_blur_summary) else stringResource(R.string.settings_blur_unavailable),
                icon = R.drawable.ic_blur_on,
                checked = barsBlur && blurAvailable,
                enabled = blurAvailable,
                onCheckedChange = onBarsBlur,
            )
            CenteredListItem(
                onClick = { artworkColorsOpen = true },
                leadingContent = { Icon(painterResource(R.drawable.ic_palette), contentDescription = null) },
                supportingContent = { Text(artworkColors.label) },
            ) { Text(stringResource(R.string.settings_artwork_colors_title)) }
            // Only where Android has songs' bitrate: elsewhere there's nothing to show.
            if (BITRATE_AVAILABLE) {
                SwitchRow(
                    title = stringResource(R.string.settings_bitrate_title),
                    summary = stringResource(R.string.settings_bitrate_summary),
                    icon = R.drawable.ic_high_quality,
                    checked = showBitrate,
                    onCheckedChange = onShowBitrate,
                )
            }
            CenteredListItem(
                onClick = { lockOpen = true },
                leadingContent = { Icon(painterResource(R.drawable.ic_lock), contentDescription = null) },
                supportingContent = { Text(lockScreenButtons.label) },
            ) { Text(stringResource(R.string.settings_lock_screen_buttons_title)) }
            CenteredListItem(
                onClick = { privacyOpen = true },
                leadingContent = {
                    val icon = if (songPrivacy == SongPrivacy.SHOW) R.drawable.ic_visibility else R.drawable.ic_visibility_off
                    Icon(painterResource(icon), contentDescription = null)
                },
                supportingContent = { Text(songPrivacy.label) },
            ) { Text(stringResource(R.string.settings_song_privacy_title)) }
            SwitchRow(
                title = stringResource(R.string.settings_hi_res_title),
                summary = stringResource(R.string.settings_hi_res_summary),
                icon = R.drawable.ic_audio_waveform,
                checked = hiResOutput,
                onCheckedChange = onHiResOutput,
            )
            // Hi-res output plays songs with no processing: these are off then, and say why.
            SwitchRow(
                title = stringResource(R.string.settings_skip_silence_title),
                summary = stringResource(if (hiResOutput) R.string.settings_off_for_hi_res else R.string.settings_skip_silence_summary),
                icon = R.drawable.ic_fast_forward,
                checked = skipSilence && !hiResOutput,
                enabled = !hiResOutput,
                onCheckedChange = onSkipSilence,
            )
            CenteredListItem(
                onClick = { levellingOpen = true },
                enabled = !hiResOutput,
                leadingContent = { Icon(painterResource(R.drawable.ic_volume_up), contentDescription = null) },
                supportingContent = {
                    Text(
                        if (hiResOutput) {
                            stringResource(R.string.settings_off_for_hi_res)
                        } else {
                            stringResource(R.string.settings_levelling_summary, volumeLevelling.label)
                        },
                    )
                },
            ) { Text(stringResource(R.string.settings_levelling_title)) }
            CenteredListItem(
                onClick = { crossfadeOpen = true },
                leadingContent = { Icon(painterResource(R.drawable.ic_crossfade), contentDescription = null) },
                supportingContent = { Text(stringResource(R.string.settings_crossfade_summary, crossfade.label)) },
            ) { Text(stringResource(R.string.settings_crossfade_title)) }
            CenteredListItem(
                onClick = { seekStepOpen = true },
                leadingContent = { Icon(painterResource(R.drawable.ic_seek_back), contentDescription = null) },
                supportingContent = { Text(stringResource(R.string.settings_seek_step_summary, seekStep.label)) },
            ) { Text(stringResource(R.string.settings_seek_step_title)) }
            CenteredListItem(
                onClick = onIncludeExclude,
                leadingContent = { Icon(painterResource(R.drawable.ic_folder), contentDescription = null) },
                supportingContent = { Text(includeExcludeSummary) },
                trailingContent = { OpensPageIcon() },
            ) { Text(stringResource(R.string.settings_include_exclude_title)) }
            // Changed only with the phone's screen lock, so it can't be switched off without it.
            val hidingLock = LocalHidingLock.current
            SwitchRow(
                title = stringResource(R.string.settings_lock_hidden_title),
                summary = if (hidingLock.available) {
                    stringResource(R.string.settings_lock_hidden_summary)
                } else {
                    stringResource(R.string.settings_lock_hidden_unavailable)
                },
                icon = R.drawable.ic_lock_password,
                checked = lockHiding && hidingLock.available,
                enabled = hidingLock.available,
                onCheckedChange = { on -> hidingLock.confirm { onLockHiding(on) } },
            )
            // null: Android before 10, where .lrc files need no folders picked.
            if (lyricsFolders != null) {
                val res = LocalResources.current
                CenteredListItem(
                    onClick = { lyricsOpen = true },
                    leadingContent = { Icon(painterResource(R.drawable.ic_lyrics), contentDescription = null) },
                    supportingContent = {
                        Text(
                            if (lyricsFolders.isEmpty()) stringResource(R.string.settings_lyrics_folders_summary)
                            else lyricsFolders.joinToString(", ") { folderLabel(it, res) },
                        )
                    },
                ) { Text(stringResource(R.string.settings_lyrics_folders_title)) }
            }
            CenteredListItem(
                onClick = onBackup,
                leadingContent = { Icon(painterResource(R.drawable.ic_file_upload), contentDescription = null) },
                supportingContent = { Text(stringResource(R.string.settings_backup_summary)) },
            ) { Text(stringResource(R.string.settings_backup_title)) }
            CenteredListItem(
                onClick = onRestore,
                leadingContent = { Icon(painterResource(R.drawable.ic_file_download), contentDescription = null) },
                supportingContent = { Text(stringResource(R.string.settings_restore_summary)) },
            ) { Text(stringResource(R.string.settings_restore_title)) }
        }
    }

    if (languageOpen && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) LanguageDialog(onDismiss = { languageOpen = false })
    if (themeOpen) ThemeDialog(onDismiss = { themeOpen = false })
    if (lyricsOpen && lyricsFolders != null) {
        LyricsFoldersDialog(lyricsFolders, onAddLyricsFolder, onRemoveLyricsFolder, onDismiss = { lyricsOpen = false })
    }
    if (startOpen) {
        ChoiceDialog(
            title = stringResource(R.string.settings_start_screen_title),
            options = barTabs + listOf(null),
            selected = startScreen?.let { if (it in barTabs) it else barTabs.first() },
            label = { startScreenLabel(it) },
            onSelect = onStartScreen,
            onDismiss = { startOpen = false },
        )
    }
    if (lockOpen) {
        ChoiceDialog(
            title = stringResource(R.string.settings_lock_screen_buttons_title),
            options = LockScreenButtons.entries,
            selected = lockScreenButtons,
            label = { it.label },
            onSelect = onLockScreenButtons,
            onDismiss = { lockOpen = false },
        )
    }
    if (privacyOpen) {
        ChoiceDialog(
            title = stringResource(R.string.settings_song_privacy_title),
            options = SongPrivacy.entries,
            selected = songPrivacy,
            label = { it.label },
            onSelect = onSongPrivacy,
            onDismiss = { privacyOpen = false },
            note = stringResource(R.string.settings_song_privacy_note),
        )
    }
    if (levellingOpen) {
        ChoiceDialog(
            title = stringResource(R.string.settings_levelling_title),
            options = VolumeLevelling.entries,
            selected = volumeLevelling,
            label = { it.label },
            onSelect = onVolumeLevelling,
            onDismiss = { levellingOpen = false },
        )
    }
    if (crossfadeOpen) {
        ChoiceDialog(
            title = stringResource(R.string.settings_crossfade_title),
            options = Crossfade.entries,
            selected = crossfade,
            label = { it.label },
            onSelect = onCrossfade,
            onDismiss = { crossfadeOpen = false },
        )
    }
    if (seekStepOpen) {
        ChoiceDialog(
            title = stringResource(R.string.settings_seek_step_title),
            options = SeekStep.entries,
            selected = seekStep,
            label = { it.label },
            onSelect = onSeekStep,
            onDismiss = { seekStepOpen = false },
        )
    }
    if (miniStyleOpen) {
        ChoiceDialog(
            title = stringResource(R.string.settings_mini_player_title),
            options = MiniPlayerStyle.entries,
            selected = miniPlayerStyle,
            label = { if (it == MiniPlayerStyle.BAR) stringResource(R.string.settings_mini_player_bar_choice) else stringResource(R.string.settings_mini_player_card_choice) },
            onSelect = onMiniPlayerStyle,
            onDismiss = { miniStyleOpen = false },
        )
    }
    if (artworkColorsOpen) {
        ChoiceDialog(
            title = stringResource(R.string.settings_artwork_colors_title),
            options = ArtworkColors.entries,
            selected = artworkColors,
            label = {
                when (it) {
                    ArtworkColors.OFF -> stringResource(R.string.settings_artwork_colors_off_choice)
                    ArtworkColors.PLAYER -> stringResource(R.string.settings_artwork_colors_player_choice)
                    ArtworkColors.APP -> stringResource(R.string.settings_artwork_colors_app_choice)
                }
            },
            onSelect = onArtworkColors,
            onDismiss = { artworkColorsOpen = false },
        )
    }
}

/** A tab's name, or "Last used" for null. */
@Composable
private fun startScreenLabel(tab: Tab?): String = tab?.label ?: stringResource(R.string.settings_start_last_used)
