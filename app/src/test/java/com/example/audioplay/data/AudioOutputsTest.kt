package com.example.audioplay.data

import android.media.AudioDeviceInfo
import com.example.audioplay.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AudioOutputsTest {

    private fun pick(vararg devices: Pair<Int, String>) =
        AudioOutputs.pickOutput(devices.map { (type, name) -> OutputDevice(type, name) })

    private val speaker = AudioDeviceInfo.TYPE_BUILTIN_SPEAKER to "Pixel"

    @Test
    fun `speaker alone is the speaker`() {
        assertEquals(AudioOutput.SPEAKER, pick(speaker))
    }

    @Test
    fun `bluetooth wins, keyed by its name`() {
        val out = pick(speaker, AudioDeviceInfo.TYPE_WIRED_HEADPHONES to "", AudioDeviceInfo.TYPE_BLUETOOTH_A2DP to "WH-1000XM4")
        assertEquals(AudioOutput("bt:WH-1000XM4", UiText.Plain("WH-1000XM4")), out)
    }

    @Test
    fun `wired beats the speaker, and all wired headphones share one setting`() {
        assertEquals("wired", pick(speaker, AudioDeviceInfo.TYPE_WIRED_HEADSET to "Headset")?.key)
    }

    @Test
    fun `usb beats wired`() {
        assertEquals("usb:FiiO KA3", pick(AudioDeviceInfo.TYPE_WIRED_HEADPHONES to "", AudioDeviceInfo.TYPE_USB_HEADSET to "FiiO KA3")?.key)
    }

    @Test
    fun `devices music never plays through are ignored`() {
        assertNull(pick(AudioDeviceInfo.TYPE_BUILTIN_EARPIECE to "", AudioDeviceInfo.TYPE_TELEPHONY to ""))
    }

    @Test
    fun `a nameless bluetooth device still gets a label`() {
        assertEquals(UiText.Res(R.string.output_bluetooth_device), pick(AudioDeviceInfo.TYPE_BLE_HEADSET to " ")?.name)
    }

    @Test
    fun `an output is found among the connected devices by its key`() {
        val buds = AudioOutput("bt:Buds", UiText.Plain("Buds"))
        val devices = listOf(OutputDevice(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, "Buds"), OutputDevice(speaker.first, speaker.second))
        assertEquals(true, buds in AudioOutputs.outputsAmong(devices))
        assertEquals(false, buds in AudioOutputs.outputsAmong(devices.drop(1)))
    }
}
