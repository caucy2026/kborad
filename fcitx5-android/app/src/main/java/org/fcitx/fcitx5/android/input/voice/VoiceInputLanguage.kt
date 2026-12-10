package org.fcitx.fcitx5.android.input.voice

internal enum class VoiceInputLanguage(val localeTag: String) {
    Chinese("zh-CN"),
    English("en-US"),
    Japanese("ja-JP"),
    Korean("ko-KR");

    companion object {
        fun fromKeyboard(languageCode: String): VoiceInputLanguage? {
            val language = languageCode.substringBefore('_').substringBefore('-')
            return entries.firstOrNull { it.localeTag.substringBefore('-').equals(language, ignoreCase = true) }
        }
    }
}
