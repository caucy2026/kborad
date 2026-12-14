package org.fcitx.fcitx5.android.input.voice

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceHintConnectionTest {
    @Test fun reconnectShowsAgainButEditorAndDisplayChangesDoNot() {
        val session = VoiceHintConnection()
        val keyboard = setOf(12)
        session.update(keyboard)
        assertTrue(session.pending(keyboard))
        session.shown(keyboard)
        session.update(keyboard)
        assertFalse(session.pending(keyboard))
        session.update(emptySet())
        assertFalse(session.pending(emptySet()))
        session.update(keyboard)
        assertTrue(session.pending(keyboard))
    }

    @Test fun overlappingKeyboardsShareTheHintButNewDeviceAfterRebindGetsItsOwn() {
        val session = VoiceHintConnection()
        session.shown(setOf(5))
        session.update(setOf(5, 8))
        session.update(setOf(8))
        assertFalse(session.pending(setOf(8)))
        session.update(setOf(11))
        assertTrue(session.pending(setOf(11)))
        session.update(setOf(11))
        assertTrue(session.pending(setOf(11)))
    }
}
