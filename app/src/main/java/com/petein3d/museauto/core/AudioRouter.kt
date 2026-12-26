package com.petein3d.museauto.core

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build

/**
 * Manages microphone mute state and car Bluetooth/SCO communication device routing.
 * Helps work around Android Auto VoIP/SCO audio conflicts where Muse voice audio
 * sounds muffled or the car microphone is not captured.
 */
object AudioRouter {

    fun isMicMuted(context: Context): Boolean {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        return runCatching { am.isMicrophoneMute }.getOrDefault(false)
    }

    fun setMicMuted(context: Context, muted: Boolean): Boolean {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        return runCatching {
            am.isMicrophoneMute = muted
            val actual = am.isMicrophoneMute
            MuseState.update { it.copy(micMuted = actual) }
            MuseState.setStatus(if (actual) "Mic muted" else "Mic live")
            actual
        }.getOrElse { err ->
            MuseState.log("Mic mute toggle failed: ${err.message}")
            false
        }
    }

    fun toggleMicMute(context: Context): Boolean {
        val next = !isMicMuted(context)
        return setMicMuted(context, next)
    }

    /**
     * Attempts to route voice communication to an active Bluetooth SCO / BLE headset or
     * USB/car audio device so Muse hears the vehicle microphone cleanly.
     */
    fun routeToCarCommunicationDevice(context: Context): String {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return "AudioManager unavailable"

        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val devices = am.availableCommunicationDevices
                val preferred = devices.firstOrNull {
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                } ?: devices.firstOrNull {
                    it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
                } ?: devices.firstOrNull {
                    it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                        it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET
                }

                if (preferred != null) {
                    val ok = am.setCommunicationDevice(preferred)
                    val label = "${deviceTypeName(preferred.type)} (${preferred.productName})"
                    val msg = if (ok) "Routed audio → $label" else "Failed routing → $label"
                    MuseState.update { it.copy(audioRouteLabel = label) }
                    MuseState.setStatus(msg)
                    msg
                } else {
                    am.clearCommunicationDevice()
                    MuseState.update { it.copy(audioRouteLabel = "System Default") }
                    val msg = "No BT SCO device available — using System Default"
                    MuseState.setStatus(msg)
                    msg
                }
            } else {
                @Suppress("DEPRECATION")
                if (am.isBluetoothScoAvailableOffCall) {
                    @Suppress("DEPRECATION")
                    am.startBluetoothSco()
                    @Suppress("DEPRECATION")
                    am.isBluetoothScoOn = true
                    MuseState.update { it.copy(audioRouteLabel = "Bluetooth SCO") }
                    val msg = "Started legacy Bluetooth SCO routing"
                    MuseState.setStatus(msg)
                    msg
                } else {
                    MuseState.update { it.copy(audioRouteLabel = "System Default") }
                    val msg = "Bluetooth SCO not available off-call"
                    MuseState.setStatus(msg)
                    msg
                }
            }
        }.getOrElse { err ->
            val msg = "Audio route error: ${err.message}"
            MuseState.log(msg)
            msg
        }
    }

    fun resetCommunicationDevice(context: Context) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                am.clearCommunicationDevice()
            } else {
                @Suppress("DEPRECATION")
                am.isBluetoothScoOn = false
                @Suppress("DEPRECATION")
                am.stopBluetoothSco()
            }
            MuseState.update { it.copy(audioRouteLabel = "System Default") }
            MuseState.log("Reset communication audio device to System Default")
        }
    }

    fun inspectCurrentRoute(context: Context): String {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return "Unknown"
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val dev = am.communicationDevice
                val label = if (dev != null) {
                    "${deviceTypeName(dev.type)} (${dev.productName})"
                } else {
                    "System Default"
                }
                MuseState.update { it.copy(audioRouteLabel = label) }
                label
            } else {
                @Suppress("DEPRECATION")
                val label = if (am.isBluetoothScoOn) "Bluetooth SCO" else "System Default"
                MuseState.update { it.copy(audioRouteLabel = label) }
                label
            }
        }.getOrDefault("Default")
    }

    private fun deviceTypeName(type: Int): String = when (type) {
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth SCO"
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth A2DP"
        AudioDeviceInfo.TYPE_BLE_HEADSET -> "BLE Headset"
        AudioDeviceInfo.TYPE_USB_HEADSET -> "USB Headset"
        AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Wired Headset"
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Phone Speaker"
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Earpiece"
        else -> "Device #$type"
    }
}
