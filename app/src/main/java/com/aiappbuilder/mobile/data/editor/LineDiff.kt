package com.aiappbuilder.mobile.data.editor

enum class DiffType { SAME, ADDED, REMOVED }

data class DiffLine(val type: DiffType, val text: String)

/** Line-based before/after comparison (longest common subsequence). */
object LineDiff {
    const val MAX_LINES = 3000

    fun diff(before: String, after: String): List<DiffLine> {
        val a = before.split("\n")
        val b = after.split("\n")
        if (a.size > MAX_LINES || b.size > MAX_LINES) {
            return a.map { DiffLine(DiffType.REMOVED, it) } + b.map { DiffLine(DiffType.ADDED, it) }
        }
        // trim common prefix / suffix to keep the table small
        var start = 0
        while (start < a.size && start < b.size && a[start] == b[start]) start++
        var endA = a.size
        var endB = b.size
        while (endA > start && endB > start && a[endA - 1] == b[endB - 1]) { endA--; endB-- }
        val n = endA - start
        val m = endB - start
        val lcs = Array(n + 1) { IntArray(m + 1) }
        for (i in n - 1 downTo 0) for (j in m - 1 downTo 0) {
            lcs[i][j] = if (a[start + i] == b[start + j]) lcs[i + 1][j + 1] + 1 else maxOf(lcs[i + 1][j], lcs[i][j + 1])
        }
        val out = ArrayList<DiffLine>()
        for (i in 0 until start) out += DiffLine(DiffType.SAME, a[i])
        var i = 0
        var j = 0
        while (i < n && j < m) {
            when {
                a[start + i] == b[start + j] -> { out += DiffLine(DiffType.SAME, a[start + i]); i++; j++ }
                lcs[i + 1][j] >= lcs[i][j + 1] -> { out += DiffLine(DiffType.REMOVED, a[start + i]); i++ }
                else -> { out += DiffLine(DiffType.ADDED, b[start + j]); j++ }
            }
        }
        while (i < n) { out += DiffLine(DiffType.REMOVED, a[start + i]); i++ }
        while (j < m) { out += DiffLine(DiffType.ADDED, b[start + j]); j++ }
        for (k in endA until a.size) out += DiffLine(DiffType.SAME, a[k])
        return out
    }

    fun hasChanges(diff: List<DiffLine>) = diff.any { it.type != DiffType.SAME }
}
