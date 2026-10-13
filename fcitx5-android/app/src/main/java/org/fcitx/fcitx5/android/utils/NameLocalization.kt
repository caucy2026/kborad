/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.utils

import android.os.Build
import java.util.Locale

/**
 * Maps Fcitx internal English names to localized display names for the device UI.
 *
 * The display text for input methods/addons is content produced by the Fcitx engine
 * (English canonical names), so it does not come from Android string resources. These
 * lookups translate the canonical name into the current UI language so that an English
 * system shows English input method names, a Chinese system shows Chinese names, etc.
 *
 * Unknown names fall back to the raw canonical name (usually English), which keeps
 * overseas builds free of hard-coded Chinese in English UI.
 */
object NameLocalization {

    private val imeNameMapZh = mapOf(
        "Pinyin" to "拼音",
        "Shuangpin" to "双拼",
        "Wubi" to "五笔",
        "Wubi Pinyin" to "五笔拼音",
        "Dianbaoma" to "电报码",
        "Ziranma" to "自然码",
        "Chewing" to "注音",
        "Anthy" to "日文",
        "Hangul" to "韩文",
        "Keyboard" to "键盘",
        "Keyboard-English" to "英文键盘",
    )

    private val imeNameMapJa = mapOf(
        "Pinyin" to "ピンイン",
        "Shuangpin" to "双拼",
        "Wubi" to "五筆",
        "Wubi Pinyin" to "五筆拼音",
        "Dianbaoma" to "電報碼",
        "Ziranma" to "自然碼",
        "Chewing" to "注音",
        "Anthy" to "Anthy",
        "Hangul" to "ハングル",
        "Keyboard" to "キーボード",
        "Keyboard-English" to "英語キーボード",
    )

    private val imeNameMapKo = mapOf(
        "Pinyin" to "병음",
        "Shuangpin" to "쌍병",
        "Wubi" to "오필",
        "Wubi Pinyin" to "오필병음",
        "Dianbaoma" to "전보마",
        "Ziranma" to "자연마",
        "Chewing" to "주음",
        "Anthy" to "Anthy",
        "Hangul" to "한글",
        "Keyboard" to "키보드",
        "Keyboard-English" to "영어 키보드",
    )

    private val addonNameMapZh = mapOf(
        "Android Frontend" to "Android 前端",
        "Android Keyboard" to "Android 键盘",
        "Simplified and Traditional Chinese Translation" to "简繁转换",
        "Clipboard" to "剪贴板",
        "Full width character" to "全角字符",
        "Lua IME API" to "Lua 输入法接口",
        "Input method selector" to "输入法选择器",
        "Lua Addon Loader" to "Lua 附加组件加载器",
        "Android Toast & Notification" to "Android 通知",
        "Pinyin" to "拼音",
        "Extra Pinyin functionality" to "拼音扩展功能",
        "Punctuation" to "标点符号",
        "Quick Phrase" to "快速输入",
        "Spell" to "拼写检查",
        "Table" to "码表",
        "Unicode" to "Unicode",
        "Notifications" to "通知",
    )

    private fun imeNameMapFor(language: String): Map<String, String> = when {
        language.startsWith("zh") -> imeNameMapZh
        language.startsWith("ja") -> imeNameMapJa
        language.startsWith("ko") -> imeNameMapKo
        else -> emptyMap()
    }

    private fun addonNameMapFor(language: String): Map<String, String> = when {
        language.startsWith("zh") -> addonNameMapZh
        else -> emptyMap()
    }

    private fun uiLocaleLanguage(): String {
        val configuration = appContext.resources.configuration
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            configuration.locales[0]?.language ?: Locale.getDefault().language
        } else {
            @Suppress("DEPRECATION")
            configuration.locale.language
        }
    }

    /** Attempt to translate an input method English display name for the current UI language. */
    fun imeName(name: String): String =
        imeNameMapFor(uiLocaleLanguage())[name] ?: name

    /** Attempt to translate an input method English display name for a specific locale. */
    fun imeNameFor(name: String, locale: Locale): String =
        imeNameMapFor(locale.language)[name] ?: name

    /** Attempt to translate an addon English display name for the current UI language. */
    fun addonName(name: String): String =
        addonNameMapFor(uiLocaleLanguage())[name] ?: name

    /** Attempt to translate an addon English display name for a specific locale. */
    fun addonNameFor(name: String, locale: Locale): String =
        addonNameMapFor(locale.language)[name] ?: name
}
