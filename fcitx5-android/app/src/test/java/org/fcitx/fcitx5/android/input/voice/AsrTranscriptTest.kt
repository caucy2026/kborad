package org.fcitx.fcitx5.android.input.voice

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.*
import org.junit.Test

class AsrTranscriptTest {
    private val transcript = AsrTranscript()

    private fun receive(json: String) = transcript.accept(Json.parseToJsonElement(json).jsonObject)

    private fun words(sn: Int, word: String, extra: String = "", boundary: Boolean = false) =
        receive("""{"sub":"iat","is_last":$boundary,"text":{"sn":$sn,$extra"ws":[{"cw":[{"w":"$word"},{"w":"备选"}]}]}}""")

    @Test
    fun `a held second clause streams one result at a time after the first is corrected`() {
        assertEquals("去", words(1, "去"))
        assertEquals("去背", words(2, "背"))
        assertEquals("去北京。", words(3, "北京。", """"pgs":"rpl","rg":[2,2],""", true))
        assertNull(receive("""{"sub":"nlp","is_last":true,"text":"语义返回"}"""))
        assertEquals("去北京。明", words(1, "明"))
        assertEquals("去北京。明天", words(2, "天"))
        assertEquals("去北京。明早", words(3, "早", """"pgs":"rpl","rg":[2,2],""", true))
        assertNull(receive("""{"sub":"iat","text":"","is_finish":true}"""))
        assertEquals("去北京。明早", transcript.text)
    }

    @Test
    fun `repeated spoken words survive while duplicate corrections are idempotent`() {
        assertEquals("好", words(1, "好"))
        assertEquals("好好", words(2, "好", boundary = true))
        assertNull(words(2, "好", boundary = true))
        assertEquals("好好好", words(1, "好"))
        assertEquals("好好好了", words(2, "了"))
    }

    @Test
    fun `a replacement can delete or shorten earlier words while preserving newer words`() {
        words(1, "我们")
        words(2, "想想")
        words(3, "出发")
        assertEquals("我们想出发", words(4, "想", """"pgs":"rpl","rg":[2,2],"""))
        assertEquals("我们出发", words(5, "", """"pgs":"rpl","rg":[4,4],"""))
    }

    @Test
    fun `plain packets support both cumulative and per-clause previews`() {
        assertEquals("出发", receive("""{"sub":"iat","text":"出发","is_last":true}"""))
        assertEquals("出发发", receive("""{"sub":"iat","text":"发"}"""))
        assertEquals("出发发车", receive("""{"sub":"iat","text":"发车","is_last":true}"""))
        assertEquals("出发发车了", receive("""{"sub":"iat","text":"出发发车了"}"""))
    }

    @Test
    fun `the same clause-final words do not duplicate when the envelope also closes`() {
        val chunk = """{"sn":1,"ls":true,"ws":[{"cw":[{"w":"好"}]}]}"""
        assertEquals("好", receive("""{"sub":"iat","result_id":3,"text":$chunk}"""))
        assertNull(receive("""{"sub":"iat","result_id":3,"is_last":true,"text":$chunk}"""))
        assertEquals("好我", words(1, "我"))
    }

    @Test
    fun `removing the whole hypothesis clears the preview and new speech still streams`() {
        assertEquals("嗯", words(1, "嗯"))
        assertEquals("", words(2, "", """"pgs":"rpl","rg":[1,1],"""))
        assertEquals("出发", words(3, "出发"))
    }

    @Test
    fun `a silent or very short shortcut release is distinct from a microphone failure`() {
        assertTrue(isEmptyVoiceResult("no speech detected"))
        assertTrue(isEmptyVoiceResult("Audio too short"))
        assertFalse(isEmptyVoiceResult("microphone initialization failed"))
        assertFalse(isEmptyVoiceResult("recognition audio send failed"))
    }
}
