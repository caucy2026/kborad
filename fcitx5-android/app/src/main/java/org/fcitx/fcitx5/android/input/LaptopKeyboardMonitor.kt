package org.fcitx.fcitx5.android.input

import android.content.Context
import android.hardware.input.InputManager
import android.os.Handler
import android.os.Looper
import android.view.InputDevice
import org.fcitx.fcitx5.android.utils.getSystemProperty

/** Only the H730 laptop HID, never an arbitrary attached USB/Bluetooth keyboard. */
internal class LaptopKeyboardMonitor(context: Context, private val onChanged: (Boolean) -> Unit) :
    InputManager.InputDeviceListener {
    private val manager = context.getSystemService(InputManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var closed = false
    private var active = false
    private val recheck = Runnable { refresh() }

    init {
        manager.registerInputDeviceListener(this, handler)
        refresh()
    }

    fun refresh() {
        if (closed) return
        val ready = runCatching {
            manager.inputDeviceIds.any { id ->
                manager.getInputDevice(id)?.let {
                    LaptopKeyboardPolicy.matchesKeyboard(it.name,
                        it.keyboardType == InputDevice.KEYBOARD_TYPE_ALPHABETIC,
                        it.supportsSource(InputDevice.SOURCE_KEYBOARD))
                } == true
            }
        }.getOrDefault(false)
        val next = LaptopKeyboardPolicy.isActive(getSystemProperty("persist.sys.nl.laptop_mode") == "1", ready)
        if (next != active) { active = next; onChanged(next) }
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
