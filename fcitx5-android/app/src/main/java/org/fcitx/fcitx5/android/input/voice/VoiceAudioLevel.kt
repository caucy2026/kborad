package org.fcitx.fcitx5.android.input.voice

import kotlin.math.log10

/** Returns the display level of one little-endian PCM16 microphone frame. */
internal fun voiceAudioLevel(pcm: ByteArray, byteCount: Int): Float {
    val sampleCount = byteCount / 2
    if (sampleCount == 0) return 0f

    var sumSquares = 0L
    for (offset in 0 until sampleCount * 2 step 2) {
        val sample = (pcm[offset].toInt() and 0xff) or (pcm[offset + 1].toInt() shl 8)
        sumSquares += sample * sample
    }
    if (sumSquares == 0L) return 0f

    val meanSquare = sumSquares.toDouble() / sampleCount
    val db = 10 * log10(meanSquare / (32768.0 * 32768.0))
    // Quiet speech needs more display resolution than loud speech on the tablet microphone.
    val softRange = ((db + 58) / 18).coerceIn(0.0, 1.0)
    val loudRange = ((db + 40) / 24).coerceIn(0.0, 1.0)
    return (0.72 * softRange + 0.28 * loudRange).toFloat()
}
