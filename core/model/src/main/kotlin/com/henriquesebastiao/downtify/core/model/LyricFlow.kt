package com.henriquesebastiao.downtify.core.model

/** UTF-16 range [start, end), with times relative to the start of the line. */
data class LyricChunk(val start: Int, val end: Int, val fromMs: Long, val untilMs: Long)

object LyricFlow {
    private val tokens = Regex("""[\p{sc=Han}\p{sc=Hiragana}\p{sc=Katakana}]|[^\s\p{sc=Han}\p{sc=Hiragana}\p{sc=Katakana}]+""")

    fun chunks(line: LyricLine, nextMs: Long): List<LyricChunk> {
        val text = line.text
        if (text.isBlank()) return emptyList()
        val available = (nextMs - line.timeMs).takeIf { it > 0 } ?: Long.MAX_VALUE
        val marks = line.marks
        if (marks.isNotEmpty() && marks.zipWithNext().all { (a, b) -> b.offsetMs >= a.offsetMs }) {
            val boundaries = buildList {
                if (text.take(marks.first().index).isNotBlank()) add(WordMark(0, 0))
                addAll(marks)
            }.distinctBy { it.offsetMs }
            val timed = boundaries.mapIndexedNotNull { i, mark ->
                val next = boundaries.getOrNull(i + 1)
                val end = next?.index ?: text.length
                val part = text.substring(mark.index, end)
                val until = minOf(available, next?.offsetMs ?: (mark.offsetMs + maxOf(900L, 145L * part.length)))
                if (part.isBlank() || until <= mark.offsetMs) null else LyricChunk(
                    mark.index + part.length - part.trimStart().length,
                    mark.index + part.trimEnd().length, mark.offsetMs, until,
                )
            }
            if (timed.isNotEmpty()) return timed
        }

        // Spread a line's time over its words. Leave room for punctuation, but don't
        // stretch a short line all the way through a long instrumental break.
        val parts = tokens.findAll(text).toList()
        val weights = parts.map {
            3 + it.value.length.coerceAtMost(10) + if (it.value.last() in ",.!?;:…") 2 else 0
        }
        val total = weights.sum()
        val span = minOf(available, maxOf(1600L, total * 115L))
        var elapsed = 0L
        return parts.mapIndexed { index, part ->
            val start = elapsed * span / total
            elapsed += weights[index]
            LyricChunk(part.range.first, part.range.last + 1, start, elapsed * span / total)
        }
    }
}
