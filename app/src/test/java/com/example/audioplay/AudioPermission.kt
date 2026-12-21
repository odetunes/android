package com.example.audioplay

import android.Manifest
import android.os.Build

/** Android's permission to read the music library, as the app asks for it (see PermissionPrompt). */
val AUDIO_PERMISSION: String =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
