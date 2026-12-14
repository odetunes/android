package com.example.audioplay.ui.common

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Every bottom sheet in the app: Material's [ModalBottomSheet], with a height
 * that never changes while it moves.
 *
 * By default a sheet makes room for the status bar inside itself, by as much
 * as it overlaps the bar: a sheet about as tall as the screen grows that
 * padding pixel by pixel while it is dragged or flung to the top. Its anchors
 * then change while the drag holds the lock, and Compose foundation (1.13.1)
 * keeps a stale drag target that nothing clears: the sheet believes it is
 * still animating, starts a drag on every press, and none of its rows can be
 * tapped until it is closed. Reserving the status bar outside the sheet keeps
 * its height fixed, so its anchors only change when its content does: a tall
 * sheet stops below the status bar instead of sliding under it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppBottomSheet(
    onDismissRequest: () -> Unit,
    sheetState: SheetState = rememberModalBottomSheetState(),
    content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)),
        sheetState = sheetState,
        content = content,
    )
}
