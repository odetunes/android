package com.example.audioplay

import android.util.Log
import kotlinx.coroutines.CoroutineExceptionHandler

/**
 * For a scope of background work (saving, reading the library, following
 * settings): a failure is logged rather than crashing the app. The work
 * that failed leaves things as they were.
 */
fun logBackgroundFailures(tag: String) = CoroutineExceptionHandler { _, error ->
    Log.e(tag, "Background work failed", error)
}
