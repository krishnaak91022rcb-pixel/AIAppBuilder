package com.mera.hisab

import android.content.Context
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.WebView
import android.webkit.WebViewClient
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.*
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

val TYPES = listOf("INCOME", "EXPENSE", "LEND", "LEND_BACK", "BORROW", "REPAY")
fun isLoan(k: String) = k != "INCOME" && k != "EXPENSE"
fun typeName(k: String) = when (k) {
    "INCOME" -> t("कमाई", "Income")
    "EXPENSE" -> t("खर्च", "Expense")
    "LEND" -> t("उधार दिया", "Lent")
    "LEND_BACK" -> t("उधार वापस मिला", "Got back")
    "BORROW" -> t("उधार लिया", "Borrowed")
    else -> t("उधार वापस किया", "Repaid")
}

val INC = listOf("मजदूरी" to "Wages", "दैनिक वेतन" to "Daily pay", "मासिक वेतन" to "Monthly salary",
    "ओवरटाइम" to "Overtime", "बोनस" to "Bonus", "अन्य कमाई" to "Other income")
val EXP = listOf("खाना-पीना" to "Food", "रहने का किराया" to "Rent", "यात्रा" to "Travel",
    "मोबाइल रिचार्ज" to "Recharge", "कपड़े" to "Clothes", "घर भेजे गए पैसे" to "Sent home", "अन्य खर्च" to "Other")
fun catName(k: String) = (INC + EXP).firstOrNull { it.first == k }?.let { t(it.first, it.second) } ?: k

fun rs(d: Double) = "₹" + String.format(Locale.US, "%,.2f", d)
fun fmtDate(l: Long): String = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(l))

fun parseItems(s: String): List<Pair<String, Double>> =
    if (s.isBlank()) emptyList() else s.split(";;").mapNotNull {
        val i = it.lastIndexOf('|')
        if (i < 0) null else it.substring(0, i) to (it.substring(i + 1).toDoubleOrNull() ?: 0.0)
    }
fun encodeItems(l: List<Pair<String, Double>>) =
    l.joinToString(";;") { it.first.replace("|", " ").replace(";;", " ") + "|" + it.second }
fun itemsText(s: String) = parseItems(s).joinToString(", ") { it.first + " " + rs(it.second) }

// ---------- हिसाब ----------
data class Sum(val inc: Double, val exp: Double, val bal: Double, val lent: Double, val borrowed: Double, val famDebt: Double)

fun summarize(l: List<Txn>): Sum {
    var inc = 0.0; var exp = 0.0; var bal = 0.0; var lent = 0.0; var bor = 0.0; var fam = 0.0
    for (x in l) {
        if (x.inBalance) bal += when (x.type) { "INCOME", "LEND_BACK", "BORROW" -> x.amount; else -> -x.amount }
        when (x.type) {
            "INCOME" -> inc += x.amount
            "EXPENSE" -> exp += x.amount
            "LEND" -> lent += x.amount
            "LEND_BACK" -> lent -= x.amount
            "BORROW" -> if (x.family) fam += x.amount else bor += x.amount
            "REPAY" -> if (x.family) fam -= x.amount else bor -= x.amount
        }
    }
    return Sum(inc, exp, bal, lent, bor, fam)
}

fun periodRange(p: Int, off: Int): Pair<Long, Long> {
    val c = Calendar.getInstance(); c.firstDayOfWeek = Calendar.MONDAY
    c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
    when (p) {
        0 -> c.add(Calendar.DAY_OF_YEAR, off)
        1 -> { c.set(Calendar.DAY_OF_WEEK, Calendar.MONDAY); c.add(Calendar.WEEK_OF_YEAR, off) }
        2 -> { c.set(Calendar.DAY_OF_MONTH, 1); c.add(Calendar.MONTH, off) }
        else -> { c.set(Calendar.DAY_OF_YEAR, 1); c.add(Calendar.YEAR, off) }
    }
    val s = c.timeInMillis
    when (p) {
        0 -> c.add(Calendar.DAY_OF_YEAR, 1)
        1 -> c.add(Calendar.WEEK_OF_YEAR, 1)
        2 -> c.add(Calendar.MONTH, 1)
        else -> c.add(Calendar.YEAR, 1)
    }
    return s to c.timeInMillis - 1
}

