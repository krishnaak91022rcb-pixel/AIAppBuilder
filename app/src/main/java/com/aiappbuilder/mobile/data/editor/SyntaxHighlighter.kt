package com.aiappbuilder.mobile.data.editor

enum class EditorLanguage { KOTLIN, JAVA, XML, JSON, GRADLE, PROPERTIES, MARKDOWN, PLAIN;
    companion object {
        fun fromPath(path: String): EditorLanguage {
            val name = path.substringAfterLast('/').lowercase()
            return when {
                name.endsWith(".gradle.kts") || name.endsWith(".gradle") -> GRADLE
                name.endsWith(".kts") || name.endsWith(".kt") -> KOTLIN
                name.endsWith(".java") -> JAVA
                name.endsWith(".xml") -> XML
                name.endsWith(".json") -> JSON
                name.endsWith(".properties") || name.endsWith(".toml") -> PROPERTIES
                name.endsWith(".md") || name.endsWith(".markdown") -> MARKDOWN
                else -> PLAIN
            }
        }
    }
}

enum class TokenType { KEYWORD, STRING, COMMENT, NUMBER, TAG, ATTRIBUTE, KEY, HEADING }

data class Token(val start: Int, val end: Int, val type: TokenType)

/** Regex based tokenizer; returns non-overlapping tokens sorted by start. */
object SyntaxHighlighter {
    private val KOTLIN_KW = setOf("package", "import", "class", "interface", "object", "fun", "val", "var", "if", "else", "when", "for", "while", "do", "return", "break", "continue", "in", "is", "as", "try", "catch", "finally", "throw", "null", "true", "false", "this", "super", "override", "private", "public", "protected", "internal", "open", "abstract", "sealed", "data", "enum", "companion", "suspend", "lateinit", "by", "init", "typealias", "const", "inline", "reified", "operator", "annotation")
    private val JAVA_KW = setOf("package", "import", "class", "interface", "enum", "extends", "implements", "public", "private", "protected", "static", "final", "abstract", "void", "int", "long", "double", "float", "boolean", "char", "byte", "short", "new", "return", "if", "else", "for", "while", "do", "switch", "case", "default", "break", "continue", "try", "catch", "finally", "throw", "throws", "this", "super", "null", "true", "false", "instanceof", "synchronized", "volatile")
    private val GRADLE_KW = KOTLIN_KW + setOf("plugins", "dependencies", "android", "implementation", "api", "kapt", "ksp", "classpath", "repositories", "buildTypes", "defaultConfig", "id", "apply", "task", "def")

    fun tokenize(text: String, language: EditorLanguage): List<Token> = when (language) {
        EditorLanguage.KOTLIN -> code(text, KOTLIN_KW, true)
        EditorLanguage.GRADLE -> code(text, GRADLE_KW, true)
        EditorLanguage.JAVA -> code(text, JAVA_KW, false)
        EditorLanguage.JSON -> json(text)
        EditorLanguage.XML -> xml(text)
        EditorLanguage.PROPERTIES -> properties(text)
        EditorLanguage.MARKDOWN -> markdown(text)
        EditorLanguage.PLAIN -> emptyList()
    }

    private val CODE = Regex("""//[^\n]*|/\*[\s\S]*?(?:\*/|$)|\"\"\"[\s\S]*?(?:\"\"\"|$)|"(?:\\.|[^"\\\n])*"?|'(?:\\.|[^'\\\n])*'?|\b0[xX][0-9a-fA-F]+\b|\b\d+(?:\.\d+)?[fFLdD]?\b|\b[A-Za-z_][A-Za-z0-9_]*\b""")

    private fun code(text: String, keywords: Set<String>, @Suppress("UNUSED_PARAMETER") kotlin: Boolean): List<Token> {
        val out = ArrayList<Token>()
        for (m in CODE.findAll(text)) {
            val v = m.value
            val type = when {
                v.startsWith("//") || v.startsWith("/*") -> TokenType.COMMENT
                v.startsWith("\"") || v.startsWith("'") -> TokenType.STRING
                v[0].isDigit() -> TokenType.NUMBER
                v in keywords -> TokenType.KEYWORD
                else -> null
            } ?: continue
            out += Token(m.range.first, m.range.last + 1, type)
        }
        return out
    }

    private val JSON_RE = Regex(""""(?:\\.|[^"\\\n])*"(\s*:)?|-?\b\d+(?:\.\d+)?(?:[eE][+-]?\d+)?\b|\b(?:true|false|null)\b""")
    private fun json(text: String): List<Token> = JSON_RE.findAll(text).map { m ->
        val v = m.value
        when {
            v.startsWith("\"") && m.groups[1] != null -> Token(m.range.first, m.range.first + v.lastIndexOf('"') + 1, TokenType.KEY)
            v.startsWith("\"") -> Token(m.range.first, m.range.last + 1, TokenType.STRING)
            v[0].isDigit() || v[0] == '-' -> Token(m.range.first, m.range.last + 1, TokenType.NUMBER)
            else -> Token(m.range.first, m.range.last + 1, TokenType.KEYWORD)
        }
    }.toList()

    private val XML_RE = Regex("""<!--[\s\S]*?(?:-->|$)|</?[A-Za-z_][\w:.-]*|/?>|[A-Za-z_][\w:.-]*(?==)|"[^"]*"|'[^']*'""")
    private fun xml(text: String): List<Token> {
        val out = ArrayList<Token>()
        var inTag = false
        for (m in XML_RE.findAll(text)) {
            val v = m.value
            val r = m.range.first to m.range.last + 1
            when {
                v.startsWith("<!--") -> out += Token(r.first, r.second, TokenType.COMMENT)
                v.startsWith("<") -> { inTag = true; out += Token(r.first, r.second, TokenType.TAG) }
                v == ">" || v == "/>" -> { inTag = false; out += Token(r.first, r.second, TokenType.TAG) }
                inTag && (v.startsWith("\"") || v.startsWith("'")) -> out += Token(r.first, r.second, TokenType.STRING)
                inTag -> out += Token(r.first, r.second, TokenType.ATTRIBUTE)
            }
        }
        return out
    }

    private fun properties(text: String): List<Token> {
        val out = ArrayList<Token>()
        var pos = 0
        for (line in text.split("\n")) {
            val trimmed = line.trimStart()
            val lead = line.length - trimmed.length
            if (trimmed.startsWith("#") || trimmed.startsWith("!")) out += Token(pos + lead, pos + line.length, TokenType.COMMENT)
            else {
                val eq = trimmed.indexOfFirst { it == '=' || it == ':' }
                if (eq > 0) out += Token(pos + lead, pos + lead + eq, TokenType.KEY)
            }
            pos += line.length + 1
        }
        return out
    }

    private fun markdown(text: String): List<Token> {
        val out = ArrayList<Token>()
        var pos = 0
        var fence = false
        for (line in text.split("\n")) {
            if (line.trimStart().startsWith("```")) { fence = !fence; out += Token(pos, pos + line.length, TokenType.COMMENT) }
            else if (fence) out += Token(pos, pos + line.length, TokenType.STRING)
            else if (line.startsWith("#")) out += Token(pos, pos + line.length, TokenType.HEADING)
            pos += line.length + 1
        }
        return out
    }
}
