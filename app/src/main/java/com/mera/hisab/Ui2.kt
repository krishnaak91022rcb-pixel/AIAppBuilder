@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.mera.hisab

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun PersonsTab(list: List<Txn>, open: (String) -> Unit) {
    val groups = list.filter { isLoan(it.type) && it.person.isNotBlank() }.groupBy { it.person }
    if (groups.isEmpty()) {
        Box(Modifier.fillMaxSize(), Alignment.Center) { Text(t("अभी कोई उधार खाता नहीं", "No loan accounts yet")) }
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(groups.entries.toList(), key = { it.key }) { e ->
            val s = summarize(e.value)
            Card(Modifier.fillMaxWidth().clickable { open(e.key) }) {
                Column(Modifier.padding(14.dp)) {
                    Text("👤 " + e.key, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    if (s.lent != 0.0) Text(t("इनसे लेना: ", "To receive: ") + rs(s.lent), color = GREEN)
                    val owe = s.borrowed + s.famDebt
                    if (owe != 0.0) Text(t("इनको देना: ", "To pay: ") + rs(owe), color = RED)
                }
            }
        }
        item { Spacer(Modifier.height(72.dp)) }
    }
}

@Composable
fun PersonDetail(name: String, list: List<Txn>, onEdit: (Txn) -> Unit, onDel: (Txn) -> Unit, back: () -> Unit) {
    val rows = list.filter { it.person == name }
    val s = summarize(rows)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { TextButton(back) { Text("← " + t("वापस", "Back")) } }
        item { Text("👤 $name", style = MaterialTheme.typography.headlineSmall) }
        item {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                Stat(t("इनसे लेना", "To receive"), rs(s.lent), GREEN)
                Stat(t("इनको देना", "To pay"), rs(s.borrowed + s.famDebt), RED)
            }
        }
        items(rows, key = { it.id }) { TxnRow(it, onEdit, onDel) }
        item { Spacer(Modifier.height(72.dp)) }
    }
}

@Composable
fun Bar(label: String, v: Double, max: Double, color: Color) {
    Column(Modifier.fillMaxWidth()) {
        Row { Text(label, Modifier.weight(1f), fontSize = 13.sp); Text(rs(v), fontSize = 13.sp) }
        val frac = if (max > 0) (v / max).toFloat().coerceIn(0.02f, 1f) else 0.02f
        Box(Modifier.fillMaxWidth(frac).height(10.dp).background(color, RoundedCornerShape(5.dp)))
    }
}

@Composable
fun ReportsTab(list: List<Txn>) {
    val ctx = LocalContext.current
    var per by remember { mutableIntStateOf(2) }
    var off by remember { mutableIntStateOf(0) }
    val (a, b) = periodRange(per, off)
    val rows = list.filter { it.time in a..b }.sortedBy { it.time }
    val s = summarize(rows)
    val label = periodLabel(per, a, b)
    val title = t("मेरा हिसाब रिपोर्ट", "Mera Hisab Report") + " " + label
    val stamp = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(a))
    var pending by remember { mutableStateOf<ByteArray?>(null) }
    fun writeTo(u: Uri?) {
        val d = pending
        if (u != null && d != null) {
            ctx.contentResolver.openOutputStream(u)?.use { it.write(d) }
            toast(ctx, t("फाइल सेव हो गई", "File saved"))
        }
        pending = null
    }
    val pdfL = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { writeTo(it) }
    val csvL = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { writeTo(it) }
    val byCat = rows.filter { it.type == "EXPENSE" }.groupBy { if (it.category.isBlank()) "—" else it.category }
        .mapValues { e -> e.value.sumOf { it.amount } }.entries.sortedByDescending { it.value }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(t("दिन", "Day"), t("हफ्ता", "Week"), t("महीना", "Month"), t("साल", "Year")).forEachIndexed { i, n ->
                    FilterChip(per == i, { per = i; off = 0 }, { Text(n) })
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton({ off-- }) { Text("◀") }
                Text(label, Modifier.weight(1f), fontWeight = FontWeight.Bold)
                TextButton({ off++ }) { Text("▶") }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                Stat(t("कमाई", "Income"), rs(s.inc), GREEN)
                Stat(t("खर्च", "Expense"), rs(s.exp), RED)
                Stat(t("बचत", "Saved"), rs(s.inc - s.exp), BLUE)
            }
        }
        item {
            val mx = maxOf(s.inc, s.exp)
            Bar(t("कमाई", "Income"), s.inc, mx, GREEN)
            Spacer(Modifier.height(6.dp))
            Bar(t("खर्च", "Expense"), s.exp, mx, RED)
        }
        if (byCat.isNotEmpty()) {
            item { Text(t("खर्च किसमें हुआ", "Expense by category"), fontWeight = FontWeight.Bold) }
            items(byCat) { e -> Bar(catName(e.key), e.value, byCat.first().value, Color(0xFFEF6C00)) }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton({
                    val lines = listOf(t("कमाई: ", "Income: ") + rs(s.inc), t("खर्च: ", "Expense: ") + rs(s.exp), "") + rows.map { rowText(it) }
                    pending = makePdf(title, lines); pdfL.launch("MeraHisab_$stamp.pdf")
                }) { Text("PDF") }
                OutlinedButton({ pending = csv(rows).toByteArray(); csvL.launch("MeraHisab_$stamp.csv") }) { Text("Excel/CSV") }
                OutlinedButton({ printRows(ctx, title, rows) }) { Text("🖨 Print") }
            }
        }
        items(rows.reversed(), key = { it.id }) { x ->
            Text(rowText(x), fontSize = 12.sp)
            HorizontalDivider()
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
fun PwDialog(title: String, onCancel: () -> Unit, onOk: (String) -> Unit) {
    var v by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onCancel, title = { Text(title) },
        text = { OutlinedTextField(v, { v = it }, visualTransformation = PasswordVisualTransformation(), singleLine = true,
            label = { Text(t("कम से कम 4 अक्षर", "At least 4 characters")) }) },
        confirmButton = { TextButton({ if (v.length >= 4) onOk(v) }) { Text("OK") } },
        dismissButton = { TextButton(onCancel) { Text(t("रद्द", "Cancel")) } })
}

