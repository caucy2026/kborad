package org.fcitx.fcitx5.android.input.voice

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/** One held utterance. A corrected clause stays visible while the next clause streams in. */
internal class AsrTranscript {
    private data class Part(val number: Int, val words: String)

    private val parts = mutableListOf<Part>()
    private var confirmed = ""
    private var lastBoundary: JsonObject? = null
    var text = ""
        private set

    /** Returns each changed preview, including corrections that shorten the current clause. */
    fun accept(data: JsonObject): String? {
        val sub = (data["sub"] as? JsonPrimitive)?.contentOrNull
        if (sub != null && sub != "iat") return null
        val chunk = data["text"]
        val boundary = data.flag("is_last") || data.flag("is_finish") ||
            (chunk as? JsonObject)?.flag("ls") == true
        val prior = lastBoundary
        if (boundary && prior != null && prior["text"] == chunk &&
            prior["result_id"] == data["result_id"]) return null
        val previous = text
        when (chunk) {
            is JsonObject -> applyWords(chunk, boundary)
            is JsonPrimitive -> chunk.contentOrNull?.let { applyPlain(it, boundary) }
            else -> Unit
        }
        if (boundary) {
            confirmed = text
            parts.clear()
            lastBoundary = data
        } else if (chunk != null) lastBoundary = null
        return text.takeIf { it != previous }
    }

    private fun applyWords(chunk: JsonObject, boundary: Boolean) {
        val groups = chunk["ws"] as? JsonArray ?: return
        val words = groups.joinToString("") { group ->
            val candidates = (group as? JsonObject)?.get("cw") as? JsonArray
            val best = candidates?.firstOrNull() as? JsonObject
            (best?.get("w") as? JsonPrimitive)?.contentOrNull.orEmpty()
        }
        val number = (chunk["sn"] as? JsonPrimitive)?.intOrNull
        if (number == null) {
            applyPlain(words, boundary)
            return
        }
        val range = chunk["rg"] as? JsonArray
        val first = (range?.getOrNull(0) as? JsonPrimitive)?.intOrNull
        val last = (range?.getOrNull(1) as? JsonPrimitive)?.intOrNull
        val replaced = if ((chunk["pgs"] as? JsonPrimitive)?.content == "rpl" &&
            first != null && last != null) first..last else IntRange.EMPTY
        val matches: (Part) -> Boolean = { it.number == number || it.number in replaced }
        val index = parts.indexOfFirst(matches)
        parts.removeAll(matches)
        parts.add(if (index >= 0) index else parts.size, Part(number, words))
        text = confirmed + parts.joinToString("") { it.words }
    }

    private fun applyPlain(words: String, boundary: Boolean) {
        if (words.isEmpty()) return
        // Some deployments return snapshots of the entire hold, others of the current clause.
        text = if (confirmed.isNotEmpty() && words.startsWith(confirmed) &&
            (words.length > confirmed.length || boundary && text == confirmed)) words
        else confirmed + words
    }
}

internal fun JsonObject.flag(name: String) = (get(name) as? JsonPrimitive)?.booleanOrNull == true

internal fun isEmptyVoiceResult(message: String): Boolean = when (message.trim().lowercase()) {
    "no speech detected", "no speech", "audio too short", "speech too short", "audio is too short" -> true
    else -> false
}
