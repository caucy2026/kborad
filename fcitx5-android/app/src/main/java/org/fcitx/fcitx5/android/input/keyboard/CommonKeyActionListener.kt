/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2024 Fcitx5 for Android Contributors
 */

package org.fcitx.fcitx5.android.input.keyboard

import androidx.core.content.ContextCompat
import org.fcitx.fcitx5.android.core.FcitxAPI
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.input.broadcast.PreeditEmptyStateComponent
import org.fcitx.fcitx5.android.input.candidates.horizontal.HorizontalCandidateComponent
import org.fcitx.fcitx5.android.input.dependency.inputMethodService
import org.fcitx.fcitx5.android.input.dependency.inputView
import org.fcitx.fcitx5.android.input.dialog.AddMoreInputMethodsPrompt
import org.fcitx.fcitx5.android.input.dialog.InputMethodPickerDialog
import org.fcitx.fcitx5.android.input.keyboard.CommonKeyActionListener.BackspaceSwipeState.Reset
import org.fcitx.fcitx5.android.input.keyboard.CommonKeyActionListener.BackspaceSwipeState.Selection
import org.fcitx.fcitx5.android.input.keyboard.CommonKeyActionListener.BackspaceSwipeState.Stopped
import org.fcitx.fcitx5.android.input.keyboard.KeyAction.CommitAction
import org.fcitx.fcitx5.android.input.keyboard.KeyAction.DeleteSelectionAction
import org.fcitx.fcitx5.android.input.keyboard.KeyAction.DesktopKeyAction
import org.fcitx.fcitx5.android.input.keyboard.KeyAction.FcitxKeyAction
import org.fcitx.fcitx5.android.input.keyboard.KeyAction.LangSwitchAction
import org.fcitx.fcitx5.android.input.keyboard.KeyAction.MoveSelectionAction
import org.fcitx.fcitx5.android.input.keyboard.KeyAction.ModifierStateAction
import org.fcitx.fcitx5.android.input.keyboard.KeyAction.RemoteMouseButtonAction
import org.fcitx.fcitx5.android.input.keyboard.KeyAction.RemoteMouseMoveAction
import org.fcitx.fcitx5.android.input.keyboard.KeyAction.RemoteSystemKeyAction
import org.fcitx.fcitx5.android.input.keyboard.KeyAction.PickerSwitchAction
import org.fcitx.fcitx5.android.input.keyboard.KeyAction.QuickPhraseAction
import org.fcitx.fcitx5.android.input.keyboard.KeyAction.ScreenSwitchAction
import org.fcitx.fcitx5.android.input.keyboard.KeyAction.ShowInputMethodPickerAction
import org.fcitx.fcitx5.android.input.keyboard.KeyAction.SpaceLongPressAction
import org.fcitx.fcitx5.android.input.keyboard.KeyAction.SymAction
import org.fcitx.fcitx5.android.input.keyboard.KeyAction.UnicodeAction
import org.fcitx.fcitx5.android.input.picker.PickerWindow
import org.fcitx.fcitx5.android.input.overlay.KBoardOverlaySession
import org.fcitx.fcitx5.android.input.wm.InputWindowManager
import org.fcitx.fcitx5.android.utils.switchToNextIME
import org.mechdancer.dependency.Dependent
import org.mechdancer.dependency.UniqueComponent
import org.mechdancer.dependency.manager.ManagedHandler
import org.mechdancer.dependency.manager.managedHandler
import org.mechdancer.dependency.manager.must