@Composable
fun SettingsTab(p: Prefs, dao: TxnDao, theme: Int, setTheme: (Int) -> Unit, openBin: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var pwFor by remember { mutableStateOf<String?>(null) }
    var uri by remember { mutableStateOf<Uri?>(null) }
    var pinDlg by remember { mutableStateOf(false) }
    var lastB by remember { mutableLongStateOf(p.lastBackup) }
    var bpw by remember { mutableStateOf("") }
    var autos by remember { mutableStateOf(File(ctx.filesDir, "backups").listFiles()?.sortedByDescending { it.name } ?: emptyList()) }

    val saveL = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { u ->
        if (u != null) scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val data = Crypto.enc(toJson(dao.all()), bpw)
                    ctx.contentResolver.openOutputStream(u)?.use { it.write(data) }
                }.isSuccess
            }
            if (ok) { p.lastBackup = System.currentTimeMillis(); lastB = p.lastBackup }
            toast(ctx, if (ok) t("बैकअप सेव हो गया", "Backup saved") else t("बैकअप नहीं हो पाया", "Backup failed"))
        }
    }
    val openL = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) { uri = u; pwFor = "restore" } }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(t("सेटिंग", "Settings"), style = MaterialTheme.typography.headlineMedium)
        Text(t("भाषा", "Language"), fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(L.hi, { L.hi = true; p.hindi = true }, { Text("हिंदी") })
            FilterChip(!L.hi, { L.hi = false; p.hindi = false }, { Text("English") })
        }
        Text(t("थीम", "Theme"), fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(t("सिस्टम", "System"), t("लाइट", "Light"), t("डार्क", "Dark")).forEachIndexed { i, n ->
                FilterChip(theme == i, { setTheme(i) }, { Text(n) })
            }
        }
        Text(t("सुरक्षा", "Security"), fontWeight = FontWeight.Bold)
        Button({ pinDlg = true }, Modifier.fillMaxWidth().height(52.dp)) { Text("🔒 " + t("PIN लगाएँ / बदलें / हटाएँ", "Set / change / remove PIN")) }
        Text(t("बैकअप", "Backup"), fontWeight = FontWeight.Bold)
        Text(t("आखिरी बैकअप: ", "Last backup: ") + (if (lastB > 0) fmtDate(lastB) else t("अभी नहीं", "never")), fontSize = 13.sp)
        Button({ pwFor = "save" }, Modifier.fillMaxWidth().height(52.dp)) { Text("💾 " + t("बैकअप सेव करें (Google Drive / फोन)", "Save backup (Google Drive / phone)")) }
        Button({ openL.launch(arrayOf("*/*")) }, Modifier.fillMaxWidth().height(52.dp)) { Text("♻ " + t("बैकअप से Restore करें", "Restore from backup")) }
        if (autos.isNotEmpty()) {
            Text(t("ऑटो बैकअप (फोन में, रोज़ अपने आप)", "Auto backups (on phone, daily)"), fontSize = 13.sp)
            autos.forEach { f ->
                TextButton({
                    scope.launch {
                        val n = withContext(Dispatchers.IO) { runCatching { mergeBackup(dao, f.readText()) }.getOrDefault(-1) }
                        toast(ctx, if (n >= 0) t("Restore हुआ: $n रिकॉर्ड", "Restored: $n records") else t("गड़बड़ी", "Error"))
                    }
                }) { Text(f.name) }
            }
        }
        OutlinedButton(openBin, Modifier.fillMaxWidth().height(52.dp)) { Text("🗑 " + t("रिसायकल बिन (हटाए हुए रिकॉर्ड)", "Recycle bin")) }
    }

    if (pwFor != null) PwDialog(
        if (pwFor == "save") t("बैकअप का पासवर्ड बनाएँ (याद रखें!)", "Set backup password (remember it!)") else t("बैकअप का पासवर्ड", "Backup password"),
        { pwFor = null }
    ) { pw ->
        val mode = pwFor; pwFor = null
        if (mode == "save") {
            bpw = pw
            saveL.launch("MeraHisab_" + SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date()) + ".mhb")
        } else {
            val u = uri
            if (u != null) scope.launch {
                val n = withContext(Dispatchers.IO) {
                    runCatching {
                        val bytes = ctx.contentResolver.openInputStream(u)!!.use { it.readBytes() }
                        mergeBackup(dao, Crypto.dec(bytes, pw))
                    }.getOrDefault(-1)
                }
                toast(ctx, if (n >= 0) t("Restore हुआ: $n रिकॉर्ड", "Restored: $n records") else t("पासवर्ड या फाइल गलत", "Wrong password or file"))
            }
        }
    }

    if (pinDlg) {
        var old by remember { mutableStateOf("") }
        var nw by remember { mutableStateOf("") }
        val kb = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
        AlertDialog(onDismissRequest = { pinDlg = false }, title = { Text("PIN") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (p.hasPin()) OutlinedTextField(old, { old = it.filter { c -> c.isDigit() } }, label = { Text(t("पुराना PIN", "Old PIN")) },
                        visualTransformation = PasswordVisualTransformation(), keyboardOptions = kb, singleLine = true)
                    OutlinedTextField(nw, { nw = it.filter { c -> c.isDigit() }.take(8) },
                        label = { Text(t("नया PIN (हटाने के लिए खाली छोड़ें)", "New PIN (empty = remove)")) },
                        visualTransformation = PasswordVisualTransformation(), keyboardOptions = kb, singleLine = true)
                }
            },
            confirmButton = {
                TextButton({
                    if (p.hasPin() && !p.check(old)) toast(ctx, t("पुराना PIN गलत", "Wrong old PIN"))
                    else if (nw.isBlank()) { p.clearPin(); pinDlg = false; toast(ctx, t("PIN हट गया", "PIN removed")) }
                    else if (nw.length < 4) toast(ctx, t("PIN कम से कम 4 अंक का हो", "PIN needs 4+ digits"))
                    else { p.setPin(nw); pinDlg = false; toast(ctx, t("PIN सेव हुआ", "PIN saved")) }
                }) { Text("OK") }
            },
            dismissButton = { TextButton({ pinDlg = false }) { Text(t("रद्द", "Cancel")) } })
    }
}

