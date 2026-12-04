package org.fcitx.fcitx5.android.input

import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Test

class KeyboardPositionCodecTest {
    @Test fun `small drags followed by restore do not accumulate rounding drift`() {
        var position = 89.6f
        repeat(12) {
            val saved = KeyboardPositionCodec.encode(position + 20f, -640f, 640f)
            position = KeyboardPositionCodec.decode(-640f, 640f, saved.roundToInt(), saved)
        }
        assertEquals(329.6f, position, 0.01f)
    }

    @Test fun `fractional vertical travel survives repeated save and restore`() {
        var position = -518.976f
        repeat(12) {
            val saved = KeyboardPositionCodec.encode(position + 20f, -912f, 0f)
            position = KeyboardPositionCodec.decode(-912f, 0f, saved.roundToInt(), saved)
        }
        assertEquals(-278.976f, position, 0.01f)
    }

    @Test fun `old integer preferences retain their previous meaning`() {
        assertEquals(-320f, KeyboardPositionCodec.decode(-640f, 640f, 250, null), 0f)
        assertEquals(-320f, KeyboardPositionCodec.decode(-640f, 640f, 250, Float.NaN), 0f)
    }

    @Test fun `legacy settings changes invalidate stale precision`() {
        assertEquals(320f, KeyboardPositionCodec.decode(-640f, 640f, 750, 250.25f), 0f)
    }

    @Test fun `matching precision preserves subpixel position`() {
        assertEquals(-319.68f, KeyboardPositionCodec.decode(-640f, 640f, 250, 250.25f), 0.001f)
    }

    @Test fun `normalized position scales to a new viewport`() {
        val saved = KeyboardPositionCodec.encode(-319.68f, -640f, 640f)
        assertEquals(-159.84f, KeyboardPositionCodec.decode(-320f, 320f, 250, saved), 0.001f)
    }

    @Test fun `corrupt precision falls back to bounded legacy position`() {
        for (bad in listOf(Float.NaN, Float.POSITIVE_INFINITY, -1f, 1001f)) {
            assertEquals(0f, KeyboardPositionCodec.decode(-640f, 640f, 500, bad), 0f)
        }
        assertEquals(640f, KeyboardPositionCodec.decode(-640f, 640f, 1500, null), 0f)
    }

    @Test fun `saved positions remain within the legal range`() {
        assertEquals(0f, KeyboardPositionCodec.encode(-900f, -640f, 640f), 0f)
        assertEquals(1000f, KeyboardPositionCodec.encode(900f, -640f, 640f), 0f)
        assertEquals(500f, KeyboardPositionCodec.encode(0f, 4f, 4f), 0f)
        assertEquals(4f, KeyboardPositionCodec.decode(4f, 4f, 500, null), 0f)
    }
}
