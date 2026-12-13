package com.example.audioplay.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import com.example.audioplay.R
import com.example.audioplay.data.ArtworkColors
import com.example.audioplay.data.Crossfade
import com.example.audioplay.data.LockScreenButtons
import com.example.audioplay.data.MiniPlayerStyle
import com.example.audioplay.data.SeekStep
import com.example.audioplay.data.SongPrivacy
import com.example.audioplay.data.SortField
import com.example.audioplay.data.VolumeLevelling

// How each choice reads, in the app's language. The choices keep only a
// string id (they're stored and backed up by name); the text is looked up
// where it's shown.

val SortField.label: String @Composable get() = stringResource(labelRes)
val MiniPlayerStyle.label: String @Composable get() = stringResource(labelRes)
val ArtworkColors.label: String @Composable get() = stringResource(labelRes)
val LockScreenButtons.label: String @Composable get() = stringResource(labelRes)
val VolumeLevelling.label: String @Composable get() = stringResource(labelRes)
val SongPrivacy.label: String @Composable get() = stringResource(labelRes)

val Crossfade.label: String
    @Composable get() = if (this == Crossfade.OFF) stringResource(R.string.off) else LocalResources.current.secondCount(seconds)

val SeekStep.label: String @Composable get() = LocalResources.current.secondCount(seconds)
