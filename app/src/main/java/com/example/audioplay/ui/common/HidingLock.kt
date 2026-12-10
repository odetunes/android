package com.example.audioplay.ui.common

import android.content.Context
import androidx.biometric.AuthenticationRequest
import androidx.biometric.AuthenticationRequest.Biometric.Fallback
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.compose.rememberAuthenticationLauncher
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.example.audioplay.R

/**
 * The lock on what's hidden (Settings → Lock hidden songs). While it's on,
 * whatever could bring hidden songs back (the Include & exclude page, a
 * restore) or show them (a backup file lists them) asks for the phone's
 * screen lock first: Android's own prompt, fingerprint, face or the phone's
 * PIN, pattern or password. One unlock lasts until the app leaves the screen.
 *
 * It keeps hidden songs from casual changes, not from someone who knows the
 * phone's screen lock, or who opens the files with another app. On a phone
 * without a screen lock there's nothing to ask for: everything stays open.
 */
@Stable
class HidingLock internal constructor() {
    internal var on by mutableStateOf(false)
    internal var unlocked by mutableStateOf(false)
    internal var screenLockSet by mutableStateOf(false)
    internal var prompt: () -> Unit = {}
    private var pending: (() -> Unit)? = null

    /** Whether what the lock guards is open now. */
    val isOpen: Boolean get() = !on || unlocked || !screenLockSet

    /** Whether the phone has a screen lock to ask for (the lock can only be turned on with one). */
    val available: Boolean get() = screenLockSet

    /** Runs [action] now if [isOpen], else once the phone's screen lock is given (not at all if it isn't). */
    fun guard(action: () -> Unit) {
        if (isOpen) {
            action()
        } else {
            pending = action
            prompt()
        }
    }

    /**
     * Runs [action] once the phone's screen lock is given, even while the
     * lock is off: for turning the lock itself on or off, so it can't be
     * switched off without it, and is known to work when switched on.
     */
    fun confirm(action: () -> Unit) {
        if (!screenLockSet) return
        pending = action
        prompt()
    }

    internal fun unlockedNow() {
        unlocked = true
        pending?.invoke()
        pending = null
    }

    internal fun cancelled() {
        pending = null
    }
}

/** The app's [HidingLock] (see [rememberHidingLock]). */
val LocalHidingLock = staticCompositionLocalOf<HidingLock> { error("No HidingLock provided") }

/** The app's [HidingLock], [on] as Settings says. Call once, where the whole app can be given it. */
@Composable
fun rememberHidingLock(on: Boolean): HidingLock {
    val lock = remember { HidingLock() }
    val context = LocalContext.current
    val title = stringResource(R.string.lock_prompt_title)
    val subtitle = stringResource(R.string.lock_prompt_subtitle)
    val launcher = rememberAuthenticationLauncher { result ->
        if (result.isSuccess()) lock.unlockedNow() else lock.cancelled()
    }
    SideEffect {
        lock.on = on
        lock.prompt = { launcher.launch(unlockRequest(title, subtitle)) }
    }
    // Locks again whenever the app leaves the screen; a screen lock set or
    // removed meanwhile is seen on the way back.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { lock.unlocked = false }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { lock.screenLockSet = hasScreenLock(context) }
    return lock
}

/** Fingerprint or face, or the phone's PIN, pattern or password instead. */
private fun unlockRequest(title: String, subtitle: String) = AuthenticationRequest.biometricRequest(
    title = title,
    Fallback.DeviceCredential,
) {
    setSubtitle(subtitle)
}

private fun hasScreenLock(context: Context): Boolean =
    BiometricManager.from(context).canAuthenticate(BIOMETRIC_WEAK or DEVICE_CREDENTIAL) == BiometricManager.BIOMETRIC_SUCCESS
