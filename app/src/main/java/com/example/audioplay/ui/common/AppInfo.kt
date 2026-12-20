package com.example.audioplay.ui.common

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings

/** Opens Android's page about this app: its permissions, battery use and the rest. */
fun openAppInfo(context: Context) {
    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
}