class CommonKeyActionListener :
    UniqueComponent<CommonKeyActionListener>(), Dependent, ManagedHandler by managedHandler() {

    enum class BackspaceSwipeState {
        Stopped, Selection, Reset
    }

    private val service by manager.inputMethodService()
    private val inputView by manager.inputView()
    private val preeditState: PreeditEmptyStateComponent by manager.must()
    private val horizontalCandidate: HorizontalCandidateComponent by manager.must()
    private val windowManager: InputWindowManager by manager.must()

    private var lastPickerType by AppPrefs.getInstance().internal.lastPickerType

    private val kbdPrefs = AppPrefs.getInstance().keyboard

    private val spaceKeyLongPressBehavior by kbdPrefs.spaceKeyLongPressBehavior
    private val langSwitchKeyBehavior by kbdPrefs.langSwitchKeyBehavior

    private var backspaceSwipeState = Stopped

    private suspend fun FcitxAPI.commitAndReset(isCurrent: () -> Boolean, action: CommitAction? = null) {
        val requestId = inputView.overlayRequestId
        val panel = inputPanelCached
        val preedit = clientPreeditCached.takeIf { it.isNotEmpty() } ?: panel.preedit
        val ime = inputMethodEntryCached
        // 快速短语和 Unicode 搜索使用辅助栏提示，字符应交给正在运行的引擎。
        if (action?.fromLayout == true && panel.auxUp.isNotEmpty() && action.text.length == 1) {
            val key = FcitxKeyAction(action.text)
            sendKey(key.act, key.states.states, key.code)
            return
        }
        if (preedit.isNotEmpty()) {
            when {
                // 注音可能没有候选。日、韩语在覆盖层也没有本机编辑框可完成组字。
                (ime.uniqueName == "chewing" && panel.auxUp.isEmpty()) ||
                    ((ime.uniqueName == "anthy" || ime.uniqueName == "hangul") &&
                        (requestId != null || clientPreeditCached.isEmpty())) -> {
                    service.commitTextFrom(requestId, preedit.toString() + action?.text.orEmpty())
                    reset()
                    return
                }
                ime.languageCode.startsWith("zh") -> select(0)
                requestId == null -> service.finishComposing()
            }
        }
        if (action?.fromLayout != true || preedit.isNotEmpty()) reset()
        if (action != null && isCurrent()) service.commitTextFrom(requestId, action.text)
    }

    private fun showInputMethodPicker() {
        val owner = inputView
        service.postKeyboardJob(owner) { isCurrent ->
            val dialog = InputMethodPickerDialog.build(this, owner)
            if (isCurrent()) owner.service.showKeyboardDialog(owner, dialog)
        }
    }

    val listener by lazy {
        KeyActionListener { action, _ ->
            when (action) {
                is FcitxKeyAction -> service.postKeyboardJob(inputView) {
                    sendKey(action.act, action.states.states, action.code)
                }
                is SymAction -> service.postKeyboardJob(inputView) {
                    sendKey(action.sym, action.states)
                }
                is ModifierStateAction ->
                    service.sendDesktopModifierKeyState(
                        action.state, action.down, inputView.overlayRequestId
                    )
                is DesktopKeyAction -> service.postKeyboardJob(inputView) {
                    // 桌面退格、回车和快捷键与字符共用队列，避免跳过尚未提交的文字。
                    val empty = preeditState.isEmpty && clientPreeditCached.isEmpty() &&
                        inputPanelCached.preedit.isEmpty()
                    if (DesktopKeyPolicy.shouldSendDirectly(action.sym.sym, empty, action.shortcutChord)) {
                        service.sendDesktopKeyPress(
                            action.sym.keyCode,
                            action.states.metaState,
                            inputView.overlayRequestId
                        )
                    } else {
                        sendKey(action.sym, action.states)
                    }
                }
                is RemoteMouseMoveAction ->
                    service.sendDesktopMouseMove(action.dx, action.dy, inputView.overlayRequestId)
                is RemoteMouseButtonAction ->
                    service.sendDesktopMouseButtonState(
                        action.button, action.down, inputView.overlayRequestId
                    )
                is RemoteSystemKeyAction ->
                    service.sendDesktopSystemKeyState(
                        action.keyCode, action.down, inputView.overlayRequestId
                    )
                is CommitAction -> service.postKeyboardJob(inputView) { isCurrent ->
                    commitAndReset(isCurrent, action)
                }
                is KeyAction.LayoutCharacterAction -> error("未解析的字符键操作")
                is QuickPhraseAction -> service.postKeyboardJob(inputView) { isCurrent ->
                    commitAndReset(isCurrent)
                    if (isCurrent()) triggerQuickPhrase()
                }
                is UnicodeAction -> service.postKeyboardJob(inputView) { isCurrent ->
                    commitAndReset(isCurrent)
                    if (isCurrent()) triggerUnicode()
                }
                is LangSwitchAction -> {
                    when (langSwitchKeyBehavior) {
                        LangSwitchBehavior.Enumerate -> {
                            val owner = inputView
                            service.postKeyboardJob(owner) { isCurrent ->
                                val count = enabledIme().size
                                if (!isCurrent()) return@postKeyboardJob
                                if (count < 2) {
                                    val dialog = AddMoreInputMethodsPrompt.build(owner.themedContext)
                                    owner.service.showKeyboardDialog(owner, dialog)
                                } else {
                                    enumerateIme()
                                }
                            }
                        }
                        LangSwitchBehavior.ToggleActivate -> {
                            service.postKeyboardJob(inputView) {
                                toggleIme()
                            }
                        }
                        LangSwitchBehavior.NextInputMethodApp -> {
                            service.switchToNextIME()
                        }
                    }
                }
                is ShowInputMethodPickerAction -> showInputMethodPicker()
                is ScreenSwitchAction -> {
                    if (inputView.overlayRequestId != null) {
                        KBoardOverlaySession.requestSwitchPhysicalDisplay(inputView.overlayRequestId)
                    } else {
                        service.toggleImeDisplay()
                    }
                }
                is MoveSelectionAction -> {
                    when (backspaceSwipeState) {
                        Stopped -> {
                            backspaceSwipeState = if (
                                preeditState.isEmpty &&
                                horizontalCandidate.adapter.total <= 0 // total is -1 on initialization
                            ) {
                                service.applySelectionOffset(action.start, action.end)
                                Selection
                            } else {
                                Reset
                            }
                        }
                        Selection -> {
                            service.applySelectionOffset(action.start, action.end)
                        }
                        Reset -> {}
                    }
                }
                is DeleteSelectionAction -> {
                    if (action.cancelled) {
                        backspaceSwipeState = Stopped
                        return@KeyActionListener
                    }
                    when (backspaceSwipeState) {
                        Stopped -> {}
                        Selection -> service.deleteSelection()
                        Reset -> if (action.totalCnt < 0) { // swipe left
                            service.postKeyboardJob(inputView) { reset() }
                        }
                    }
                    backspaceSwipeState = Stopped
                }
                is PickerSwitchAction -> {
                    // update lastSymbolType only when specified explicitly
                    val key = action.key?.also { k -> lastPickerType = k.name }
                        ?: runCatching { PickerWindow.Key.valueOf(lastPickerType) }.getOrNull()
                        ?: PickerWindow.Key.Emoji
                    ContextCompat.getMainExecutor(service).execute {
                        windowManager.attachWindow(key)
                    }
                }
                is SpaceLongPressAction -> {
                    when (spaceKeyLongPressBehavior) {
                        SpaceLongPressBehavior.None -> {}
                        SpaceLongPressBehavior.Enumerate -> service.postKeyboardJob(inputView) {
                            enumerateIme()
                        }
                        SpaceLongPressBehavior.ToggleActivate -> service.postKeyboardJob(inputView) {
                            toggleIme()
                        }
                        SpaceLongPressBehavior.ShowPicker -> showInputMethodPicker()
                    }
                }
                else -> {}
            }
        }
    }
}