fun periodLabel(p: Int, a: Long, b: Long): String {
    val d = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
    return when (p) {
        0 -> d.format(Date(a))
        1 -> d.format(Date(a)) + " – " + d.format(Date(b))
        2 -> SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(Date(a))
        else -> SimpleDateFormat("yyyy", Locale.getDefault()).format(Date(a))
    }
}

// ---------- Prefs / PIN ----------
fun hash(p: String, s: String) =
    MessageDigest.getInstance("SHA-256").digest((s + p).toByteArray()).joinToString("") { "%02x".format(it) }

class Prefs(c: Context) {
    private val s = c.getSharedPreferences("hisab", 0)
    var hindi: Boolean
        get() = s.getBoolean("hi", true)
        set(v) { s.edit().putBoolean("hi", v).apply() }
    var theme: Int
        get() = s.getInt("theme", 0)
        set(v) { s.edit().putInt("theme", v).apply() }
    var lastBackup: Long
        get() = s.getLong("lb", 0L)
        set(v) { s.edit().putLong("lb", v).apply() }
    var lastAuto: Long
        get() = s.getLong("la", 0L)
        set(v) { s.edit().putLong("la", v).apply() }
    fun hasPin() = s.contains("pin")
    fun setPin(pin: String) {
        val salt = UUID.randomUUID().toString()
        s.edit().putString("salt", salt).putString("pin", hash(pin, salt)).apply()
    }
    fun check(pin: String) = hash(pin, s.getString("salt", "") ?: "") == s.getString("pin", "")
    fun clearPin() { s.edit().remove("pin").remove("salt").apply() }
}

// ---------- Backup (AES-256-GCM, पासवर्ड से) ----------
object Crypto {
    private fun key(pw: String, salt: ByteArray) = SecretKeySpec(
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(pw.toCharArray(), salt, 65536, 256)).encoded, "AES")

    fun enc(text: String, pw: String): ByteArray {
        val r = SecureRandom()
        val salt = ByteArray(16).also { r.nextBytes(it) }
        val iv = ByteArray(12).also { r.nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key(pw, salt), GCMParameterSpec(128, iv))
        return salt + iv + c.doFinal(text.toByteArray())
    }

    fun dec(b: ByteArray, pw: String): String {
        val salt = b.copyOfRange(0, 16); val iv = b.copyOfRange(16, 28)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(pw, salt), GCMParameterSpec(128, iv))
        return String(c.doFinal(b, 28, b.size - 28))
    }
}

fun toJson(l: List<Txn>): String {
    val a = JSONArray()
    l.forEach {
        a.put(JSONObject().put("id", it.id).put("type", it.type).put("amount", it.amount)
            .put("category", it.category).put("person", it.person).put("note", it.note)
            .put("items", it.items).put("time", it.time).put("due", it.dueDate)
            .put("interest", it.interest).put("inBal", it.inBalance).put("family", it.family)
            .put("receipt", it.receipt).put("deleted", it.deleted).put("updated", it.updated))
    }
    return JSONObject().put("v", 1).put("txns", a).toString()
}

fun fromJson(s: String): List<Txn> {
    val a = JSONObject(s).getJSONArray("txns")
    return (0 until a.length()).map { i ->
        val o = a.getJSONObject(i)
        Txn(o.getString("id"), o.getString("type"), o.getDouble("amount"), o.optString("category"),
            o.optString("person"), o.optString("note"), o.optString("items"), o.getLong("time"),
            o.optLong("due"), o.optDouble("interest", 0.0), o.optBoolean("inBal", true),
            o.optBoolean("family"), o.optString("receipt"), o.optBoolean("deleted"), o.optLong("updated"))
    }
}

