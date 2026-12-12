/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.input.keyboard

import org.fcitx.fcitx5.android.core.InputMethodEntry
import org.fcitx.fcitx5.android.core.ScancodeMapping

internal data class LayoutCharacter(
    val label: Char,
    val shortcutKey: Char?,
    val engineKey: Char? = null,
    val shiftedLabel: Char = label.uppercaseChar()
) {
    val hasLetterCase: Boolean
        get() = engineKey == null && label.isLowerCase() && shiftedLabel.isUpperCase()

    fun display(shift: Boolean, capsLock: Boolean): Char =
        if (shift.xor(capsLock && hasLetterCase)) shiftedLabel else label

    fun action(shift: Boolean, capsLock: Boolean, directText: Boolean = true): KeyAction {
        val key = when {
            engineKey == null -> display(shift, capsLock)
            shift && label != shiftedLabel -> engineKey.uppercaseChar()
            else -> engineKey
        }
        if (engineKey == null && directText) return KeyAction.CommitAction(key.toString(), fromLayout = true)
        // 扫描码表以大写拉丁字母为索引，组字引擎收到的字符仍保留原有大小写。
        return KeyAction.FcitxKeyAction(key.toString(), ScancodeMapping.charToScancode(key.uppercaseChar()))
    }
}

internal enum class KeyboardLayout(val rows: List<String>) {
    Qwerty(listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")),
    Azerty(listOf("azertyuiop", "qsdfghjklm", "wxcvbn")),
    Qwertz(listOf("qwertzuiopü", "asdfghjklöä", "yxcvbnmß")),
    Zhuyin(listOf("ㄆㄊㄍㄐㄔㄗㄧㄛㄟㄣ", "ㄇㄋㄎㄑㄕㄘㄨㄜㄠㄤ", "ㄈㄌㄏㄒㄖㄙㄩㄝㄡㄥ")),
    Dubeolsik(listOf("ㅂㅈㄷㄱㅅㅛㅕㅑㅐㅔ", "ㅁㄴㅇㄹㅎㅗㅓㅏㅣ", "ㅋㅌㅊㅍㅠㅜㅡ")),
    Jcuken(listOf("йцукенгшщзхъ", "фывапролджэ", "ячсмитьбю")),
    Arabic(listOf("ضصثقفغعهخحج", "شسيبلاتنمكط", "ذئءؤرىةوزظد"));

    val numberRow: List<LayoutCharacter>
        get() = if (this == Zhuyin) {
            "ㄅㄉˇˋㄓˊ˙ㄚㄞㄢㄦ".zip("1234567890-") { label, key ->
                LayoutCharacter(label, key, key)
            }
        } else {
            emptyList()
        }

    fun characters(row: Int): List<LayoutCharacter> {
        val physicalKeys = when (row) {
            0 -> "qwertyuiop[]"
            1 -> "asdfghjkl;'"
            else -> "zxcvbnm,./\\"
        }
        val characters = rows[row].mapIndexed { index, label ->
            val physicalKey = physicalKeys[index]
            when (this) {
                Zhuyin -> LayoutCharacter(label, physicalKey, physicalKey)
                Dubeolsik -> LayoutCharacter(
                    label, physicalKey, physicalKey,
                    if (row == 0) "ㅃㅉㄸㄲㅆㅛㅕㅑㅒㅖ"[index] else label
                )
                Arabic -> LayoutCharacter(label, physicalKey, shiftedLabel = arabicShift[label] ?: label)
                Jcuken -> LayoutCharacter(label, physicalKey)
                else -> LayoutCharacter(
                    label, if (label in 'a'..'z') label else physicalKey,
                    shiftedLabel = if (label == 'ß') 'ẞ' else label.uppercaseChar()
                )
            }
        }
        return if (this == Jcuken && row == 0) listOf(LayoutCharacter('ё', '`')) + characters
        else characters
    }

    companion object {
        private val arabicShift = mapOf(
            'ا' to 'أ', 'ى' to 'آ', 'ي' to 'إ', 'و' to 'ؤ', 'ه' to 'ة', 'ئ' to 'ء',
            'ض' to 'َ', 'ص' to 'ً', 'ث' to 'ُ', 'ق' to 'ٌ', 'ش' to 'ِ', 'س' to 'ٍ',
            'ذ' to 'ّ', 'ء' to 'ْ'
        )
    }
}

internal data class KeyboardLayoutProfile(
    val layout: KeyboardLayout,
    val language: String = "",
    val useCharacterKeys: Boolean = layout != KeyboardLayout.Qwerty
) {
    val directText: Boolean
        get() = useCharacterKeys && layout != KeyboardLayout.Zhuyin && layout != KeyboardLayout.Dubeolsik

    private fun key(
        character: LayoutCharacter,
        width: Float,
        textSize: Float,
        desktop: Boolean,
        swipeDigit: String? = null
    ): KeyDef {
        val appearance = if (swipeDigit == null) {
            LayoutCharacterText(character, width, textSize, desktop)
        } else {
            LayoutCharacterWithDigit(character, swipeDigit, width, textSize)
        }
        val alternatives = if (directText) {
            val shifted = listOf(character.shiftedLabel.toString()).filter { it != character.label.toString() }
            when (layout) {
                KeyboardLayout.Arabic -> arabicAlternatives[character.label] ?: shifted
                KeyboardLayout.Jcuken -> shifted
                else -> latinAlternatives[language]?.get(character.label).orEmpty()
            }
        } else {
            emptyList()
        }
        val popup = buildList {
            val label = character.label.toString()
            if (swipeDigit != null) add(KeyDef.Popup.AltPreview(label, swipeDigit))
            else if (!desktop) add(KeyDef.Popup.Preview(label))
            val popupItems = listOfNotNull(swipeDigit) + alternatives
            if (popupItems.isNotEmpty()) add(KeyDef.Popup.Keyboard.Explicit(popupItems.toTypedArray()))
        }
        val behaviors = buildSet {
            add(KeyDef.Behavior.Press(KeyAction.LayoutCharacterAction(character)))
            if (swipeDigit != null) add(KeyDef.Behavior.Swipe(KeyAction.FcitxKeyAction(swipeDigit)))
        }
        return KeyDef(appearance, behaviors, popup.toTypedArray())
    }

    fun applyTo(
        template: List<List<KeyDef>>,
        firstLetterRow: Int,
        leadingKeys: List<Int>,
        desktop: Boolean = false,
        floating: Boolean = false
    ): List<List<KeyDef>> {
        if (!useCharacterKeys) return template
        val textSize = if (desktop) 18f else if (floating) 22f else 28f
        val rows = template.toMutableList()
        for (index in KeyboardLayout.Qwerty.rows.indices) {
            val rowIndex = firstLetterRow + index
            val start = leadingKeys[index]
            val end = start + KeyboardLayout.Qwerty.rows[index].length
            val original = template[rowIndex]
            val width = original.subList(start, end).sumOf { it.appearance.percentWidth.toDouble() }.toFloat()
            val extra = when {
                index != 2 -> emptyList()
                layout == KeyboardLayout.Arabic -> listOf(
                    LayoutCharacter('،', null, shiftedLabel = '؛'), LayoutCharacter('؟', null)
                )
                language == "es" -> listOf(LayoutCharacter('¡', null), LayoutCharacter('¿', null))
                else -> emptyList()
            }
            val characters = layout.characters(index) + extra
            val keys = characters.mapIndexed { column, character ->
                val swipeDigit = if (!desktop && language.isNotEmpty() && index == 0 && start + column < end) {
                    (original[start + column] as? AlphabetKey)?.punctuation
                } else null
                key(character, width / characters.size, textSize, desktop, swipeDigit)
            }
            rows[rowIndex] = original.take(start) + keys + original.drop(end)
        }

        if (layout == KeyboardLayout.Zhuyin) {
            val numberRow = layout.numberRow
            if (desktop) {
                val original = rows[1]
                val end = 1 + numberRow.size
                val width = original.subList(1, end).sumOf { it.appearance.percentWidth.toDouble() }.toFloat()
                rows[1] = original.take(1) + numberRow.map { key(it, width / numberRow.size, textSize, true) } +
                    original.drop(end)
            } else {
                rows.add(firstLetterRow, numberRow.map { key(it, 1f / numberRow.size, textSize, false) })
            }
        }
        return rows
    }

    companion object {
        val Legacy = KeyboardLayoutProfile(KeyboardLayout.Qwerty)

        private val arabicAlternatives = mapOf(
            'ا' to listOf("أ", "إ", "آ"),
            'ي' to listOf("ى", "ئ", "إ"),
            'و' to listOf("ؤ"),
            'ت' to listOf("ة"),
            '،' to listOf("؛")
        )

        private val latinAlternatives = mapOf(
            "it" to mapOf('a' to listOf("à"), 'e' to listOf("è", "é"), 'i' to listOf("ì"),
                'o' to listOf("ò"), 'u' to listOf("ù")),
            "es" to mapOf('a' to listOf("á"), 'e' to listOf("é"), 'i' to listOf("í"),
                'o' to listOf("ó"), 'u' to listOf("ú", "ü"), 'n' to listOf("ñ")),
            "pt" to mapOf('a' to listOf("á", "à", "â", "ã"), 'e' to listOf("é", "ê"),
                'i' to listOf("í"), 'o' to listOf("ó", "ô", "õ"), 'u' to listOf("ú"),
                'c' to listOf("ç")),
            "fr" to mapOf('a' to listOf("à", "â", "æ"), 'c' to listOf("ç"),
                'e' to listOf("é", "è", "ê", "ë"), 'i' to listOf("î", "ï"),
                'o' to listOf("ô", "œ"), 'u' to listOf("ù", "û", "ü"), 'y' to listOf("ÿ"))
        )

        fun resolve(ime: InputMethodEntry, engineLayout: String? = null): KeyboardLayoutProfile =
            when (ime.uniqueName) {
                "keyboard-fr" -> KeyboardLayoutProfile(KeyboardLayout.Azerty, "fr")
                "keyboard-de" -> KeyboardLayoutProfile(KeyboardLayout.Qwertz, "de")
                "keyboard-it", "keyboard-es", "keyboard-pt" ->
                    KeyboardLayoutProfile(KeyboardLayout.Qwerty, ime.uniqueName.removePrefix("keyboard-"), useCharacterKeys = true)
                "keyboard-ru" -> KeyboardLayoutProfile(KeyboardLayout.Jcuken)
                "keyboard-ar" -> KeyboardLayoutProfile(KeyboardLayout.Arabic)
                "chewing" -> if (engineLayout == "Default Keyboard") {
                    KeyboardLayoutProfile(KeyboardLayout.Zhuyin)
                } else Legacy
                "hangul" -> if (engineLayout == "Dubeolsik") {
                    KeyboardLayoutProfile(KeyboardLayout.Dubeolsik)
                } else Legacy
                else -> Legacy
            }
    }
}

internal interface LayoutCharacterAppearance {
    val character: LayoutCharacter
}

private class LayoutCharacterText(
    override val character: LayoutCharacter,
    width: Float,
    textSize: Float,
    desktop: Boolean
) : KeyDef.Appearance.Text(
    displayText = character.label.toString(),
    textSize = textSize,
    percentWidth = width,
    border = if (desktop) KeyDef.Appearance.Border.On else KeyDef.Appearance.Border.Default
), LayoutCharacterAppearance

private class LayoutCharacterWithDigit(
    override val character: LayoutCharacter,
    digit: String,
    width: Float,
    textSize: Float
) : KeyDef.Appearance.AltText(
    displayText = character.label.toString(),
    altText = digit,
    textSize = textSize,
    percentWidth = width
), LayoutCharacterAppearance
