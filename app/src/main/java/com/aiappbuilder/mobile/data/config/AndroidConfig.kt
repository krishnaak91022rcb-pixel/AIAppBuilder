package com.aiappbuilder.mobile.data.config

/** Text-level reader/editor/validator for the main Android settings. Results are written back through ProjectFileEditor. */
data class AndroidConfig(
    val applicationId: String?, val namespace: String?, val versionName: String?, val versionCode: Int?,
    val minSdk: Int?, val targetSdk: Int?, val compileSdk: Int?
)

object AndroidConfigEditor {
    private fun strRe(k: String) = Regex("""(\b$k\s*=?\s*)(["'])([^"'\n]*)(["'])""")
    private fun intRe(vararg k: String) = Regex("""(\b(?:${k.joinToString("|")})\s*=?\s*)(\d+)\b""")
    private val RE_APP = strRe("applicationId"); private val RE_NS = strRe("namespace")
    private val RE_VN = strRe("versionName"); private val RE_VC = intRe("versionCode")
    private val RE_MIN = intRe("minSdk", "minSdkVersion"); private val RE_TGT = intRe("targetSdk", "targetSdkVersion")
    private val RE_CMP = intRe("compileSdk", "compileSdkVersion")

    fun read(gradle: String) = AndroidConfig(
        RE_APP.find(gradle)?.groupValues?.get(3), RE_NS.find(gradle)?.groupValues?.get(3), RE_VN.find(gradle)?.groupValues?.get(3),
        RE_VC.find(gradle)?.groupValues?.get(2)?.toIntOrNull(), RE_MIN.find(gradle)?.groupValues?.get(2)?.toIntOrNull(),
        RE_TGT.find(gradle)?.groupValues?.get(2)?.toIntOrNull(), RE_CMP.find(gradle)?.groupValues?.get(2)?.toIntOrNull()
    )

    enum class Field { APPLICATION_ID, VERSION_NAME, VERSION_CODE, MIN_SDK, TARGET_SDK, COMPILE_SDK }

    /** Returns the changed text, or null if the field is not present in [gradle] (nothing is invented). */
    fun set(gradle: String, field: Field, value: String): String? {
        val v = value.trim()
        val (re, isString) = when (field) {
            Field.APPLICATION_ID -> RE_APP to true; Field.VERSION_NAME -> RE_VN to true; Field.VERSION_CODE -> RE_VC to false
            Field.MIN_SDK -> RE_MIN to false; Field.TARGET_SDK -> RE_TGT to false; Field.COMPILE_SDK -> RE_CMP to false
        }
        val m = re.find(gradle) ?: return null
        require(!v.any { it == '"' || it == '\'' || it == '\n' || it == '\\' || it == '$' }) { "Invalid characters" }
        require(isString || (v.isNotEmpty() && v.length <= 10 && v.all { it.isDigit() })) { "Must be a number" }
        val replacement = if (isString) m.groupValues[1] + m.groupValues[2] + v + m.groupValues[4] else m.groupValues[1] + v
        return gradle.replaceRange(m.range, replacement)
    }

    private val PACKAGE = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+")
    private val KEYWORDS = setOf("abstract", "class", "default", "do", "enum", "final", "for", "if", "import", "int", "interface", "new", "package", "private", "public", "return", "static", "switch", "this", "try", "void", "while", "in", "is", "object", "fun", "val", "var")

    fun validatePackage(p: String): String? = when {
        !PACKAGE.matches(p) -> "Package name must look like com.example.app (letters, digits, underscores; each part starts with a letter)."
        p.split('.').any { it in KEYWORDS } -> "A package part is a reserved word."
        p.length > 150 -> "Package name is too long."
        else -> null
    }

    /** Problems that would make a build fail or an APK unusable. Empty list = OK. */
    fun validate(c: AndroidConfig): List<String> = buildList {
        val id = c.applicationId ?: c.namespace
        if (id == null) add("No applicationId or namespace found.") else validatePackage(id)?.let { add(it) }
        c.versionCode?.let { if (it < 1 || it > 2_100_000_000) add("versionCode must be between 1 and 2100000000.") } ?: add("versionCode not found.")
        if (c.versionName.isNullOrBlank()) add("versionName is missing or empty.")
        val min = c.minSdk; val tgt = c.targetSdk; val cmp = c.compileSdk
        if (min == null) add("minSdk not found.") else if (min < 1) add("minSdk is invalid.")
        if (tgt == null) add("targetSdk not found.")
        if (cmp == null) add("compileSdk not found.")
        if (min != null && tgt != null && min > tgt) add("minSdk ($min) is higher than targetSdk ($tgt).")
        if (tgt != null && cmp != null && tgt > cmp) add("targetSdk ($tgt) is higher than compileSdk ($cmp).")
    }

    // ---- manifest & resources -------------------------------------------------------------------------------
    private val PERMISSION = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+")
    private val USES = Regex("""<uses-permission\b[^>]*?android:name\s*=\s*"([^"]+)"[^>]*?/?>""")

    fun permissions(manifest: String): List<String> = USES.findAll(manifest).map { it.groupValues[1] }.toList()

    fun addPermission(manifest: String, name: String): String {
        require(PERMISSION.matches(name)) { "Invalid permission name" }
        if (name in permissions(manifest)) return manifest
        val tag = "    <uses-permission android:name=\"$name\" />\n"
        val last = USES.findAll(manifest).lastOrNull()
        if (last != null) return manifest.substring(0, last.range.last + 1) + "\n" + tag.trimEnd('\n') + manifest.substring(last.range.last + 1)
        val open = Regex("<manifest\\b[^>]*>").find(manifest) ?: throw IllegalArgumentException("No <manifest> element")
        return manifest.substring(0, open.range.last + 1) + "\n" + tag.trimEnd('\n') + manifest.substring(open.range.last + 1)
    }

    fun removePermission(manifest: String, name: String): String =
        USES.replace(manifest) { if (it.groupValues[1] == name) "" else it.value }.replace(Regex("\n[ \t]*\n[ \t]*\n"), "\n\n")

    private val APP_NAME = Regex("""(<string\s+name="app_name"[^>]*>)([\s\S]*?)(</string>)""")
    fun appName(strings: String): String? = APP_NAME.find(strings)?.groupValues?.get(2)

    fun setAppName(strings: String, name: String): String? {
        val n = name.trim()
        require(n.isNotEmpty() && n.length <= 50 && n.none { it.isISOControl() }) { "Invalid app name" }
        val m = APP_NAME.find(strings) ?: return null
        val esc = n.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("'", "\\'").replace("\"", "\\\"")
        return strings.replaceRange(m.range, m.groupValues[1] + esc + m.groupValues[3])
    }
}
