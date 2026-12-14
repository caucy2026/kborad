package org.fcitx.fcitx5.android.input.voice

/** Measures captured audio, independent of the network callbacks and the UI frame clock. */
internal class AsrSpeechPause {
    private var peak = 0f
    private var quietBytes = 0

    fun afterFrame(level: Float, bytes: Int, hasWords: Boolean, clauseEnded: Boolean = false): Boolean {
        peak = maxOf(peak, level)
        // Use a relative floor for rooms with steady noise. This never gates microphone audio.
        val quiet = level < (peak - 0.12f).coerceIn(0.06f, 0.82f)
        if (!quiet) quietBytes = 0
        else quietBytes = (quietBytes + bytes).coerceAtMost(PAUSE_BYTES)
        val required = if (clauseEnded) CONFIRMED_PAUSE_BYTES else PAUSE_BYTES
        return hasWords && peak >= 0.08f && quietBytes >= required
    }

    fun reset() {
        peak = 0f
        quietBytes = 0
    }

    private companion object {
        const val PAUSE_BYTES = 16_000 * 2 * 7 / 10 // 700 ms of mono PCM16
        const val CONFIRMED_PAUSE_BYTES = 16_000 * 2 / 4 // 250 ms after a cloud clause boundary
    }
}
