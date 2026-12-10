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
import androidx.compose.ui.platform.LocalResources
import com.example.audioplay.R
import com.example.audioplay.data.Backup
import com.example.audioplay.data.BackupUi
import com.example.audioplay.data.RestoreResult
import com.example.audioplay.data.TextFiles
import com.example.audioplay.data.UiText
import com.example.audioplay.ui.common.resolve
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
    val res = LocalResources.current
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
            currentTell(res.getString(if (saved) R.string.backup_saved else R.string.backup_save_failed))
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
                currentTell(res.getString(R.string.backup_read_failed))
                return@launch
            }
            val result = try {
                text?.let { viewModel.restore(it) } ?: RestoreResult.NotABackup
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                currentTell(res.getString(R.string.backup_restore_failed))
                return@launch
            }
            when (result) {
                RestoreResult.NotABackup -> currentTell(res.getString(R.string.backup_not_a_backup, res.getString(R.string.app_name)))
                RestoreResult.TooNew -> currentTell(res.getString(R.string.backup_too_new, res.getString(R.string.app_name)))
                is RestoreResult.Done -> {
                    currentTell(restoredMessage(result.missingSongs).resolve(res))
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

internal fun restoredMessage(missingSongs: Int): UiText =
    if (missingSongs == 0) UiText.Res(R.string.backup_restored)
    else UiText.Count(R.plurals.backup_restored_missing, missingSongs)

private const val JSON_TYPE = "application/json"

/** What the open screen offers: JSON, and plain text and unknown files, as some file managers label it. */
private val OPEN_TYPES = arrayOf(JSON_TYPE, "text/plain", "application/octet-stream")
