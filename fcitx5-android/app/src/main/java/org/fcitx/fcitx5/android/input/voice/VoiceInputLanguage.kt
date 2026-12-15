package org.fcitx.fcitx5.android.input.voice

internal enum class VoiceInputLanguage(val localeTag: String) {
    Chinese("zh-CN"),
    English("en-US"),
    Japanese("ja-JP"),
    Korean("ko-KR"),
    TraditionalChinese("zh-TW"),
    Italian("it-IT"),
    French("fr-FR"),
    German("de-DE"),
    Spanish("es-ES"),
    Portuguese("pt-PT"),
    Russian("ru-RU"),
    Arabic("ar-SA");

    companion object {
        fun fromKeyboard(languageCode: String, uniqueName: String = ""): VoiceInputLanguage? {
            // 旧版注音可能只报告 zh，不能与拼音共用简体听写。
            if (uniqueName == "chewing") return TraditionalChinese
            val parts = languageCode.lowercase().split('_', '-')
            val language = parts.first()
            if (language == "zh") {
                return if ("hant" in parts || "tw" in parts) TraditionalChinese else Chinese
            }
            return entries.firstOrNull { it.localeTag.substringBefore('-') == language }
        }
    }
}
