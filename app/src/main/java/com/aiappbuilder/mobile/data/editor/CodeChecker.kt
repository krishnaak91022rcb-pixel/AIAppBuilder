package com.aiappbuilder.mobile.data.editor

data class CodeIssue(val line: Int, val message: String)

/** Lightweight structural checks for error highlighting. This is NOT a compiler: it only reports clear structural faults. */
object CodeChecker {
    fun check(text: String, language: EditorLanguage): List<CodeIssue> = when (language) {
        EditorLanguage.KOTLIN, EditorLanguage.JAVA, EditorLanguage.GRADLE -> brackets(text, true)
        EditorLanguage.JSON -> brackets(text, false)
        EditorLanguage.XML -> xml(text)
        else -> emptyList()
    }

    private fun brackets(text: String, comments: Boolean): List<CodeIssue> {
        val issues = ArrayList<CodeIssue>()
        val stack = ArrayDeque<Pair<Char, Int>>()
        var line = 1
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                c == '\n' -> line++
                comments && c == '/' && text.startsWith("//", i) -> { while (i < text.length && text[i] != '\n') i++; continue }
                comments && c == '/' && text.startsWith("/*", i) -> {
                    val end = text.indexOf("*/", i + 2)
                    if (end < 0) { issues += CodeIssue(line, "Unclosed comment"); return issues }
                    line += text.substring(i, end).count { it == '\n' }
                    i = end + 2; continue
                }
                comments && text.startsWith("\"\"\"", i) -> {
                    val end = text.indexOf("\"\"\"", i + 3)
                    if (end < 0) { issues += CodeIssue(line, "Unclosed text block"); return issues }
                    line += text.substring(i, end).count { it == '\n' }
                    i = end + 3; continue
                }
                c == '"' -> {
                    var j = i + 1
                    while (j < text.length && text[j] != '"' && text[j] != '\n') { if (text[j] == '\\') j++; j++ }
                    if (j >= text.length || text[j] == '\n') issues += CodeIssue(line, "Unclosed string")
                    i = j + 1; continue
                }
                c == '\'' && comments -> {
                    var j = i + 1
                    while (j < text.length && text[j] != '\'' && text[j] != '\n') { if (text[j] == '\\') j++; j++ }
                    i = j + 1; continue
                }
                c == '(' || c == '[' || c == '{' -> stack.addLast(c to line)
                c == ')' || c == ']' || c == '}' -> {
                    val open = stack.removeLastOrNull()
                    if (open == null) issues += CodeIssue(line, "Unmatched '$c'")
                    else if (!matches(open.first, c)) issues += CodeIssue(line, "'$c' does not match '${open.first}' from line ${open.second}")
                }
            }
            i++
        }
        stack.forEach { issues += CodeIssue(it.second, "Unclosed '${it.first}'") }
        return issues
    }

    private fun matches(o: Char, c: Char) = (o == '(' && c == ')') || (o == '[' && c == ']') || (o == '{' && c == '}')

    private val TAG = Regex("""<!--[\s\S]*?-->|<\?[\s\S]*?\?>|<!\[CDATA\[[\s\S]*?]]>|<(/?)([A-Za-z_][\w:.-]*)((?:"[^"]*"|'[^']*'|[^>"'])*?)(/?)>""")

    private fun xml(text: String): List<CodeIssue> {
        val issues = ArrayList<CodeIssue>()
        val stack = ArrayDeque<Pair<String, Int>>()
        for (m in TAG.findAll(text)) {
            val name = m.groups[2]?.value ?: continue
            val line = text.substring(0, m.range.first).count { it == '\n' } + 1
            val closing = m.groups[1]?.value == "/"
            val selfClosing = m.groups[4]?.value == "/"
            when {
                selfClosing -> {}
                closing -> {
                    val open = stack.removeLastOrNull()
                    if (open == null) issues += CodeIssue(line, "Unexpected </$name>")
                    else if (open.first != name) issues += CodeIssue(line, "</$name> does not match <${open.first}> from line ${open.second}")
                }
                else -> stack.addLast(name to line)
            }
        }
        stack.forEach { issues += CodeIssue(it.second, "Unclosed <${it.first}>") }
        return issues
    }
}
