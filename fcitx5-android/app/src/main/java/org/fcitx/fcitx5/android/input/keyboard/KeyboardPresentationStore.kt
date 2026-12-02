package org.fcitx.fcitx5.android.input.keyboard

import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.core.content.edit
import org.fcitx.fcitx5.android.data.prefs.AppPrefs

/** One presentation choice per boot, available even before the first unlock. */
internal object KeyboardPresentationStore {
    private fun preferences(context: Context) =
        (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N)
            context.createDeviceProtectedStorageContext() else context)
            .getSharedPreferences("kboard_presentation", Context.MODE_PRIVATE)

    fun initialize(context: Context) {
        val store = preferences(context)
        val bootCount = runCatching {
            Settings.Global.getInt(context.contentResolver, "boot_count", -1)
        }.getOrDefault(-1)
        val mode = KeyboardPresentationMode.startupMode(
            store.getString("mode", null), store.getInt("boot_count", -1), bootCount
        )
        store.edit {
            putString("mode", mode.persistedValue)
            if (bootCount >= 0) putInt("boot_count", bootCount)
        }
        applyToViewPreferences(mode)
    }

    fun remember(context: Context, mode: KeyboardPresentationMode) {
        val supported = KeyboardPresentationMode.decode(mode.persistedValue)
        preferences(context).edit { putString("mode", supported.persistedValue) }
        applyToViewPreferences(supported)
    }

    private fun applyToViewPreferences(mode: KeyboardPresentationMode) {
        val prefs = AppPrefs.getInstance()
        prefs.internal.lastKeyboardPresentationMode.setValue(mode.persistedValue)
        // Minimal owns its own geometry; every text/number/picker surface is floating.
        prefs.keyboard.floatingKeyboard.setValue(true)
    }
}
