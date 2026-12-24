package io.github.xdrive.data

import java.nio.charset.Charset

data class SubtitleCue(val startMs: Long, val endMs: Long, val text: String)

data class SubtitleTrack(
    val id: String,
    val acc: String,
    val label: String,
    val cues: List<SubtitleCue>
)

object SubtitleParser {
    private val timeRegex = Regex("(?:(\\d+):)?(\\d+):(\\d+)[.,](\\d+)")
    private val tagRegex = Regex("<[^>]+>")

    fun decodeBytes(bytes: ByteArray): String {
        return try {
            val s = String(bytes, Charsets.UTF_8)
            if (s.contains('\uFFFD')) String(bytes, Charset.forName("windows-1252")) else s
        } catch (_: Exception) {
            String(bytes, Charsets.ISO_8859_1)
        }
    }

    private fun parseTime(s: String): Long? {
        val m = timeRegex.find(s) ?: return null
        val h = m.groupValues[1].toLongOrNull() ?: 0L
        val min = m.groupValues[2].toLongOrNull() ?: 0L
        val sec = m.groupValues[3].toLongOrNull() ?: 0L
        val msStr = m.groupValues[4].padEnd(3, '0').take(3)
        val ms = msStr.toLongOrNull() ?: 0L
        return (h * 3600L + min * 60L + sec) * 1000L + ms
    }

    fun parse(raw: String): List<SubtitleCue> {
        val cleaned = raw.removePrefix("\uFEFF").replace("\r\n", "\n").replace("\r", "\n")
        val blocks = cleaned.split(Regex("\n{2,}"))
        val cues = mutableListOf<SubtitleCue>()
        for (block in blocks) {
            val lines = block.trim().split("\n")
            val arrowIdx = lines.indexOfFirst { it.contains("-->") }
            if (arrowIdx < 0) continue
            val parts = lines[arrowIdx].split("-->")
            if (parts.size < 2) continue
            val start = parseTime(parts[0]) ?: continue
            val end = parseTime(parts[1]) ?: continue
            val text = lines.drop(arrowIdx + 1)
                .joinToString("\n")
                .replace(tagRegex, "")
                .trim()
            if (text.isNotEmpty() && end >= start) {
                cues.add(SubtitleCue(start, end, text))
            }
        }
        return cues.sortedBy { it.startMs }
    }

    fun cueAt(cues: List<SubtitleCue>, positionMs: Long, offsetMs: Long): String {
        val t = positionMs - offsetMs
        if (cues.isEmpty()) return ""
        val active = cues.filter { t in it.startMs..it.endMs }
        return active.joinToString("\n") { it.text }
    }
}
