package com.aiappbuilder.mobile.data.repair

data class BuildError(val file: String?, val line: Int?, val message: String, val tool: String)

/** Extracts real compiler errors from a Gradle log and removes secrets before anything is sent to an AI. */
object BuildLogAnalyzer {
    private val KOTLIN_URI = Regex("""^e: file://(\S+?\.kts?):(\d+):(\d+) (.+)$""")
    private val KOTLIN_OLD = Regex("""^e: (\S+?\.kts?): \((\d+), (\d+)\): (.+)$""")
    private val JAVAC = Regex("""^(\S+?\.java):(\d+): error: (.+)$""")
    private val AAPT = Regex("""^(?:ERROR: )?(\S+?\.xml):(\d+)(?::\d+)?:? ?(?:AAPT: )?error: (.+)$""")
    private val WENT_WRONG = Regex("""\* What went wrong:\s*\n([^\n]+(?:\n(?![*\n])[^\n]+)*)""")

    fun parse(log: String, knownFiles: Collection<String> = emptyList()): List<BuildError> {
        val out = LinkedHashSet<BuildError>()
        for (raw in log.lineSequence()) {
            val line = raw.trimEnd().replace(Regex("^\\s*\\d{4}-\\d\\d-\\d\\dT[\\d:.]+Z\\s"), "")
            val k = KOTLIN_URI.find(line) ?: KOTLIN_OLD.find(line)
            val j = JAVAC.find(line)
            val x = AAPT.find(line)
            when {
                k != null -> out.add(BuildError(rel(k.groupValues[1], knownFiles), k.groupValues[2].toInt(), k.groupValues[4], "kotlin"))
                j != null -> out.add(BuildError(rel(j.groupValues[1], knownFiles), j.groupValues[2].toInt(), j.groupValues[3], "javac"))
                x != null -> out.add(BuildError(rel(x.groupValues[1], knownFiles), x.groupValues[2].toInt(), x.groupValues[3], "aapt"))
            }
        }
        if (out.isEmpty()) WENT_WRONG.find(log)?.let { out += BuildError(null, null, it.groupValues[1].lines().first().trim().take(300), "gradle") }
        return out.toList()
    }

    /** Turns an absolute CI path into a project-relative one by matching the longest known suffix. */
    fun rel(path: String, known: Collection<String>): String? {
        val p = path.replace('\\', '/')
        known.filter { p == it || p.endsWith("/$it") }.maxByOrNull { it.length }?.let { return it }
        return if (known.isEmpty()) p else null
    }

    private val SECRETS = listOf(
        Regex("AIza[0-9A-Za-z_\\-]{20,}"), Regex("gh[pousr]_[A-Za-z0-9]{20,}"), Regex("github_pat_[A-Za-z0-9_]{20,}"),
        Regex("(?i)(password|passwd|secret|token|storePassword|keyPassword)\\s*[=:]\\s*\\S+"),
        Regex("-----BEGIN [A-Z ]*PRIVATE KEY-----[\\s\\S]*?-----END [A-Z ]*PRIVATE KEY-----")
    )

    fun redact(text: String): String = SECRETS.fold(text) { acc, r -> r.replace(acc, "[hidden]") }
}
