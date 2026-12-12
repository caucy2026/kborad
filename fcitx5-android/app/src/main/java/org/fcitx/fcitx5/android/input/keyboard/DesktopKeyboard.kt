/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.input.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.view.MotionEvent
import android.view.InputDevice
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.allViews
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.core.FcitxKeyMapping
import org.fcitx.fcitx5.android.core.InputMethodEntry
import org.fcitx.fcitx5.android.core.KeyState
import org.fcitx.fcitx5.android.core.KeyStates
import org.fcitx.fcitx5.android.core.KeySym
import org.fcitx.fcitx5.android.data.theme.Theme
import org.fcitx.fcitx5.android.data.InputFeedbacks
import org.fcitx.fcitx5.android.input.keyboard.aquarium.DesktopAquariumView
import org.fcitx.fcitx5.android.input.keyboard.CustomGestureView.GestureType
import org.fcitx.fcitx5.android.input.keyboard.CustomGestureView.OnGestureListener
import org.fcitx.fcitx5.android.input.popup.PopupAction
import org.fcitx.fcitx5.android.utils.NameLocalization
import kotlin.math.roundToInt

@SuppressLint("ViewConstructor")
class DesktopKeyboard private constructor(
    context: Context,
    theme: Theme,
    private val aquariumView: DesktopAquariumView,
    private val aquariumTransitionOverlay: ImageView,
    private val compositionHeader: FrameLayout,
    private val touchpadView: DesktopTouchpadView,
    private val keyboardLayout: KeyboardLayoutProfile
) :
    BaseKeyboard(
        context,
        theme,
        keyboardLayout.applyTo(Layout, 2, listOf(1, 1, 1), desktop = true),
        compositionHeader,
        KeyVisualMetrics(horizontalMarginDp = 2, verticalMarginDp = 2, radiusDp = 8f),
        (DESKTOP_OPERATION_WATER_HEIGHT_DP * context.resources.displayMetrics.density).roundToInt()
    ) {

    constructor(context: Context, theme: Theme) : this(context, theme, KeyboardLayoutProfile.Legacy)

    internal constructor(context: Context, theme: Theme, keyboardLayout: KeyboardLayoutProfile) : this(
        context,
        theme,
        DesktopAquariumView(context),
        createAquariumTransitionOverlay(context),
        createHeader(context),
        DesktopTouchpadView(context),
        keyboardLayout
    )

    init {
        // BaseKeyboard creates headers at its generic 48dp height. Desktop mode has a dedicated
        // fixed touch surface; set it once during construction instead of mutating LayoutParams
        // from onMeasure(), which caused a 30Hz requestLayout loop beside the TextureView.
        compositionHeader.layoutParams.height = context.dp(DESKTOP_TOUCHPAD_HEIGHT_DP)
        addView(
            aquariumView,
            0,
            ConstraintLayout.LayoutParams(
                ConstraintLayout.LayoutParams.MATCH_PARENT,
                ConstraintLayout.LayoutParams.MATCH_PARENT
            )
        )
        addView(
            aquariumTransitionOverlay,
            1,
            ConstraintLayout.LayoutParams(
                ConstraintLayout.LayoutParams.MATCH_PARENT,
                ConstraintLayout.LayoutParams.MATCH_PARENT
            )
        )
        aquariumView.bindTransitionOverlay(aquariumTransitionOverlay)
        compositionHeader.addView(
            touchpadView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        setBackgroundColor(DESKTOP_DECK_COLOR)
        setPadding(0, 0, 0, 0)
        aquariumView.isClickable = true
        allViews.filterIsInstance<KeyView>().forEach {
            it.setPhysicalKeyStyle(true)
            if (it.def.viewId == R.id.button_backspace) {
                // Backspace is a destructive key: distinguish it at rest without changing its
                // size, hit target, label contrast, or the shared press/release animation.
                it.setAquariumDepthStyle(
                    enabled = true,
                    normalTopColor = DESKTOP_BACKSPACE_TOP_COLOR,
                    normalBottomColor = DESKTOP_BACKSPACE_BOTTOM_COLOR,
                    normalStrokeColor = DESKTOP_BACKSPACE_STROKE_COLOR
                )
            } else {
                it.setAquariumDepthStyle(true)
            }
            it.keyDownSoundEnabled = false
            it.physicalReleaseSoundEnabled = false
            // Global-mode water audio follows a successfully dispatched key action, not raw
            // ACTION_DOWN. Cancelled slides and rejected/empty touches therefore stay silent.
            it.onAcceptedActionFeedback = { InputFeedbacks.rippleSound() }
        }
        configureHeldModifierKeys()
        configureShortcutSpaceKey()
        touchpadView.onMouseMove = { dx, dy ->
            onAction(KeyAction.RemoteMouseMoveAction(dx, dy))
        }
        touchpadView.onMouseButton = { button, down ->
            onAction(KeyAction.RemoteMouseButtonAction(button, down))
        }
        touchpadView.onSystemKey = { keyCode, down ->
            onAction(KeyAction.RemoteSystemKeyAction(keyCode, down))
        }
        InputFeedbacks.prepareRippleSoundAsync()
    }

    /**
     * Keep the six physical-key rows at their designed height when the IME is hosted on a
     * display with a bottom navigation bar. The desktop header is deliberately the flexible
     * region: taking the system inset from its large touchpad is substantially more usable than
     * squeezing every key row or clipping the bottom controls.
     */
    fun setSystemBottomInset(bottomInsetPx: Int) {
        val targetHeight = (
            context.dp(DESKTOP_TOUCHPAD_HEIGHT_DP) - bottomInsetPx.coerceAtLeast(0)
        ).coerceAtLeast(context.dp(DESKTOP_TOUCHPAD_MIN_HEIGHT_DP))
        if (compositionHeader.layoutParams.height == targetHeight) return
        compositionHeader.layoutParams.height = targetHeight
        compositionHeader.requestLayout()
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        // An injected mouse can be positioned over this IME when editor and keyboard share a
        // display. The keyboard must never consume it as a new virtual-pad/key gesture.
        if (event.isFromSource(InputDevice.SOURCE_MOUSE)) return false
        // The header is a real mouse surface, not pond space. Do not mix mouse gestures with
        // aquarium feeding/ripple feedback or play a water sound on every cursor movement.
        if (event.y >= compositionHeader.bottom) {
            handleAquariumTouch(
                event,
                event.x / width.coerceAtLeast(1),
                event.y / height.coerceAtLeast(1)
            )
        }
        // Observation only: key hit testing, gestures, repeat and text input keep their original
        // event stream. The clickable aquarium consumes otherwise-empty pond space.
        return super.dispatchTouchEvent(event)
    }

    fun onExternalPondTouch(event: MotionEvent): Boolean {
        val location = IntArray(2)
        aquariumView.getLocationOnScreen(location)
        handleAquariumTouch(
            event,
            (event.rawX - location[0]) / aquariumView.width.coerceAtLeast(1),
            (event.rawY - location[1]) / aquariumView.height.coerceAtLeast(1)
        )
        return true
    }

    private fun handleAquariumTouch(event: MotionEvent, normalizedX: Float, normalizedY: Float) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                aquariumView.touchDownAt(normalizedX, normalizedY)
            }
            MotionEvent.ACTION_MOVE -> aquariumView.moveTouchTo(normalizedX, normalizedY)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> aquariumView.releaseTouch()
        }
    }

    companion object {
        const val Name = "Desktop"
        private const val DESKTOP_DECK_COLOR = 0xFF061827.toInt()
        private const val DESKTOP_OPERATION_WATER_HEIGHT_DP = 56
        // The full-height desktop window contributes this extra band to pointer travel. The six
        // physical-key rows remain at the proven 2026-08-27 size.
        private const val DESKTOP_TOUCHPAD_HEIGHT_DP = 272
        private const val DESKTOP_TOUCHPAD_MIN_HEIGHT_DP = 180
        // Warm destructive-key palette: visibly distinct from the blue-gray alphanumeric keys,
        // while remaining dark enough for the shared white legend and aquarium background.
        private const val DESKTOP_BACKSPACE_TOP_COLOR = 0xB06E3540.toInt()
        private const val DESKTOP_BACKSPACE_BOTTOM_COLOR = 0x98431E2A.toInt()
        private const val DESKTOP_BACKSPACE_STROKE_COLOR = 0xFFE17882.toInt()

        private val ShortcutModifiers = setOf(KeyState.Ctrl, KeyState.Alt, KeyState.Meta)

        private fun Context.dp(value: Int) =
            (value * resources.displayMetrics.density).roundToInt()

        // Preedit is layered over this transparent composition area.
        private fun createHeader(context: Context) = FrameLayout(context).apply {
            setBackgroundColor(Color.TRANSPARENT)
        }

        private fun createAquariumTransitionOverlay(context: Context) = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            isClickable = false
            isFocusable = false
        }

        private val ShiftedSymbols = mapOf(
            "`" to "~", "1" to "!", "2" to "@", "3" to "#", "4" to "$",
            "5" to "%", "6" to "^", "7" to "&", "8" to "*", "9" to "(",
            "0" to ")", "-" to "_", "=" to "+", "[" to "{", "]" to "}",
            "\\" to "|", ";" to ":", "'" to "\"", "," to "<", "." to ">", "/" to "?"
        )

        private fun characterKey(label: String, width: Float) = KeyDef(
            KeyDef.Appearance.Text(
                displayText = label,
                textSize = 18f,
                percentWidth = width,
                border = KeyDef.Appearance.Border.On
            ),
            setOf(KeyDef.Behavior.Press(KeyAction.FcitxKeyAction(label.lowercase())))
        )

        private fun shiftedSymbolKey(
            primary: String,
            secondary: String,
            width: Float
        ) = KeyDef(
            KeyDef.Appearance.AltText(
                displayText = primary,
                altText = secondary,
                textSize = 17f,
                percentWidth = width,
                variant = KeyDef.Appearance.Variant.Normal,
                border = KeyDef.Appearance.Border.On
            ),
            setOf(KeyDef.Behavior.Press(KeyAction.FcitxKeyAction(primary)))
        )

        private fun languageKey(width: Float) = KeyDef(
            KeyDef.Appearance.Text(
                displayText = "中/英",
                textSize = 15f,
                percentWidth = width,
                variant = KeyDef.Appearance.Variant.Alternative,
                border = KeyDef.Appearance.Border.On,
                viewId = R.id.button_lang
            ),
            setOf(
                KeyDef.Behavior.Press(KeyAction.LangSwitchAction),
                KeyDef.Behavior.LongPress(KeyAction.ShowInputMethodPickerAction)
            )
        )

        // ── Layout: 6 rows, weights match kemi-bt-board globalKeyboardOverlay ──
        val Layout: List<List<KeyDef>> = listOf(
            // Row 0: ESC + F1-F12  (weightSum=13)
            listOf(
                DesktopSymKey("Esc", FcitxKeyMapping.FcitxKey_Escape, 1f / 13f),
                *IntRange(1, 12).map { f ->
                    DesktopSymKey("F$f", FcitxKeyMapping.FcitxKey_F1 + f - 1, 1f / 13f)
                }.toTypedArray()
            ),
            // Row 1: ` 1-0 - = Backspace  (weightSum=15)
            listOf(
                shiftedSymbolKey("`", "~", 1f / 15f),
                shiftedSymbolKey("1", "!", 1f / 15f),
                shiftedSymbolKey("2", "@", 1f / 15f),
                shiftedSymbolKey("3", "#", 1f / 15f),
                shiftedSymbolKey("4", "$", 1f / 15f),
                shiftedSymbolKey("5", "%", 1f / 15f),
                shiftedSymbolKey("6", "^", 1f / 15f),
                shiftedSymbolKey("7", "&", 1f / 15f),
                shiftedSymbolKey("8", "*", 1f / 15f),
                shiftedSymbolKey("9", "(", 1f / 15f),
                shiftedSymbolKey("0", ")", 1f / 15f),
                shiftedSymbolKey("-", "_", 1f / 15f),
                shiftedSymbolKey("=", "+", 1f / 15f),
                DesktopSymKey(
                    "Backspace", FcitxKeyMapping.FcitxKey_BackSpace, 2f / 15f,
                    repeat = true,
                    viewId = R.id.button_backspace,
                    soundEffect = InputFeedbacks.SoundEffect.Delete
                )
            ),
            // Row 2: Tab Q-P [ ] \  (weightSum=15)
            listOf(
                DesktopSymKey("Tab", FcitxKeyMapping.FcitxKey_Tab, 1.5f / 15f),
                *KeyboardLayout.Qwerty.rows[0].map { characterKey(it.uppercase(), 1f / 15f) }.toTypedArray(),
                shiftedSymbolKey("[", "{", 1f / 15f),
                shiftedSymbolKey("]", "}", 1f / 15f),
                shiftedSymbolKey("\\", "|", 1.5f / 15f)
            ),
            // Row 3: Enter lives in the large operation row. Redistribute its former width
            // proportionally across Caps, A-L and punctuation so this row has no dead gap.
            listOf(
                DesktopSymKey("Caps", FcitxKeyMapping.FcitxKey_Caps_Lock, 1.8f / 12.8f),
                *KeyboardLayout.Qwerty.rows[1].map { characterKey(it.uppercase(), 1f / 12.8f) }.toTypedArray(),
                shiftedSymbolKey(";", ":", 1f / 12.8f),
                shiftedSymbolKey("'", "\"", 1f / 12.8f)
            ),
            // Row 4: Shift Z-M , . / ↑ Shift  (weightSum=15). Keep Up full-height instead of
            // squeezing it into half of the bottom row; this begins a familiar inverted-T pad.
            listOf(
                DesktopModifierKey("Shift", 2.2f / 15f),
                *KeyboardLayout.Qwerty.rows[2].map { characterKey(it.uppercase(), 1f / 15f) }.toTypedArray(),
                shiftedSymbolKey(",", "<", 1f / 15f),
                shiftedSymbolKey(".", ">", 1f / 15f),
                // The 1.26/1.40/1.14 split puts ↑ on the exact horizontal center of ↓ in the
                // 18.3-unit bottom row while keeping both Slash and right Shift easy to hit.
                shiftedSymbolKey("/", "?", 1.26f / 15f),
                DesktopSymKey("↑", FcitxKeyMapping.FcitxKey_Up, 1.4f / 15f, repeat = true),
                DesktopModifierKey("Shift", 1.14f / 15f)
            ),
            // Row 5: Ctrl Alt 中/英 ──SPACE── ⌘ ← ↓ →. Each arrow is a full-height 1.5-unit
            // target; the space bar remains the largest key while no desktop control is removed.
            listOf(
                DesktopModifierKey("Ctrl", 2.2f / 18.3f),
                DesktopModifierKey("Alt", 1.6f / 18.3f),
                languageKey(1.6f / 18.3f),
                DesktopSpaceKey(6.8f / 18.3f),
                DesktopModifierKey("\u2318", 1.6f / 18.3f),
                DesktopSymKey("←", FcitxKeyMapping.FcitxKey_Left, 1.5f / 18.3f, repeat = true),
                DesktopSymKey("↓", FcitxKeyMapping.FcitxKey_Down, 1.5f / 18.3f, repeat = true),
                DesktopSymKey("→", FcitxKeyMapping.FcitxKey_Right, 1.5f / 18.3f, repeat = true)
            )
        )

        // Cross-application conventional shortcuts. The target application remains the authority:
        // these labels preview the real modifier+key event that KBoard sends, not an app command.
        private val CtrlShortcutHints: Map<String, Int> = mapOf(
            "A" to R.string.desktop_hint_select_all,
            "B" to R.string.desktop_hint_bold,
            "C" to R.string.desktop_hint_copy,
            "D" to R.string.desktop_hint_bookmark,
            "F" to R.string.desktop_hint_find,
            "G" to R.string.desktop_hint_find_next,
            "H" to R.string.desktop_hint_replace,
            "I" to R.string.desktop_hint_italic,
            "K" to R.string.desktop_hint_insert_link,
            "L" to R.string.desktop_hint_address_bar,
            "N" to R.string.desktop_hint_new_document,
            "O" to R.string.desktop_hint_open,
            "P" to R.string.desktop_hint_print,
            "R" to R.string.desktop_hint_refresh,
            "S" to R.string.desktop_hint_save,
            "T" to R.string.desktop_hint_new_tab,
            "U" to R.string.desktop_hint_underline,
            "V" to R.string.desktop_hint_paste,
            "W" to R.string.desktop_hint_close,
            "X" to R.string.desktop_hint_cut,
            "Y" to R.string.desktop_hint_redo,
            "Z" to R.string.desktop_hint_undo,
            "Tab" to R.string.desktop_hint_next_tab,
            "Backspace" to R.string.desktop_hint_delete_word,
            "←" to R.string.desktop_hint_previous_word,
            "→" to R.string.desktop_hint_next_word,
            "↑" to R.string.desktop_hint_start_of_paragraph,
            "↓" to R.string.desktop_hint_end_of_paragraph,
            " " to R.string.desktop_hint_switch_cn_en,
            "-" to R.string.desktop_hint_zoom_out,
            "=" to R.string.desktop_hint_zoom_in,
            "0" to R.string.desktop_hint_reset_zoom
        )

        private val CtrlShiftShortcutHints: Map<String, Int> = CtrlShortcutHints + mapOf(
            "T" to R.string.desktop_hint_reopen_tab,
            "N" to R.string.desktop_hint_private_window,
            "V" to R.string.desktop_hint_paste_plain_text,
            "S" to R.string.desktop_hint_save_as,
            "Z" to R.string.desktop_hint_redo,
            "Tab" to R.string.desktop_hint_previous_tab,
            "←" to R.string.desktop_hint_select_to_word_start,
            "→" to R.string.desktop_hint_select_to_word_end,
            "↑" to R.string.desktop_hint_select_to_para_start,
            "↓" to R.string.desktop_hint_select_to_para_end
        )

        private val AltShortcutHints: Map<String, Int> = mapOf(
            "Tab" to R.string.desktop_hint_switch_window,
            "F4" to R.string.desktop_hint_close_window,
            "Enter" to R.string.desktop_hint_properties,
            "←" to R.string.desktop_hint_back,
            "→" to R.string.desktop_hint_forward,
            "↑" to R.string.desktop_hint_up_one_level,
            "↓" to R.string.desktop_hint_open_menu,
            " " to R.string.desktop_hint_window_menu
        )

        private val CmdShortcutHints: Map<String, Int> = mapOf(
            "A" to R.string.desktop_hint_select_all,
            "B" to R.string.desktop_hint_bold,
            "C" to R.string.desktop_hint_copy,
            "F" to R.string.desktop_hint_find,
            "H" to R.string.desktop_hint_hide,
            "I" to R.string.desktop_hint_italic,
            "K" to R.string.desktop_hint_insert_link,
            "L" to R.string.desktop_hint_address_bar,
            "M" to R.string.desktop_hint_minimize,
            "N" to R.string.desktop_hint_new_document,
            "O" to R.string.desktop_hint_open,
            "P" to R.string.desktop_hint_print,
            "Q" to R.string.desktop_hint_quit,
            "R" to R.string.desktop_hint_refresh,
            "S" to R.string.desktop_hint_save,
            "T" to R.string.desktop_hint_new_tab,
            "U" to R.string.desktop_hint_underline,
            "V" to R.string.desktop_hint_paste,
            "W" to R.string.desktop_hint_close,
            "X" to R.string.desktop_hint_cut,
            "Z" to R.string.desktop_hint_undo,
            "Tab" to R.string.desktop_hint_switch_app,
            " " to R.string.desktop_hint_system_search,
            "←" to R.string.desktop_hint_start_of_line,
            "→" to R.string.desktop_hint_end_of_line,
            "↑" to R.string.desktop_hint_start_of_document,
            "↓" to R.string.desktop_hint_end_of_document,
            "-" to R.string.desktop_hint_zoom_out,
            "=" to R.string.desktop_hint_zoom_in,
            "0" to R.string.desktop_hint_reset_zoom
        )

        private val CmdShiftShortcutHints: Map<String, Int> = CmdShortcutHints + mapOf(
            "3" to R.string.desktop_hint_fullscreen_screenshot,
            "4" to R.string.desktop_hint_region_screenshot,
            "5" to R.string.desktop_hint_screenshot_tool,
            "T" to R.string.desktop_hint_reopen_tab,
            "N" to R.string.desktop_hint_new_folder,
            "S" to R.string.desktop_hint_save_as,
            "Z" to R.string.desktop_hint_redo,
            "Tab" to R.string.desktop_hint_switch_back,
            "←" to R.string.desktop_hint_select_to_line_start,
            "→" to R.string.desktop_hint_select_to_line_end,
            "↑" to R.string.desktop_hint_select_to_doc_start,
            "↓" to R.string.desktop_hint_select_to_doc_end
        )

        private val ShiftShortcutHints: Map<String, Int> = mapOf(
            "Tab" to R.string.desktop_hint_switch_back,
            "Enter" to R.string.desktop_hint_new_line,
            "F10" to R.string.desktop_hint_context_menu
        )
    }

    // ── Runtime state ──
    private val modifierStates = linkedSetOf<KeyState>()
    private val heldModifierKeys = linkedMapOf<TextKeyView, KeyState>()
    private val textKeys by lazy { allViews.filterIsInstance<TextKeyView>() }
    internal var capsLockEnabled = false
    private var currentImeName: String = ""
    private var currentImeLanguageCode: String = ""
    private var currentImeDisplayName: String = ""

    fun sendEnterFromOperationBar() {
        onAction(KeyAction.SymAction(KeySym(FcitxKeyMapping.FcitxKey_Return)))
    }

    fun sendScreenSwitchFromOperationBar() {
        onAction(KeyAction.ScreenSwitchAction)
    }

    override fun onAction(action: KeyAction, source: KeyActionListener.Source) {
        if (action is KeyAction.SpaceLongPressAction &&
            DesktopKeyPolicy.hasShortcutModifier(modifierStates)
        ) {
            return
        }

        // Ctrl+Space → language switch
        if (action is KeyAction.SymAction &&
            action.sym == KeySym(FcitxKeyMapping.FcitxKey_space) &&
            KeyState.Ctrl in modifierStates
        ) {
            super.onAction(KeyAction.LangSwitchAction, source)
            return
        }

        if (action is KeyAction.SymAction && DesktopKeyPolicy.isRawControl(action.sym.sym)) {
            if (action.sym.sym == FcitxKeyMapping.FcitxKey_Caps_Lock) {
                capsLockEnabled = !capsLockEnabled
                updateModifierKeys()
                updateLetterKeys()
            }
            // 组字引擎未消费时按虚拟键回传，避免桌面控制键只发送按下事件。
            val states = KeyStates(*(modifierStates + KeyState.Virtual).toTypedArray())
            super.onAction(
                KeyAction.DesktopKeyAction(
                    action.sym,
                    states,
                    shortcutChord = DesktopKeyPolicy.hasShortcutModifier(modifierStates)
                ),
                source
            )
            return
        }

        // A desktop chord is not text composition. Send its physical main key through the same
        // InputConnection KeyEvent path as Caps/F-keys so KEMI receives Ctrl/Alt/Command plus the
        // main key. Keep unmodified characters (and Shift-only typing) in Fcitx for Chinese input.
        if (DesktopKeyPolicy.hasShortcutModifier(modifierStates)) {
            val shortcutSym = DesktopKeyPolicy.shortcutKeySym(action)
            shortcutSym?.let { sym ->
                super.onAction(
                    KeyAction.DesktopKeyAction(
                        sym,
                        KeyStates(*modifierStates.toTypedArray()),
                        shortcutChord = true
                    ),
                    source
                )
                return
            }
            if (action is KeyAction.LayoutCharacterAction || source == KeyActionListener.Source.Popup) return
        }

        val shifted = KeyState.Shift in modifierStates
        if (action is KeyAction.LayoutCharacterAction) {
            super.onAction(action.character.action(shifted, capsLockEnabled), source)
            return
        }
        if (keyboardLayout.directText || keyboardLayout.layout == KeyboardLayout.Zhuyin) {
            val text = when (action) {
                is KeyAction.FcitxKeyAction -> if (source == KeyActionListener.Source.Popup) action.act
                    else ShiftedSymbols[action.act]?.takeIf { shifted } ?: action.act
                is KeyAction.SymAction -> " ".takeIf {
                    keyboardLayout.directText && action.sym.sym == FcitxKeyMapping.FcitxKey_space
                }
                else -> null
            }
            if (text != null) {
                super.onAction(KeyAction.CommitAction(text, fromLayout = true), source)
                return
            }
        }

        // In desktop English mode printable keys must behave like a physical keyboard. The
        // proxy editor does not always receive a final commitText when these keys first enter
        // Fcitx, which made visible A-Z/number/symbol keys appear dead in a remote session.
        // Chinese keeps the Fcitx path because its lowercase pinyin preedit and candidates are
        // intentional; Caps Lock overrides it so uppercase letters bypass Fcitx like a physical
        // keyboard instead of re-entering pinyin composition. Ctrl+Space stays the shortcut.
        if (currentImeName !in setOf("anthy", "hangul", "chewing") &&
            DesktopKeyPolicy.shouldSendPrintableDirectly(isChineseInputMethodActive(), capsLockEnabled)
        ) {
            val physicalSym = when (action) {
                is KeyAction.FcitxKeyAction -> DesktopKeyPolicy.shortcutKeySym(action.act)
                is KeyAction.SymAction -> action.sym.takeIf {
                    it.sym == FcitxKeyMapping.FcitxKey_space
                }
                else -> null
            }
            if (physicalSym != null) {
                val physicalStates = modifierStates.toMutableSet().apply {
                    if (capsLockEnabled) add(KeyState.CapsLock)
                }
                super.onAction(
                    KeyAction.DesktopKeyAction(
                        physicalSym,
                        KeyStates(*physicalStates.toTypedArray()),
                        shortcutChord = true
                    ),
                    source
                )
                return
            }
        }

        val states = if (modifierStates.any { it in ShortcutModifiers }) {
            KeyStates(*modifierStates.toTypedArray())
        } else {
            KeyStates(*(modifierStates + KeyState.Virtual).toTypedArray())
        }
        val transformed = when (action) {
            is KeyAction.FcitxKeyAction -> {
                val label = ShiftedSymbols[action.act]?.takeIf { shifted }
                    ?: DesktopKeyPolicy.applyLetterCase(
                        action.act,
                        shifted,
                        capsLockEnabled && currentImeName !in setOf("hangul", "chewing")
                    )
                action.copy(act = label, states = states)
            }
            is KeyAction.SymAction -> action.copy(states = states)
            else -> action
        }
        super.onAction(transformed, source)
    }

    override fun onAttach() {
        super.onAttach()
        // The aquarium is the only continuously changing layer. Keep the six static physical-key
        // rows cached so its 24 Hz frames do not rasterize every rounded key again.
        setKeyRowLayerCaching(true)
        releaseHeldModifierKeys()
        heldModifierKeys.clear()
        modifierStates.clear()
        updateModifierKeys()
        updateShortcutHints()
        updateLetterKeys()
        updateSpaceLanguageLabel()
        aquariumView.activate()
        InputFeedbacks.prepareRippleSoundAsync()
    }

    override fun onDetach() {
        // A layout/window transition can happen while a finger is still down. Forward every
        // outstanding UP before clearing the visuals so the remote host cannot retain Ctrl/⌘.
        releaseHeldModifierKeys()
        heldModifierKeys.clear()
        modifierStates.clear()
        updateModifierKeys()
        updateShortcutHints()
        touchpadView.releaseInputState()
        aquariumView.deactivate()
        // Hidden desktop keyboards must not retain six full-width GPU layer textures.
        setKeyRowLayerCaching(false)
        super.onDetach()
    }

    override fun dispose() {
        setKeyRowLayerCaching(false)
        touchpadView.dispose()
        super.dispose()
    }

    fun onImeWindowShown() {
        aquariumView.activate()
    }

    fun onImeWindowHidden() {
        aquariumView.deactivate()
    }

    override fun onInputMethodUpdate(ime: InputMethodEntry) {
        currentImeName = ime.uniqueName
        currentImeLanguageCode = ime.languageCode
        currentImeDisplayName = NameLocalization.imeName(ime.displayName)
        updateSpaceLanguageLabel()
    }

    private fun updateSpaceLanguageLabel() {
        val langLabel = currentImeDisplayName.ifEmpty { "English" }
        findViewById<View>(R.id.button_space)?.let { space ->
            (space as? TextKeyView)?.mainText?.setLayoutStableText(langLabel)
        }
        findViewById<TextKeyView>(R.id.button_lang)?.let { languageKey ->
            val label = currentImeLanguageCode.substringBefore('_').substringBefore('-').uppercase()
            languageKey.mainText.setLayoutStableText(label.ifEmpty { "EN" })
            languageKey.contentDescription = context.getString(R.string.choose_input_method)
        }
    }

    override fun onPopupAction(action: PopupAction) {
        if (action is PopupAction.ShowKeyboardAction && action.keyboard is KeyDef.Popup.Keyboard.Explicit &&
            (KeyState.Shift in modifierStates).xor(capsLockEnabled)
        ) {
            super.onPopupAction(action.copy(keyboard = KeyDef.Popup.Keyboard.Explicit(
                action.keyboard.items.map { it.uppercase() }.toTypedArray()
            )))
        } else super.onPopupAction(action)
    }

    private fun isChineseInputMethodActive(): Boolean =
        currentImeLanguageCode.startsWith("zh", ignoreCase = true) ||
            currentImeName.contains("pinyin", ignoreCase = true) ||
            currentImeName.contains("chinese", ignoreCase = true) ||
            currentImeName.contains("shuangpin", ignoreCase = true) ||
            currentImeName.contains("wubi", ignoreCase = true) ||
            currentImeName.contains("cangjie", ignoreCase = true) ||
            currentImeName.contains("zh", ignoreCase = true)

    private fun updateModifierKeys() {
        textKeys.forEach { key ->
            val label = (key.def as? KeyDef.Appearance.Text)?.displayText ?: return@forEach
            if (label == "Caps") {
                key.isSelected = capsLockEnabled
                return@forEach
            }
            val state = when (label) {
                "Ctrl" -> KeyState.Ctrl
                "Alt" -> KeyState.Alt
                "\u2318" -> KeyState.Meta   // ⌘
                "Shift" -> KeyState.Shift
                else -> return@forEach
            }
            key.isSelected = state in modifierStates
        }
    }

    private fun configureHeldModifierKeys() {
        // This is called from the constructor init block. Do not access the textKeys lazy
        // delegate here: Kotlin initializes that property later in source order.
        allViews.filterIsInstance<TextKeyView>().forEach { key ->
            val state = modifierStateFor(key) ?: return@forEach
            key.onGestureListener = OnGestureListener { _, event ->
                when (event.type) {
                    GestureType.Down -> {
                        if (key !in heldModifierKeys) {
                            val stateAlreadyHeld = state in heldModifierKeys.values
                            heldModifierKeys[key] = state
                            // The layout contains two Shift keys. The second physical touch must
                            // not create a duplicate Android modifier DOWN.
                            if (!stateAlreadyHeld) {
                                onAction(KeyAction.ModifierStateAction(state, down = true))
                                key.notifyAcceptedAction()
                            }
                        }
                    }
                    GestureType.Up -> {
                        val removed = heldModifierKeys.remove(key)
                        // Keep Shift down until the final held Shift key is released. ACTION_CANCEL
                        // is normalized to Up by CustomGestureView and follows this same path.
                        if (removed != null && state !in heldModifierKeys.values) {
                            onAction(KeyAction.ModifierStateAction(state, down = false))
                        }
                    }
                    GestureType.Move -> return@OnGestureListener false
                }
                modifierStates.clear()
                modifierStates.addAll(heldModifierKeys.values)
                updateModifierKeys()
                updateShortcutHints()
                updateLetterKeys()
                // Modifier observation must not consume the touch; CustomGestureView still owns
                // pressed visuals, sound and multi-pointer dispatch.
                false
            }
        }
    }

    /**
     * Dispatch shortcut-space on touch-down while its modifier is still physically held.
     * Space normally clicks on touch-up, which can race the final modifier release in a
     * multi-pointer stream and leave Command+Space inside the local Chinese IME.
     */
    private fun configureShortcutSpaceKey() {
        val key = findViewById<KeyView>(R.id.button_space) ?: return
        val previous = key.onGestureListener ?: OnGestureListener.Empty
        key.onGestureListener = OnGestureListener { view, event ->
            val shortcutDown = event.type == GestureType.Down &&
                DesktopKeyPolicy.hasShortcutModifier(modifierStates)
            if (shortcutDown) {
                onAction(
                    KeyAction.DesktopKeyAction(
                        KeySym(FcitxKeyMapping.FcitxKey_space),
                        KeyStates(*modifierStates.toTypedArray()),
                        shortcutChord = true
                    )
                )
            }
            shortcutDown || previous.onGesture(view, event)
        }
    }

    private fun releaseHeldModifierKeys() {
        heldModifierKeys.values.toSet().forEach { state ->
            onAction(KeyAction.ModifierStateAction(state, down = false))
        }
    }

    private fun modifierStateFor(key: TextKeyView): KeyState? =
        when ((key.def as? KeyDef.Appearance.Text)?.displayText) {
            "Ctrl" -> KeyState.Ctrl
            "Alt" -> KeyState.Alt
            "\u2318" -> KeyState.Meta
            "Shift" -> KeyState.Shift
            else -> null
        }

    private fun updateShortcutHints() {
        val hints = when {
            KeyState.Ctrl in modifierStates && KeyState.Shift in modifierStates ->
                CtrlShiftShortcutHints
            KeyState.Meta in modifierStates && KeyState.Shift in modifierStates ->
                CmdShiftShortcutHints
            KeyState.Ctrl in modifierStates -> CtrlShortcutHints
            KeyState.Meta in modifierStates -> CmdShortcutHints
            KeyState.Alt in modifierStates -> AltShortcutHints
            KeyState.Shift in modifierStates -> ShiftShortcutHints
            else -> emptyMap()
        }
        textKeys.forEach { key ->
            val label = (key.def as? KeyDef.Appearance.Text)?.displayText.orEmpty()
            // The desktop space reserves "English" as stable measure text, but the shortcut
            // table deliberately uses a single blank as the semantic space-key identifier.
            val semanticLabel = when {
                key.id == R.id.button_space -> " "
                key.def is LayoutCharacterAppearance -> key.def.character.shortcutKey?.uppercase().orEmpty()
                else -> label
            }
            key.setShortcutHint(hints[semanticLabel]?.let { context.getString(it) })
        }
    }

    private fun updateLetterKeys() {
        textKeys.forEach { key ->
            val appearance = key.def as? KeyDef.Appearance.Text ?: return@forEach
            if (appearance is LayoutCharacterAppearance) {
                key.mainText.text = appearance.character.display(
                    KeyState.Shift in modifierStates, capsLockEnabled
                ).toString()
                return@forEach
            }
            val label = appearance.displayText
            if (label.length == 1 && label[0].isLetter()) {
                key.mainText.text = label.uppercase()
            }
        }
    }

    fun firstRowTopOnScreen(): Int? {
        if (!isLaidOut) return null
        val location = IntArray(2)
        getLocationOnScreen(location)
        return location[1] + compositionHeader.bottom
    }

    fun operationButtonCentersOnScreen(): Pair<Int, Int>? {
        if (!isLaidOut) return null
        val option = textKeys.firstOrNull { key ->
            (key.def as? KeyDef.Appearance.Text)?.displayText == "Alt"
        } ?: return null
        val command = textKeys.firstOrNull { key ->
            (key.def as? KeyDef.Appearance.Text)?.displayText == "\u2318"
        } ?: return null
        fun View.centerXOnScreen(): Int {
            val location = IntArray(2)
            getLocationOnScreen(location)
            return location[0] + width / 2
        }
        return option.centerXOnScreen() to command.centerXOnScreen()
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        // ConstraintLayout respects the key-row bottom padding, but the pond must cover it.
        // GLSurfaceView uses an independent compositor surface on this Android 12 build. Keep
        // that surface physically below the mouse header so it cannot cover the touchpad Canvas.
        val pondTop = compositionHeader.bottom.coerceIn(0, bottom - top)
        aquariumView.layout(0, pondTop, right - left, bottom - top)
        aquariumTransitionOverlay.layout(0, pondTop, right - left, bottom - top)
        // The aquarium and its transition overlay are inserted at indices 0 and 1, so the
        // existing header and key rows already stay above them. Calling bringToFront() from
        // onLayout() asks ConstraintLayout for another layout while it is still laying out,
        // producing a permanent requestLayout loop on the Android 12 dual-screen build.
    }

}
