package org.fcitx.fcitx5.android.input

import android.content.Context
import android.hardware.input.InputManager
import android.os.Handler
import android.os.Looper
import android.view.InputDevice
import org.fcitx.fcitx5.android.utils.getSystemProperty

internal class LaptopKeyboardMonitor(
    context: Context,
    private val onChanged: (Boolean) -> Unit,
    private val onPhysicalKeyboardsChanged: (Set<Int>) -> Unit
) : InputManager.InputDeviceListener {
    private val manager = context.getSystemService(InputManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var closed = false
    private var active = false
    private var physicalKeyboards: Set<Int>? = null
    private val recheck = Runnable { refresh() }

    init {
        manager.registerInputDeviceListener(this, handler)
        refresh()
    }

    fun refresh() {
        if (closed) return
        val devices = try {
            manager.inputDeviceIds.asIterable().mapNotNull(manager::getInputDevice)
        } catch (_: RuntimeException) {
            return // Keep the current connection if InputManager is temporarily unavailable.
        }
        val laptopMode = getSystemProperty("persist.sys.nl.laptop_mode") == "1"
        val present = mutableSetOf<Int>()
        var laptopReady = false
        for (device in devices) {
            val alphabetic = device.keyboardType == InputDevice.KEYBOARD_TYPE_ALPHABETIC
            val keyboardSource = device.supportsSource(InputDevice.SOURCE_KEYBOARD)
            if (LaptopKeyboardPolicy.matchesKeyboard(device.name, alphabetic, keyboardSource)) {
                laptopReady = true
                if (laptopMode) present.add(device.id)
            } else if (!device.isVirtual && alphabetic && keyboardSource) {
                present.add(device.id)
            }
        }
        val next = LaptopKeyboardPolicy.isActive(laptopMode, laptopReady)
        if (next != active) { active = next; onChanged(next) }
        if (physicalKeyboards != present) {
            physicalKeyboards = present
            onPhysicalKeyboardsChanged(present)
        }
    }

    private fun devicesChanged() {
        refresh()
        // Vendor property and input-device registration are not an atomic transaction.
        handler.removeCallbacks(recheck)
        for (delay in longArrayOf(100, 500, 1500, 3000)) handler.postDelayed(recheck, delay)
    }
    override fun onInputDeviceAdded(deviceId: Int) = devicesChanged()
    override fun onInputDeviceChanged(deviceId: Int) = devicesChanged()
    override fun onInputDeviceRemoved(deviceId: Int) = devicesChanged()
    fun close() {
        closed = true
        handler.removeCallbacksAndMessages(null)
        manager.unregisterInputDeviceListener(this)
    }
}
