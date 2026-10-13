/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.utils

import android.os.Build
import java.util.Locale

/**
 * Maps Fcitx internal English names to the canonical display names used by mainstream
 * keyboards (Gboard / SwiftKey / iOS keyboard pickers): each input method is shown with
 * its own native name, independent of the device UI language. For example the Add/language
 * list and switcher show 拼音, 注音, 日本語, 한국어 and English whether the system is
 * in English, Chinese, Japanese or Korean.
 *
 * Addon names (engine components shown on configuration screens) are still translated to
 * the current UI language via [addonName].
 *
 * Unknown names fall back to the raw canonical name (usually English).
 */
object NameLocalization {

    // Canonical native display names for input methods, following common market practice:
    // every IME is labelled in its own language regardless of the system UI language.
    private val imeNativeNames = mapOf(
        "English" to "English",
        "Keyboard-English" to "English",
        "Keyboard" to "Keyboard",
        "Pinyin" to "拼音",
        "Shuangpin" to "双拼",
        "Wubi" to "五笔",
        "Wubi Pinyin" to "五笔拼音",
        "Dianbaoma" to "电报码",
        "Ziranma" to "自然码",
        "Chewing" to "注音",
        "Anthy" to "日本語",
        "Hangul" to "한국어",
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

    /** Return the canonical native display name for an input method (market practice). */
    fun imeName(name: String): String = imeNativeNames[name] ?: name

    /** Translate an addon English display name for the current UI language. */
    fun addonName(name: String): String =
        addonNameMapFor(uiLocaleLanguage())[name] ?: name
}

