package com.example.audioplay.data

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.example.audioplay.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Where sound is going: the phone speaker, wired headphones, a USB DAC or a
 * Bluetooth device. [key] identifies it across connections (Bluetooth and
 * USB devices by name: two devices with the same name share settings).
 * [name]: the device's own name, else the app's word for its kind.
 */
data class AudioOutput(val key: String, val name: UiText) {
    companion object {
        val SPEAKER = AudioOutput("speaker", UiText.Res(R.string.output_phone_speaker))
    }
}

/** Just what [pickOutput] needs from an AudioDeviceInfo, so it can be tested without Android. */
data class OutputDevice(val type: Int, val name: String)

/**
 * Follows the current audio output for the whole app (the playback service
 * and the equalizer screen read the same value).
 *
 * Android tells apps when outputs connect and disconnect, but not when the
 * user moves playback between two already-connected outputs (the system's
 * output switcher). So [refresh] is also called when playback starts.
 */
class AudioOutputs(context: Context) {

    private val audioManager = context.applicationContext.getSystemService(AudioManager::class.java)
    private val state = MutableStateFlow(read())
    private val connectedState = MutableStateFlow(readConnected())

    val current: StateFlow<AudioOutput> = state.asStateFlow()

    /**
     * The outputs plugged in or paired, whether or not music goes to them
     * now. Changes when Android adds or removes a device: about a second
     * after it says "headphones gone" (it warns apps first, so they can
     * pause before the sound moves to the speaker).
     */
    val connected: StateFlow<Set<AudioOutput>> = connectedState.asStateFlow()

    init {
        // Registered for the life of the process: the callback is cheap and
        // only runs when something is plugged in or out.
        audioManager.registerAudioDeviceCallback(
            object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = refresh()
                override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = refresh()
            },
            Handler(Looper.getMainLooper()),
        )
    }

    fun refresh() {
        state.value = read()
        connectedState.value = readConnected()
    }

    private fun read(): AudioOutput {
        // Android 13+: ask where music would actually be played right now.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val media = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()
            val routed = audioManager.getAudioDevicesForAttributes(media).map { it.toOutputDevice() }
            pickOutput(routed)?.let { return it }
        }
        // Earlier: the connected outputs, in the order Android prefers for music.
        val connected = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map { it.toOutputDevice() }
        return pickOutput(connected) ?: AudioOutput.SPEAKER
    }

    /**
     * Whether [output] is still plugged in or paired, by Android's list right
     * now (see [connected] for when that list changes). Unlike [current],
     * which says where music goes now: during a call that's the call's own route.
     */
    fun isConnected(output: AudioOutput): Boolean = output in readConnected()

    private fun readConnected(): Set<AudioOutput> =
        outputsAmong(audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map { it.toOutputDevice() })

    private fun AudioDeviceInfo.toOutputDevice() = OutputDevice(type, productName?.toString().orEmpty())

    companion object {
        /**
         * The output music goes to among [devices], by Android's preference:
         * Bluetooth, then USB, then wired, then the speaker. null if none of
         * them is a music output.
         */
        fun pickOutput(devices: List<OutputDevice>): AudioOutput? =
            devices.mapNotNull { it.toOutput() }.minByOrNull { (rank, _) -> rank }?.second

        /** The music outputs among [devices]. */
        fun outputsAmong(devices: List<OutputDevice>): Set<AudioOutput> =
            devices.mapNotNullTo(mutableSetOf()) { it.toOutput()?.second }

        /** The device's own name, else [kind] (the app's word for it). */
        private fun named(label: String?, kind: Int): UiText = label?.let { UiText.Plain(it) } ?: UiText.Res(kind)

        /** (preference rank, output); null for devices music doesn't play through. */
        private fun OutputDevice.toOutput(): Pair<Int, AudioOutput>? {
            val label = name.ifBlank { null }
            return when (type) {
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_BLE_HEADSET,
                AudioDeviceInfo.TYPE_BLE_SPEAKER,
                AudioDeviceInfo.TYPE_BLE_BROADCAST,
                AudioDeviceInfo.TYPE_HEARING_AID,
                AudioDeviceInfo.TYPE_BLE_HEARING_AID,
                -> 0 to AudioOutput("bt:${label ?: "unknown"}", named(label, R.string.output_bluetooth_device))

                AudioDeviceInfo.TYPE_USB_HEADSET,
                AudioDeviceInfo.TYPE_USB_DEVICE,
                AudioDeviceInfo.TYPE_USB_ACCESSORY,
                -> 1 to AudioOutput("usb:${label ?: "unknown"}", named(label, R.string.output_usb_audio))

                AudioDeviceInfo.TYPE_WIRED_HEADSET,
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                AudioDeviceInfo.TYPE_LINE_ANALOG,
                AudioDeviceInfo.TYPE_AUX_LINE,
                -> 2 to AudioOutput("wired", UiText.Res(R.string.output_wired_headphones))

                AudioDeviceInfo.TYPE_HDMI,
                AudioDeviceInfo.TYPE_HDMI_ARC,
                AudioDeviceInfo.TYPE_HDMI_EARC,
                -> 3 to AudioOutput("hdmi", UiText.Res(R.string.output_hdmi))

                AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
                AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE,
                -> 9 to AudioOutput.SPEAKER

                else -> null
            }
        }
    }
}
