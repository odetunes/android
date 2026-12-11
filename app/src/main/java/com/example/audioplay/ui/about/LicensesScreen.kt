package com.example.audioplay.ui.about

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.example.audioplay.R
import com.example.audioplay.ui.common.DetailTopBar
import com.example.audioplay.ui.common.plusPageCover
import com.mikepenz.aboutlibraries.entity.Library
import com.mikepenz.aboutlibraries.ui.compose.android.produceLibraries
import com.mikepenz.aboutlibraries.ui.compose.m3.LibrariesContainer
import com.mikepenz.aboutlibraries.ui.compose.style.LibraryActionBadges
import com.mikepenz.aboutlibraries.ui.compose.variant.LibraryActionKind

/**
 * About → Open source licenses: every library the app ships with, its
 * licence and links, from res/raw/aboutlibraries.json (written at build time
 * by the AboutLibraries plugin; see aboutLibraries in app/build.gradle.kts).
 * Tapping a library shows its links; View license shows the licence text in
 * a dialog, from the app itself, so it works offline (the library would open
 * the licence's web address instead).
 */
// The overload that lets the screen hold the dialog takes a SheetState, an experimental Material 3 API.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LicensesScreen(onBack: () -> Unit) {
    val libraries by produceLibraries(R.raw.aboutlibraries)
    var licenseOf by remember { mutableStateOf<Library?>(null) }
    Scaffold(topBar = { DetailTopBar(stringResource(R.string.about_licenses), null, onBack) }) { padding ->
        LibrariesContainer(
            libraries = libraries,
            dialogLibrary = licenseOf,
            onDialogLibraryChange = { licenseOf = it },
            // Details open in place (the default LibraryDetailMode.Inline), never in a sheet.
            sheetLibrary = null,
            onSheetLibraryChange = {},
            modifier = Modifier.fillMaxSize(),
            contentPadding = padding.plusPageCover(),
            actionLabels = LibraryActionBadges(
                source = stringResource(R.string.licenses_source),
                website = stringResource(R.string.licenses_website),
                sponsor = stringResource(R.string.licenses_sponsor),
                viewLicense = stringResource(R.string.licenses_view_license),
            ),
            onActionClick = { library, kind ->
                (kind == LibraryActionKind.License).also { if (it) licenseOf = library }
            },
            licenseDialogConfirmText = stringResource(android.R.string.ok),
        )
    }
}
