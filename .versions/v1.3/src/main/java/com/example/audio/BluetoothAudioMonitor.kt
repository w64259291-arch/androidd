package com.example.audio

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.example.data.BluetoothAudioState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class BluetoothAudioMonitor(context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val _state = MutableStateFlow(readCurrentBluetoothState())
    val state: StateFlow<BluetoothAudioState> = _state.asStateFlow()

    private val callback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            refresh()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            refresh()
        }
    }

    init {
        audioManager.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
    }

    fun refresh(): BluetoothAudioState {
        val current = readCurrentBluetoothState()
        _state.value = current
        return current
    }

    fun isBluetoothAudioConnected(): Boolean = refresh().isConnected

    private fun readCurrentBluetoothState(): BluetoothAudioState {
        val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .filter { isBluetoothOutputType(it.type) }
        val btDevice = outputs.firstOrNull { it.type != AudioDeviceInfo.TYPE_BLUETOOTH_SCO }
            ?: outputs.firstOrNull()
            ?: return BluetoothAudioState(isConnected = false)

        val productName = btDevice.productName?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            ?: "Audífonos Bluetooth"

        val typeLabel = when {
            btDevice.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Audio A2DP"
            btDevice.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Manos libres SCO"
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                btDevice.type == AudioDeviceInfo.TYPE_BLE_HEADSET -> "LE Audio"
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                btDevice.type == AudioDeviceInfo.TYPE_BLE_SPEAKER -> "Altavoz LE"
            else -> "Bluetooth"
        }

        return BluetoothAudioState(
            isConnected = true,
            deviceName = productName,
            deviceTypeLabel = typeLabel,
        )
    }

    private fun isBluetoothOutputType(type: Int): Boolean {
        if (type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
            type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
        ) {
            return true
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            type == AudioDeviceInfo.TYPE_HEARING_AID
        ) {
            return true
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            (type == AudioDeviceInfo.TYPE_BLE_HEADSET || type == AudioDeviceInfo.TYPE_BLE_SPEAKER)
        ) {
            return true
        }
        return false
    }
}
