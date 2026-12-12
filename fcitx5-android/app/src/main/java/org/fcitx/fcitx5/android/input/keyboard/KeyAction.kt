/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2023 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.input.keyboard

import org.fcitx.fcitx5.android.core.KeyState
import org.fcitx.fcitx5.android.core.KeyStates
import org.fcitx.fcitx5.android.core.KeySym
import org.fcitx.fcitx5.android.core.ScancodeMapping
import org.fcitx.fcitx5.android.input.picker.PickerWindow

sealed class KeyAction {

    data class FcitxKeyAction(
        val act: String,
        val code: Int = ScancodeMapping.charToScancode(act[0]),
        val states: KeyStates = KeyStates.Virtual
    ) : KeyAction()

    data class SymAction(val sym: KeySym, val states: KeyStates = KeyStates.Virtual) : KeyAction()

    data class CommitAction(val text: String, val fromLayout: Boolean = false) : KeyAction()
    internal data class LayoutCharacterAction(val character: LayoutCharacter) : KeyAction()

    data class CapsAction(val lock: Boolean) : KeyAction()

    data class ModifierAction(val state: KeyState) : KeyAction()

    /**
     * A real press/release edge from DesktopKeyboard's held modifier keys.
     * Unlike [ModifierAction], this action has a lifetime and must never be collapsed into a tap.
     */
    data class ModifierStateAction(val state: KeyState, val down: Boolean) : KeyAction()

    /** A desktop control key that may bypass Fcitx and become one standard Android key press. */
    data class DesktopKeyAction(
        val sym: KeySym,
        val states: KeyStates,
        /** True for Ctrl/Alt/Meta chords whose main key must never re-enter Fcitx. */
        val shortcutChord: Boolean = false
    ) : KeyAction()

    data class RemoteMouseMoveAction(val dx: Int, val dy: Int) : KeyAction()

    data class RemoteMouseButtonAction(val button: String, val down: Boolean) : KeyAction()

    data class RemoteSystemKeyAction(val keyCode: Int, val down: Boolean) : KeyAction()

    data object QuickPhraseAction : KeyAction()

    data object UnicodeAction : KeyAction()

    data object LangSwitchAction : KeyAction()

    data object ShowInputMethodPickerAction : KeyAction()

    data object ScreenSwitchAction : KeyAction()

    data class LayoutSwitchAction(val act: String = "") : KeyAction()

    data class MoveSelectionAction(val start: Int = 0, val end: Int = 0) : KeyAction()

    data class DeleteSelectionAction(val totalCnt: Int = 0, val cancelled: Boolean = false) : KeyAction()

    data class PickerSwitchAction(val key: PickerWindow.Key? = null) : KeyAction()

    data object SpaceLongPressAction : KeyAction()
}
