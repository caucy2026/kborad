/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2023 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.utils

import android.content.res.Configuration
import android.os.Build
import java.util.Locale

object Locales {

    @Volatile
    lateinit var fcitxLocale: String
        private set

    lateinit var language: String
        private set

    lateinit var languageWithCountry: String
        private set

    private val supported = setOf("en", "zh", "ja", "ko", "it", "fr", "de", "es", "pt", "ru", "ar")

    fun onLocaleChange(configuration: Configuration) {
        // 原生配置与设置页使用相同的首选语言。没有匹配项时回退到英文原文。
        val locale = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val locales = configuration.locales
            (0 until locales.size()).map { locales[it] }.firstOrNull { it.language in supported }
        } else {
            @Suppress("DEPRECATION")
            configuration.locale?.takeIf { it.language in supported }
        } ?: Locale.US
        language = locale.language
        languageWithCountry = when {
            language == "zh" && (locale.script == "Hant" || locale.country in setOf("TW", "HK", "MO")) -> "zh_TW"
            language == "zh" -> "zh_CN"
            locale.country.isEmpty() -> language
            else -> "${language}_${locale.country}"
        }
        fcitxLocale = if (languageWithCountry == language) language else "$languageWithCountry:$language"
    }

}