/** डुप्लीकेट से बचाव: id वही हो तो नया (updated बड़ा) रिकॉर्ड ही रखा जाता है */
suspend fun mergeBackup(dao: TxnDao, json: String): Int {
    val ex = dao.all().associateBy { it.id }
    val put = fromJson(json).filter { n -> ex[n.id]?.let { e -> e.updated < n.updated } ?: true }
    dao.putAll(put)
    return put.size
}

/** रोज़ एक ऑटो बैकअप (फोन के अंदर, आख़िरी 7 रखे जाते हैं) */
suspend fun autoBackup(ctx: Context, dao: TxnDao, p: Prefs) {
    val now = System.currentTimeMillis()
    if (now - p.lastAuto < 86_400_000L) return
    val all = dao.all()
    if (all.isEmpty()) return
    val dir = File(ctx.filesDir, "backups").apply { mkdirs() }
    File(dir, "auto_" + SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date()) + ".json").writeText(toJson(all))
    dir.listFiles()?.sortedByDescending { it.name }?.drop(7)?.forEach { it.delete() }
    p.lastAuto = now; p.lastBackup = now
}

// ---------- Export ----------
fun rowText(x: Txn) = fmtDate(x.time) + " | " + typeName(x.type) +
    (if (x.category.isNotBlank()) " | " + catName(x.category) else "") +
    (if (x.person.isNotBlank()) " | " + x.person else "") + " | " + rs(x.amount) +
    (if (x.items.isNotBlank()) " | " + itemsText(x.items) else "") +
    (if (x.note.isNotBlank()) " | " + x.note else "")

fun csv(rows: List<Txn>): String {
    fun q(s: String) = "\"" + s.replace("\"", "\"\"") + "\""
    val sb = StringBuilder("\uFEFFDate,Type,Category,Person,Amount,Items,Note\n")
    rows.forEach { x ->
        sb.append(listOf(fmtDate(x.time), x.type, x.category, x.person, x.amount.toString(), itemsText(x.items), x.note)
            .joinToString(",") { q(it) }).append("\n")
    }
    return sb.toString()
}

fun makePdf(title: String, lines: List<String>): ByteArray {
    val doc = PdfDocument()
    val paint = Paint().apply { textSize = 9f }
    val head = Paint().apply { textSize = 15f; isFakeBoldText = true }
    var page: PdfDocument.Page? = null
    var y = 0; var n = 0
    fun newPage() {
        page?.let { doc.finishPage(it) }
        n++
        page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, n).create())
        page!!.canvas.drawText(title.take(60), 30f, 40f, head)
        y = 66
    }
    newPage()
    for (l in lines) {
        if (y > 810) newPage()
        page!!.canvas.drawText(l.take(100), 30f, y.toFloat(), paint)
        y += 14
    }
    page?.let { doc.finishPage(it) }
    val o = ByteArrayOutputStream(); doc.writeTo(o); doc.close()
    return o.toByteArray()
}

private var keep: WebView? = null
fun printRows(ctx: Context, title: String, rows: List<Txn>) {
    val esc = { s: String -> android.text.Html.escapeHtml(s) }
    val html = "<html><head><meta charset='utf-8'></head><body><h3>" + esc(title) + "</h3><table border='1' cellspacing='0' cellpadding='4' style='font-size:12px;width:100%'>" +
        rows.joinToString("") { "<tr><td>" + esc(rowText(it)) + "</td></tr>" } + "</table></body></html>"
    val wv = WebView(ctx); keep = wv
    wv.webViewClient = object : WebViewClient() {
        override fun onPageFinished(v: WebView, u: String) {
            val pm = ctx.getSystemService(Context.PRINT_SERVICE) as PrintManager
            pm.print(title, v.createPrintDocumentAdapter(title), PrintAttributes.Builder().build())
        }
    }
    wv.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
}
