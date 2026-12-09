package org.fcitx.fcitx5.android.input.voice

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import org.fcitx.fcitx5.android.R

/** Shared by the touch microphone and hardware shortcut; does not start any network call. */
internal object VoiceInputChecks {
    fun networkAvailable(context: Context): Boolean = runCatching {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val network = manager.activeNetwork ?: return false
        val caps = manager.getNetworkCapabilities(network) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN))
    }.getOrDefault(false)

    fun error(context: Context, message: String): String {
        val lower = message.lowercase()
        return when {
            lower == "no speech detected" -> context.getString(R.string.voice_input_no_speech)
            lower.contains("cleartext") || lower.contains("network security policy") ->
                context.getString(R.string.voice_input_error_network_policy)
            lower.contains("eai_nodata") || lower.contains("failed to connect") ||
                lower.contains("unable to resolve host") || lower.contains("timeout") ->
                context.getString(R.string.voice_input_network_unavailable)
            lower.contains("internet") && lower.contains("permission") ->
                context.getString(R.string.voice_input_error_internet_permission)
            lower.contains("iflytek_params") -> context.getString(R.string.voice_input_error_missing_params)
            lower.contains("microphone") || lower.contains("audio") ->
                context.getString(R.string.voice_input_error_microphone)
            else -> context.getString(R.string.voice_input_error, message)
        }
    }
}
