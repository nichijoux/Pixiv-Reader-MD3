package com.pixiv.reader.core.network.update

import com.google.gson.JsonParser
import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.StringReader

object ReleaseHistory {
    internal const val MAX_BYTES = 2 * 1024 * 1024
    private const val MAX_NOTE_BYTES = 100 * 1024

    /** 离线资源和 Release 附件使用同一协议；不能确认完整性时回退到单版说明。 */
    fun parse(json: String): List<ReleaseNote> = try {
        require(json.length <= MAX_BYTES && json.toByteArray().size <= MAX_BYTES)
        val reader = JsonReader(StringReader(json)).apply {
            strictness = Strictness.STRICT
            nestingLimit = 8
        }
        val root = JsonParser.parseReader(reader).asJsonObject
        require(reader.peek() == JsonToken.END_DOCUMENT)
        val schema = root.getAsJsonPrimitive("schemaVersion")
        require(schema.isNumber && schema.asString == "1")
        val seen = HashSet<String>()
        root.getAsJsonArray("entries").map { item ->
            val entry = item.asJsonObject
            val tag = entry.getAsJsonPrimitive("tag").asString
            require(tag.startsWith('v') && seen.add(tag))
            val raw = requireNotNull(entry.get("notes"))
            val notes = if (raw.isJsonNull) null else {
                require(raw.isJsonPrimitive && raw.asJsonPrimitive.isString)
                raw.asString.also { require(it.isNotBlank() && it.toByteArray().size <= MAX_NOTE_BYTES) }
            }
            ReleaseNote(tag, notes)
        }.sortedDescending()
    } catch (_: Exception) {
        emptyList()
    }

    /** 起点不必在归档内。正式版汇总上个正式版以来的变化，即使途中预览版的版本号不同。 */
    fun between(entries: List<ReleaseNote>, from: String, target: String): List<ReleaseNote> =
        releaseNotesBetween(entries, from, target)
}
