/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.input.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.view.View
import androidx.annotation.Keep
import androidx.core.view.allViews
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.core.FcitxKeyMapping
import org.fcitx.fcitx5.android.core.InputMethodEntry
import org.fcitx.fcitx5.android.core.KeyState
import org.fcitx.fcitx5.android.core.KeyStates
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.data.prefs.ManagedPreference
import org.fcitx.fcitx5.android.data.theme.Theme
import org.fcitx.fcitx5.android.input.picker.PickerWindow
import org.fcitx.fcitx5.android.input.popup.PopupAction
import org.fcitx.fcitx5.android.utils.NameLocalization
import splitties.views.imageResource

@SuppressLint("ViewConstructor")
class TextKeyboard(
    context: Context,
    theme: Theme,
    layout: List<List<KeyDef>> = Layout,
    private val alwaysShowLanguageKey: Boolean = false,
    private val directText: Boolean = false,
    private val literalPunctuation: Boolean = false
) : BaseKeyboard(context, theme, layout) {

    enum class CapsState { None, Once, Lock }

    companion object {
        const val Name = "Text"
        const val FloatingName = "FloatingText"

        val Layout: List<List<KeyDef>> = listOf(
            listOf(
                TabKey(0.1f),
                *KeyboardLayout.Qwerty.rows[0].mapIndexed { index, letter ->
                    AlphabetKey(letter.uppercase(), "1234567890"[index].toString(), 0.08f)
                }.toTypedArray(),
                BackspaceKey(0.1f)
            ),
            listOf(
                CapsLockKey(0.12f),
                *KeyboardLayout.Qwerty.rows[1].map { letter ->
                    PlainAlphabetKey(letter.uppercase(), 0.081f)
                }.toTypedArray(),
                MainReturnKey(0.151f)
            ),
            listOf(
                CapsKey(0.16f),
                *KeyboardLayout.Qwerty.rows[2].map { letter ->
                    PlainAlphabetKey(letter.uppercase(), 0.08f)
                }.toTypedArray(),
                CommaKey(0.08f, KeyDef.Appearance.Variant.Normal),
                SymbolKey(".", 0.08f),
                SymbolKey("'", 0.08f),
                SpacerKey(0.04f)
            ),
            listOf(
                LayoutSwitchKey("?123", PickerWindow.Key.Symbol.name, 0.08f),
                ImagePickerSwitchKey(
                    R.drawable.ic_baseline_tag_faces_24,
                    PickerWindow.Key.Emoji,
                    0.08f,
                    KeyDef.Appearance.Variant.Alternative
                ),
                LanguageKey(0.08f),
                SpaceKey(),
                CursorKey(
                    R.drawable.ic_baseline_keyboard_arrow_left_24,
                    FcitxKeyMapping.FcitxKey_Left
                ),
                CursorKey(
                    R.drawable.ic_baseline_keyboard_arrow_right_24,
                    FcitxKeyMapping.FcitxKey_Right
                ),
                ScreenSwitchKey(0.08f)
            )
        )

        val FloatingLayout: List<List<KeyDef>> = listOf(
            listOf(
                *KeyboardLayout.Qwerty.rows[0].mapIndexed { index, letter ->
                    AlphabetKey(letter.uppercase(), "1234567890"[index].toString(), 0.1f, textSize = 22f)
                }.toTypedArray()
            ),
            listOf(
                SpacerKey(0.05f),
                *KeyboardLayout.Qwerty.rows[1].map { letter ->
                    PlainAlphabetKey(letter.uppercase(), 0.1f, textSize = 22f)
                }.toTypedArray(),
                SpacerKey(0.05f)
            ),
            listOf(
                CapsKey(0.13f),
                *KeyboardLayout.Qwerty.rows[2].map { letter ->
                    PlainAlphabetKey(letter.uppercase(), 0.1f, textSize = 22f)
                }.toTypedArray(),
                BackspaceKey(0.17f)
            ),
            listOf(
                ImagePickerSwitchKey(
                    R.drawable.ic_baseline_tag_faces_24,
                    PickerWindow.Key.Emoji,
                    0.14f,
                    KeyDef.Appearance.Variant.Alternative
                ),
                LanguageKey(0.14f),
                SpaceKey(),
                LayoutSwitchKey(
                    "?123", PickerWindow.Key.Symbol.name, 0.14f,
                    border = KeyDef.Appearance.Border.Special,
                    viewId = R.id.button_punctuation
                ),
                ScreenSwitchKey(0.14f),
                ReturnKey(0.14f)
            )
        )
    }

    val caps: ImageKeyView by lazy { findViewById(R.id.button_caps) }
    val backspace: ImageKeyView by lazy { findViewById(R.id.button_backspace) }
    val quickphrase: ImageKeyView by lazy { findViewById(R.id.button_quickphrase) }
    private val lang: ImageKeyView? by lazy { findViewById(R.id.button_lang) }
    val space: TextKeyView by lazy { findViewById(R.id.button_space) }
    val `return`: ImageKeyView by lazy { findViewById(R.id.button_return) }

    private val showLangSwitchKey = AppPrefs.getInstance().keyboard.showLangSwitchKey

    @Keep
    private val showLangSwitchKeyListener = ManagedPreference.OnChangeListener<Boolean> { _, v ->
        updateLangSwitchKey(v)
    }

    private val keepLettersUppercase by AppPrefs.getInstance().keyboard.keepLettersUppercase

    init {
        updateLangSwitchKey(showLangSwitchKey.getValue())
        showLangSwitchKey.registerOnChangeListener(showLangSwitchKeyListener)
    }

    override fun dispose() {
        showLangSwitchKey.unregisterOnChangeListener(showLangSwitchKeyListener)
        super.dispose()
    }

    private val textKeys: List<TextKeyView> by lazy {
        allViews.filterIsInstance(TextKeyView::class.java).toList()
    }

    private var capsState: CapsState = CapsState.None

    private fun transformAlphabet(c: String): String {
        return when (capsState) {
            CapsState.None -> c.lowercase()
            else -> c.uppercase()
        }
    }

    private var punctuationMapping: Map<String, String> = mapOf()
    private fun transformPunctuation(p: String) = punctuationMapping.getOrDefault(p, p)

    override fun onAction(action: KeyAction, source: KeyActionListener.Source) {
        var transformed = action
        when (action) {
            is KeyAction.LayoutCharacterAction -> {
                transformed = action.character.action(capsState == CapsState.Once, capsState == CapsState.Lock, directText)
                if (capsState == CapsState.Once) switchCapsState()
            }
            is KeyAction.FcitxKeyAction -> {
                transformed = when {
                    directText || literalPunctuation -> {
                        val text = if (literalPunctuation) transformPunctuation(action.act) else action.act
                        KeyAction.CommitAction(text, fromLayout = true)
                    }
                    source == KeyActionListener.Source.Popup -> action
                    capsState == CapsState.None -> action.copy(act = action.act.lowercase())
                    else -> action.copy(
                        act = action.act.uppercase(),
                        states = KeyStates(KeyState.Virtual, if (capsState == CapsState.Once) KeyState.Shift else KeyState.CapsLock)
                    )
                }
                if (capsState == CapsState.Once) switchCapsState()
            }
            is KeyAction.CapsAction -> switchCapsState(action.lock)
            else -> {}
        }
        super.onAction(transformed, source)
    }

    override fun onAttach() {
        capsState = CapsState.None
        updateCapsButtonIcon()
        updateAlphabetKeys()
    }

    override fun onReturnDrawableUpdate(returnDrawable: Int) {
        if (`return`.def.variant != KeyDef.Appearance.Variant.Alternative) {
            `return`.img.imageResource = returnDrawable
        }
    }

    override fun onPunctuationUpdate(mapping: Map<String, String>) {
        punctuationMapping = mapping
        updatePunctuationKeys()
    }

    override fun onInputMethodUpdate(ime: InputMethodEntry) {
        space.mainText.text = buildString {
            append(NameLocalization.imeName(ime.displayName))
            ime.subMode.run { label.ifEmpty { name.ifEmpty { null } } }?.let { append(" ($it)") }
        }
        if (capsState != CapsState.None) {
            switchCapsState()
        }
    }

    private fun transformPopupPreview(viewId: Int, c: String): String {
        if (c.length != 1) return c
        // 韩文双辅音、阿文变体和德语大写 ẞ 均须按键位定义预览，滑动数字保留原值。
        val appearance = findViewById<KeyView>(viewId)?.def as? LayoutCharacterAppearance
        if (appearance != null) {
            val character = appearance.character
            return if (character.label == c[0]) {
                character.display(capsState == CapsState.Once, capsState == CapsState.Lock).toString()
            } else c
        }
        if (directText) return c
        if (c[0].isLetter()) return transformAlphabet(c)
        return transformPunctuation(c)
    }

    override fun onPopupAction(action: PopupAction) {
        val newAction = when (action) {
            is PopupAction.PreviewAction -> action.copy(content = transformPopupPreview(action.viewId, action.content))
            is PopupAction.PreviewUpdateAction -> action.copy(content = transformPopupPreview(action.viewId, action.content))
            is PopupAction.ShowKeyboardAction -> {
                when (action.keyboard) {
                    is KeyDef.Popup.Keyboard.Preset -> {
                        val label = action.keyboard.label
                        if (label.length == 1 && label[0].isLetter())
                            action.copy(
                                keyboard = action.keyboard.copy(label = transformAlphabet(label))
                            )
                        else action
                    }
                    is KeyDef.Popup.Keyboard.Explicit -> {
                        if (capsState != CapsState.None) {
                            action.copy(keyboard = KeyDef.Popup.Keyboard.Explicit(
                                action.keyboard.items.map { it.uppercase() }.toTypedArray()
                            ))
                        } else action
                    }
                }
            }
            else -> action
        }
        super.onPopupAction(newAction)
    }

    private fun switchCapsState(lock: Boolean = false) {
        capsState =
            if (lock) {
                when (capsState) {
                    CapsState.Lock -> CapsState.None
                    else -> CapsState.Lock
                }
            } else {
                when (capsState) {
                    CapsState.None -> CapsState.Once
                    else -> CapsState.None
                }
            }
        updateCapsButtonIcon()
        updateAlphabetKeys()
    }

    private fun updateCapsButtonIcon() {
        caps.img.apply {
            imageResource = when (capsState) {
                CapsState.None -> R.drawable.ic_capslock_none
                CapsState.Once -> R.drawable.ic_capslock_once
                CapsState.Lock -> R.drawable.ic_capslock_lock
            }
        }
    }

    private fun updateLangSwitchKey(visible: Boolean) {
        lang?.visibility = if (alwaysShowLanguageKey || visible) View.VISIBLE else View.GONE
    }

    private fun updateAlphabetKeys() {
        textKeys.forEach {
            val appearance = it.def as? KeyDef.Appearance.Text ?: return@forEach
            if (appearance is LayoutCharacterAppearance) {
                val character = appearance.character
                it.mainText.text = if (keepLettersUppercase && character.hasLetterCase) {
                    character.shiftedLabel.toString()
                } else {
                    character.display(capsState == CapsState.Once, capsState == CapsState.Lock).toString()
                }
                return@forEach
            }
            it.mainText.text = appearance.displayText.let { str ->
                if (str.length != 1 || !str[0].isLetter()) return@forEach
                if (keepLettersUppercase) str.uppercase() else transformAlphabet(str)
            }
        }
    }

    private fun updatePunctuationKeys() {
        if (directText) return
        textKeys.forEach {
            if (it.def is LayoutCharacterAppearance) return@forEach
            if (it is AltTextKeyView) {
                it.def as KeyDef.Appearance.AltText
                it.altText.text = transformPunctuation(it.def.altText)
            } else {
                it.def as KeyDef.Appearance.Text
                it.mainText.text = it.def.displayText.let { str ->
                    if (str.isEmpty() || str[0].run { isLetter() || isWhitespace() }) return@forEach
                    transformPunctuation(str)
                }
            }
        }
    }

}
