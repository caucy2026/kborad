package org.fcitx.fcitx5.android.input.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceShortcutPreviewTest {
    @Test
    fun `the level rises with real PCM strength`() {
        assertEquals(0f, level(0), 0f)
        assertEquals(0f, level(32), 0f)
        val quiet = level(128)
        val speaking = level(512)
        val loud = level(2048)
        assertTrue(quiet > 0.35f)
        assertTrue(quiet < speaking && speaking < loud && loud < 1f)
        assertEquals(1f, level(32767), 0f)
    }

    @Test
    fun `the level uses signed PCM and ignores unfilled bytes`() {
        val frame = byteArrayOf(0x00, 0xfe.toByte(), 0xff.toByte(), 0x7f)
        assertEquals(level(512), voiceAudioLevel(frame, 3), 0f)
        assertEquals(0f, voiceAudioLevel(frame, 1), 0f)
    }

    @Test
    fun `the preview stays below center when the caret is clear`() {
        assertEquals(770, voiceShortcutPreviewTop(1000, 60, 10))
        assertEquals(770, voiceShortcutPreviewTop(1000, 60, 10, 840f, 880f))
    }

    @Test
    fun `the preview moves the shorter distance away from an overlapping caret`() {
        assertEquals(700, voiceShortcutPreviewTop(1000, 60, 10, 770f, 855f))
        assertEquals(795, voiceShortcutPreviewTop(1000, 60, 10, 745f, 785f))
    }

    @Test
    fun `stable text can both grow and shrink the preview within the width limit`() {
        val full = voiceShortcutPreviewWidth(340, 78, 408)
        assertEquals(408, full)
        assertEquals(164, voiceShortcutPreviewWidth(86, 78, 408))
        assertEquals(172, voiceShortcutPreviewWidth(94, 78, 408))
        assertEquals(72, voiceShortcutPreviewWidth(200, 78, 72))
    }

    @Test
    fun `continuous appends keep scrolling from the displayed position and settle at the tail`() {
        var offset = 0f
        for (target in listOf(12, 28, 50, 51, 51)) {
            val next = voiceShortcutScrollOffset(offset, target, 16)
            assertTrue(next > offset && next < target)
            offset = next
        }
        assertEquals(51f, voiceShortcutScrollOffset(offset, 51, 300), 0f)
        assertEquals(0f, voiceShortcutScrollOffset(51f, 0, 16), 0f)
    }

    @Test
    fun `the scrolling distance is independent of the frame rate`() {
        val oneFrame = voiceShortcutScrollOffset(8f, 110, 32)
        val twoFrames = voiceShortcutScrollOffset(voiceShortcutScrollOffset(8f, 110, 16), 110, 16)
        assertEquals(oneFrame, twoFrames, 0.001f)
    }

    @Test
    fun `the orb glides in silence and accelerates linearly with the pickup level`() {
        val idle = voiceShortcutOrbSpeed(0f)
        val medium = voiceShortcutOrbSpeed(0.5f)
        val loud = voiceShortcutOrbSpeed(1f)
        assertTrue(idle > 0f)
        assertTrue(medium > idle && loud > medium)
        assertEquals(medium - idle, loud - medium, 0.001f)
    }

    @Test
    fun `volume changes smoothly over time at different display refresh rates`() {
        for (fps in listOf(30, 60, 90)) {
            var activity = 0f
            repeat(fps / 5) {
                val next = voiceShortcutActivity(activity, 1f, 1f / fps)
                assertTrue(next > activity && next - activity < 0.22f)
                activity = next
            }
            assertTrue(activity in 0.75f..0.77f)
            repeat(fps / 5) { activity = voiceShortcutActivity(activity, 0f, 1f / fps) }
            assertTrue(activity in 0.27f..0.29f)
            repeat(fps * 2) { activity = voiceShortcutActivity(activity, 0f, 1f / fps) }
            assertTrue(voiceShortcutOrbSpeed(activity) > 0f)
        }
    }

    private fun level(sample: Int): Float {
        val frame = byteArrayOf(sample.toByte(), (sample shr 8).toByte())
        return voiceAudioLevel(frame, frame.size)
    }
}