@Composable
fun BinScreen(dao: TxnDao, back: () -> Unit) {
    val flow = remember { dao.bin() }
    val bin by flow.collectAsState(emptyList())
    val scope = rememberCoroutineScope()
    var purge by remember { mutableStateOf<Txn?>(null) }
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(back) { Text("← " + t("वापस", "Back")) }
            Text(t("रिसायकल बिन", "Recycle bin"), style = MaterialTheme.typography.titleLarge)
        }
        if (bin.isEmpty()) Text(t("कुछ नहीं है", "Empty"), Modifier.padding(16.dp))
        LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(bin, key = { it.id }) { x ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(rowText(x), fontSize = 13.sp)
                        Row {
                            TextButton({ scope.launch { dao.put(x.copy(deleted = false, updated = System.currentTimeMillis())) } }) { Text("♻ " + t("वापस लाएँ", "Restore")) }
                            TextButton({ purge = x }) { Text("❌ " + t("हमेशा के लिए हटाएँ", "Delete forever")) }
                        }
                    }
                }
            }
        }
    }
    purge?.let { x ->
        AlertDialog(onDismissRequest = { purge = null },
            title = { Text(t("पक्का हटाएँ?", "Delete forever?")) },
            text = { Text(t("यह वापस नहीं आएगा।", "This cannot be undone.")) },
            confirmButton = { TextButton({ scope.launch { dao.purge(x.id) }; purge = null }) { Text(t("हाँ, हटाएँ", "Yes, delete")) } },
            dismissButton = { TextButton({ purge = null }) { Text(t("नहीं", "No")) } })
    }
}
