package org.fcitx.fcitx5.android.input.keyboard

/** One manual 123 session, independent of the editor's numeric input type. */
internal class NumericPanelState(var chinese: Boolean = true) {
    enum class Page { Digits, Pad, Symbols, Letters }

    var page = Page.Digits
        private set
    var category = 0
    val rows: List<String>
        get() = when {
            page == Page.Digits -> if (chinese) chineseDigits else englishDigits
            category == 0 && !chinese -> englishSymbols
            else -> categories[category].second
        }

    fun press(key: String): KeyAction.CommitAction? {
        page = when (key) {
            "12/34" -> Page.Pad
            "symbols" -> Page.Symbols
            "123" -> Page.Digits
            "back" -> Page.Letters
            else -> {
                if (page == Page.Symbols) {
                    page = Page.Letters
                    pairs[key]?.let { return KeyAction.CommitAction(key + it, key.length) }
                }
                return KeyAction.CommitAction(key)
            }
        }
        category = 0
        return null
    }

    companion object {
        val categories = listOf(
            "◷" to listOf("-—；#%&^*+=", "-/：～（）…@“”", "。，、？！."),
            "中" to listOf("-/|\\【】“”「」", "～—：；《》￥#@·", "，、。？！…"),
            "英" to listOf("-_|#%&^*+=", "~/:;()\$@\"·", ".,?!…'"),
            "{ }" to listOf("【】「」()[]{}", "〖〗『』〈〉〔〕《》", "«»‘’“”"),
            "\$ ¥" to listOf("\$¥£€¢฿¤♀♂¦", "{}[]<>`´¶§", "¡¿¨″‖→"),
            "+ =" to listOf("+−×÷/=≠≈><", "·±^%‰℅≥≤≮≯", "√∛∜°℃℉"),
            "一二" to listOf("㈠㈡㈢㈣㈤㈥㈦㈧㈨㈩", "壹贰叁肆伍陆柒捌玖拾", "ⅦⅧⅨⅩⅪⅫ"),
            "①" to listOf("①②③④⑤⑥⑦⑧⑨⑩", "❶❷❸❹❺❻❼❽❾❿", "ⅠⅡⅢⅣⅤⅥ"),
            "¹₂" to listOf("⁰¹²³⁴⁵⁶⁷⁸⁹", "₀₁₂₃₄₅₆₇₈₉", "ₐₑₒₓₔⁱⁿ"),
            "ǎ" to listOf("āáǎàōóǒòǖǘ", "ēéěèīíǐìǚǜ", "ūúǔù"),
            "あ" to listOf("あいうえおかきくけこ", "さしすせそたちつてと", "なにぬねのん"),
            "な" to listOf("なにぬねのはひふへほ", "まみむめもやゆよわを", "らりるれろん"),
            "カ" to listOf("アイウエオカキクケコ", "サシスセソタチツテト", "ナニヌネノン"),
            "Ω" to listOf("ΑΒΓΔΕΖΗΘΙΚ", "ΛΜΝΞΟΠΡΣΤΥ", "ΦΧΨΩΔΘ"),
            "β" to listOf("αβγδεζηθικ", "λμνξοπρστυ", "φχψωμς"),
            "Ä" to listOf("ÄÖÜÉÈÊËÀÁÅ", "ÆÇÍÎÏÑÓÔØÚ", "ÙÛŸŠŽŒ"),
            "ä" to listOf("äöüéèêëàáå", "æçíîïñóôøú", "ùûÿšžœ")
        )
        private val chineseDigits = listOf("1234567890", "-/：～（）…@“”", "。，、？！.")
        private val englishDigits = listOf("1234567890", "-/:_()#&@\"", ".,?!…'")
        private val englishSymbols = listOf("[]{}÷%^*+=", "-\\:_()#&@\"", "·.,?!…'")
        private val pairs = mapOf(
            "【" to "】", "「" to "」", "(" to ")", "[" to "]", "{" to "}",
            "〖" to "〗", "『" to "』", "〈" to "〉", "〔" to "〕", "《" to "》",
            "«" to "»", "‘" to "’", "“" to "”", "（" to "）"
        )
    }
}
