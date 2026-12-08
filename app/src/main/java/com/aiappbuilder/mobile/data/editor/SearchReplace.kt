package com.aiappbuilder.mobile.data.editor

object SearchReplace {
    data class Options(val caseSensitive: Boolean = false, val regex: Boolean = false, val wholeWord: Boolean = false)

    /** @throws IllegalArgumentException for an invalid regular expression. */
    fun findAll(text: String, query: String, options: Options = Options(), limit: Int = 5000): List<IntRange> {
        if (query.isEmpty()) return emptyList()
        val regex = compile(query, options)
        val result = ArrayList<IntRange>()
        for (m in regex.findAll(text)) {
            if (m.value.isEmpty()) continue
            result += m.range
            if (result.size >= limit) break
        }
        return result
    }

    /** Returns the new text and the number of replacements. */
    fun replaceAll(text: String, query: String, replacement: String, options: Options = Options()): Pair<String, Int> {
        if (query.isEmpty()) return text to 0
        val regex = compile(query, options)
        var count = 0
        val out = regex.replace(text) { m ->
            if (m.value.isEmpty()) m.value else { count++; if (options.regex) expand(m, replacement) else replacement }
        }
        return out to count
    }

    private fun expand(m: MatchResult, replacement: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < replacement.length) {
            val c = replacement[i]
            if (c == '$' && i + 1 < replacement.length && replacement[i + 1].isDigit()) {
                val g = replacement[i + 1] - '0'
                sb.append(m.groupValues.getOrElse(g) { "" })
                i += 2
            } else { sb.append(c); i++ }
        }
        return sb.toString()
    }

    private fun compile(query: String, o: Options): Regex {
        var pattern = if (o.regex) query else Regex.escape(query)
        if (o.wholeWord) pattern = "\\b(?:$pattern)\\b"
        return try {
            if (o.caseSensitive) Regex(pattern) else Regex(pattern, RegexOption.IGNORE_CASE)
        } catch (e: Exception) {
            throw IllegalArgumentException("Invalid search pattern")
        }
    }
}
