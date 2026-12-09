package com.example.audioplay.ui.settings

import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import com.example.audioplay.data.Backup
import com.example.audioplay.data.BackupUi
import com.example.audioplay.data.RestoreResult
import com.example.audioplay.data.TextFiles
import com.example.audioplay.ui.library.LibraryViewModel
import com.example.audioplay.ui.navigation.NavLayout
import com.example.audioplay.ui.navigation.NavLayoutStore
import com.example.audioplay.ui.navigation.StartScreen
import com.example.audioplay.ui.navigation.Tab
import com.example.audioplay.ui.theme.ThemeMode
import com.example.audioplay.ui.theme.ThemePreference
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Backing up to a file and restoring from one, through Android's file screens. */
@Stable
class BackupFiles internal constructor(val backup: () -> Unit, val restore: () -> Unit)

/**
 * Backup and restore. Android's own screens pick where to save and what to
 * open, so no storage permission is needed. [onStartScreen] is told the
 * restored start screen (null = last used), [onNavLayout] the restored
 * bottom bar and header button; [tell] reports how it went.
 */
@Composable
fun rememberBackupFiles(
    viewModel: LibraryViewModel,
    onStartScreen: (Tab?) -> Unit,
    onNavLayout: (NavLayout) -> Unit,
    tell: (String) -> Unit,
): BackupFiles {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val scope = rememberCoroutineScope()
    val currentTell by rememberUpdatedState(tell)
    val currentOnStartScreen by rememberUpdatedState(onStartScreen)
    val currentOnNavLayout by rememberUpdatedState(onNavLayout)

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(JSON_TYPE)) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult // cancelled
        scope.launch {
            val saved = try {
                val ui = BackupUi(
                    theme = ThemePreference.get(context).name,
                    startScreen = StartScreen.get(context)?.name ?: BackupUi.LAST_USED,
                    navLayout = NavLayoutStore.get(context).encode(),
                )
                val text = viewModel.backup(ui)
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) } != null
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
            currentTell(if (saved) "Backup saved." else "Couldn't save the backup.")
        }
    }

    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult // cancelled
        scope.launch {
            // Each way it can fail says what went wrong: the file couldn't be
            // read, isn't a backup, or the restore itself failed.
            val text = try {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { TextFiles.read(it, Backup.MAX_FILE_BYTES) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                currentTell("Couldn't read this file.")
                return@launch
            }
            val result = try {
                text?.let { viewModel.restore(it) } ?: RestoreResult.NotABackup
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                currentTell("Couldn't restore the backup.")
                return@launch
            }
            when (result) {
                RestoreResult.NotABackup -> currentTell("This file isn't an Ode Tunes backup.")
                RestoreResult.TooNew -> currentTell("This backup is from a newer Ode Tunes. Update the app to restore it.")
                is RestoreResult.Done -> {
                    currentTell(restoredMessage(result.missingSongs))
                    // The start screen and theme live outside the database.
                    result.ui.startScreen?.let { saved ->
                        val tab = Tab.entries.firstOrNull { it.name == saved }
                        if (tab != null || saved == BackupUi.LAST_USED) {
                            StartScreen.set(context, tab)
                            currentOnStartScreen(tab)
                        }
                    }
                    result.ui.navLayout?.let { saved ->
                        val layout = NavLayout.decode(saved)
                        NavLayoutStore.set(context, layout)
                        currentOnNavLayout(layout)
                    }
                    // Last: a new theme may recreate the screen.
                    val theme = ThemeMode.entries.firstOrNull { it.name == result.ui.theme }
                    if (theme != null && activity != null) ThemePreference.set(activity, theme)
                }
            }
        }
    }

    return remember(save, open) {
        BackupFiles(
            backup = { save.launch("Ode Tunes backup ${SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date())}.json") },
            restore = { open.launch(OPEN_TYPES) },
        )
    }
}

internal fun restoredMessage(missingSongs: Int): String = when (missingSongs) {
    0 -> "Backup restored."
    1 -> "Backup restored. 1 of its songs isn't on this phone."
    else -> "Backup restored. $missingSongs of its songs aren't on this phone."
}

private const val JSON_TYPE = "application/json"

/** What the open screen offers: JSON, and plain text and unknown files, as some file managers label it. */
private val OPEN_TYPES = arrayOf(JSON_TYPE, "text/plain", "application/octet-stream")
