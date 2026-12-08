@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.mera.hisab

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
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
import java.util.*

object L { var hi by mutableStateOf(true) }
fun t(hi: String, en: String) = if (L.hi) hi else en
fun toast(c: Context, s: String) = Toast.makeText(c, s, Toast.LENGTH_SHORT).show()

val GREEN = Color(0xFF2E7D32)
val RED = Color(0xFFC62828)
val BLUE = Color(0xFF1565C0)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { App() }
    }
}

@Composable
fun App() {
    val ctx = LocalContext.current
    val p = remember { Prefs(ctx) }
    var theme by remember { mutableIntStateOf(p.theme) }
    remember { L.hi = p.hindi; 0 }
    val dark = when (theme) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }
    MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
        Surface(Modifier.fillMaxSize()) {
            var ok by remember { mutableStateOf(!p.hasPin()) }
            if (!ok) Lock(p) { ok = true }
            else Main(p, theme) { theme = it; p.theme = it }
        }
    }
}

@Composable
fun Lock(p: Prefs, onOk: () -> Unit) {
    var pin by remember { mutableStateOf("") }
    var err by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        Text("🔒", fontSize = 56.sp)
        Text("मेरा हिसाब", style = MaterialTheme.typography.headlineLarge)
        Spacer(Modifier.height(24.dp))
        OutlinedTextField(pin, { pin = it.filter { c -> c.isDigit() }.take(8); err = false },
            label = { Text(t("PIN डालें", "Enter PIN")) },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            isError = err, singleLine = true)
        Button({ if (p.check(pin)) onOk() else err = true },
            Modifier.padding(top = 16.dp).fillMaxWidth().height(56.dp)) { Text(t("खोलें", "Open"), fontSize = 18.sp) }
    }
}

@Composable
fun Main(p: Prefs, theme: Int, setTheme: (Int) -> Unit) {
    val ctx = LocalContext.current
    val dao = remember { Db.get(ctx).dao() }
    val liveFlow = remember { dao.live() }
    val scope = rememberCoroutineScope()
    val list by liveFlow.collectAsState(emptyList())
    var tab by remember { mutableIntStateOf(0) }
    var form by remember { mutableStateOf<Txn?>(null) }
    var person by remember { mutableStateOf<String?>(null) }
    var del by remember { mutableStateOf<Txn?>(null) }
    var showBin by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { autoBackup(ctx, dao, p) } }
    BackHandler(form != null || person != null || showBin) {
        if (form != null) form = null else if (showBin) showBin = false else person = null
    }
    val names = remember(list) { list.map { it.person }.filter { it.isNotBlank() }.distinct() }

    when {
        form != null -> TxnForm(form!!, names, { form = null }) { x -> scope.launch { dao.put(x) }; form = null }
        showBin -> BinScreen(dao) { showBin = false }
        else -> Scaffold(
            bottomBar = {
                NavigationBar {
                    listOf("🏠" to t("होम", "Home"), "📒" to t("लेन-देन", "Txns"), "👥" to t("खाते", "Khata"),
                        "📊" to t("रिपोर्ट", "Report"), "⚙️" to t("सेटिंग", "Settings")
                    ).forEachIndexed { i, (e, n) ->
                        NavigationBarItem(tab == i && person == null, { tab = i; person = null },
                            { Text(e, fontSize = 20.sp) }, label = { Text(n, fontSize = 11.sp) })
                    }
                }
            },
            floatingActionButton = {
                if (tab < 3) ExtendedFloatingActionButton(onClick = {
                    form = if (person != null) Txn(type = "LEND", amount = 0.0, person = person!!) else Txn(type = "EXPENSE", amount = 0.0)
                }) { Text("＋ " + t("नया लेन-देन", "New entry"), fontSize = 16.sp) }
            }
        ) { pad ->
            Box(Modifier.padding(pad).fillMaxSize()) {
                if (person != null) PersonDetail(person!!, list, { form = it }, { del = it }) { person = null }
                else when (tab) {
                    0 -> Dashboard(list, { form = it }, { del = it })
                    1 -> TxnTab(list, { form = it }, { del = it })
                    2 -> PersonsTab(list) { person = it }
                    3 -> ReportsTab(list)
                    else -> SettingsTab(p, dao, theme, setTheme) { showBin = true }
                }
            }
        }
    }

    del?.let { x ->
        AlertDialog(onDismissRequest = { del = null },
            title = { Text(t("रिकॉर्ड हटाएँ?", "Delete record?")) },
            text = { Text(t("यह रिसायकल बिन में जाएगा, वहाँ से वापस ला सकते हैं।", "It goes to the recycle bin; you can restore it.")) },
            confirmButton = {
                TextButton({ scope.launch { dao.put(x.copy(deleted = true, updated = System.currentTimeMillis())) }; del = null }) { Text(t("हटाएँ", "Delete")) }
            },
            dismissButton = { TextButton({ del = null }) { Text(t("नहीं", "No")) } })
    }
}

@Composable
fun RowScope.Stat(label: String, value: String, color: Color) {
    Card(Modifier.weight(1f)) {
        Column(Modifier.padding(12.dp)) {
            Text(label, fontSize = 12.sp)
            Text(value, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = color)
        }
    }
}

@Composable
fun Dashboard(list: List<Txn>, onEdit: (Txn) -> Unit, onDel: (Txn) -> Unit) {
    val s = summarize(list)
    val (a, b) = periodRange(2, 0)
    val m = summarize(list.filter { it.time in a..b })
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text("मेरा हिसाब", style = MaterialTheme.typography.headlineMedium) }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(t("वर्तमान बैलेंस", "Current balance"))
                    Text(rs(s.bal), fontSize = 32.sp, fontWeight = FontWeight.Bold, color = if (s.bal >= 0) GREEN else RED)
                }
            }
        }
        item { Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            Stat(t("कुल कमाई", "Total income"), rs(s.inc), GREEN)
            Stat(t("कुल खर्च", "Total expense"), rs(s.exp), RED) } }
        item { Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            Stat(t("इस महीने कमाई", "Income this month"), rs(m.inc), GREEN)
            Stat(t("इस महीने खर्च", "Expense this month"), rs(m.exp), RED) } }
        item { Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            Stat(t("उधार दिया (वापस आना बाकी)", "Lent (to receive)"), rs(s.lent), BLUE)
            Stat(t("उधार लिया (चुकाना बाकी)", "Borrowed (to pay)"), rs(s.borrowed), RED) } }
        item { Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            Stat(t("पारिवारिक कर्ज बाकी", "Family debt left"), rs(s.famDebt), RED)
            Stat(t("कुल कर्ज बाकी", "Total debt left"), rs(s.borrowed + s.famDebt), RED) } }
        item { Text(t("हाल के लेन-देन", "Recent transactions"), style = MaterialTheme.typography.titleMedium) }
        items(list.take(10), key = { it.id }) { TxnRow(it, onEdit, onDel) }
        item { Spacer(Modifier.height(72.dp)) }
    }
}

@Composable
fun TxnRow(x: Txn, onEdit: (Txn) -> Unit, onDel: (Txn) -> Unit) {
    val plus = x.type in listOf("INCOME", "LEND_BACK", "BORROW")
    Card(Modifier.fillMaxWidth().clickable { onEdit(x) }) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(typeName(x.type) + (if (x.category.isNotBlank()) " • " + catName(x.category) else ""), fontWeight = FontWeight.Bold)
                if (x.person.isNotBlank()) Text("👤 " + x.person)
                if (x.items.isNotBlank()) Text(itemsText(x.items), fontSize = 13.sp)
                if (x.note.isNotBlank()) Text(x.note, fontSize = 13.sp)
                Text(fmtDate(x.time) + (if (x.receipt.isNotBlank()) "  📎" else ""), fontSize = 12.sp)
            }
            Text((if (plus) "+" else "-") + rs(x.amount), color = if (plus) GREEN else RED, fontWeight = FontWeight.Bold)
            TextButton({ onDel(x) }) { Text("🗑") }
        }
    }
}

@Composable
fun TxnTab(list: List<Txn>, onEdit: (Txn) -> Unit, onDel: (Txn) -> Unit) {
    var q by remember { mutableStateOf("") }
    var f by remember { mutableStateOf("ALL") }
    val shown = list.filter { x ->
        (f == "ALL" || x.type == f) && (q.isBlank() ||
            listOf(x.person, x.note, x.category, catName(x.category), x.items, x.amount.toString()).any { it.contains(q, true) })
    }
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(12.dp, 8.dp),
            placeholder = { Text("🔍 " + t("खोजें (नाम, चीज़, रकम…)", "Search (name, item, amount…)")) }, singleLine = true)
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(listOf("ALL") + TYPES) { k ->
                FilterChip(f == k, { f = k }, { Text(if (k == "ALL") t("सभी", "All") else typeName(k)) })
            }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(shown, key = { it.id }) { TxnRow(it, onEdit, onDel) }
            item { Spacer(Modifier.height(72.dp)) }
        }
    }
}

fun pickDateTime(ctx: Context, init: Long, onPick: (Long) -> Unit) {
    val c = Calendar.getInstance().apply { timeInMillis = if (init > 0) init else System.currentTimeMillis() }
    DatePickerDialog(ctx, { _, y, m, d ->
        TimePickerDialog(ctx, { _, h, mi ->
            val r = Calendar.getInstance(); r.set(y, m, d, h, mi, 0); onPick(r.timeInMillis)
        }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), false).show()
    }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
}

fun saveReceipt(ctx: Context, u: Uri): String {
    val dir = File(ctx.filesDir, "receipts").apply { mkdirs() }
    val f = File(dir, UUID.randomUUID().toString() + ".jpg")
    ctx.contentResolver.openInputStream(u)?.use { i -> f.outputStream().use { o -> i.copyTo(o) } }
    return f.absolutePath
}

@Composable
fun Thumb(path: String) {
    val bmp = remember(path) {
        runCatching { BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = 4 }) }.getOrNull()
    }
    if (bmp != null) Image(bmp.asImageBitmap(), null, Modifier.height(160.dp))
}

@Composable
fun CheckRow(label: String, v: Boolean, on: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { on(!v) }, verticalAlignment = Alignment.CenterVertically) {
        Checkbox(v, { on(it) }); Text(label)
    }
}

@Composable
fun TxnForm(init: Txn, names: List<String>, onBack: () -> Unit, onSave: (Txn) -> Unit) {
    val ctx = LocalContext.current
    var type by remember { mutableStateOf(init.type) }
    var amt by remember {
        mutableStateOf(if (init.amount > 0) java.math.BigDecimal.valueOf(init.amount).stripTrailingZeros().toPlainString() else "")
    }
    var cat by remember { mutableStateOf(init.category) }
    var person by remember { mutableStateOf(init.person) }
    var note by remember { mutableStateOf(init.note) }
    var time by remember { mutableLongStateOf(init.time) }
    var due by remember { mutableLongStateOf(init.dueDate) }
    var interest by remember { mutableStateOf(if (init.interest > 0) init.interest.toString() else "") }
    var inBal by remember { mutableStateOf(init.inBalance) }
    var fam by remember { mutableStateOf(init.family) }
    var receipt by remember { mutableStateOf(init.receipt) }
    val items = remember { mutableStateListOf<Pair<String, Double>>().also { it.addAll(parseItems(init.items)) } }
    var iName by remember { mutableStateOf("") }
    var iAmt by remember { mutableStateOf("") }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { u -> if (u != null) receipt = saveReceipt(ctx, u) }
    val useItems = type == "EXPENSE" && items.isNotEmpty()
    val total = if (useItems) items.sumOf { it.second } else (amt.toDoubleOrNull() ?: 0.0)
    val dec = KeyboardOptions(keyboardType = KeyboardType.Decimal)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onBack) { Text("← " + t("वापस", "Back")) }
            Text(t("लेन-देन", "Entry"), style = MaterialTheme.typography.titleLarge)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TYPES.forEach { k -> FilterChip(type == k, { if (type != k) { type = k; cat = "" } }, { Text(typeName(k)) }) }
        }
        if (type == "EXPENSE") {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(t("किस चीज़ में कितना खर्च हुआ (वैकल्पिक)", "What was spent on what (optional)"), fontWeight = FontWeight.Bold)
                    items.forEachIndexed { i, (n, a) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(n + " — " + rs(a), Modifier.weight(1f))
                            TextButton({ items.removeAt(i) }) { Text("✕") }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(iName, { iName = it }, Modifier.weight(2f), label = { Text(t("चीज़", "Item")) }, singleLine = true)
                        OutlinedTextField(iAmt, { iAmt = it.filter { c -> c.isDigit() || c == '.' } }, Modifier.weight(1f),
                            label = { Text("₹") }, keyboardOptions = dec, singleLine = true)
                    }
                    Button({
                        val v = iAmt.toDoubleOrNull()
                        if (iName.isNotBlank() && v != null && v > 0) { items.add(iName.trim() to v); iName = ""; iAmt = "" }
                    }) { Text("➕ " + t("चीज़ जोड़ें", "Add item")) }
                    if (items.isNotEmpty()) Text(t("कुल: ", "Total: ") + rs(total), fontWeight = FontWeight.Bold)
                }
            }
        }
        OutlinedTextField(amt, { amt = it.filter { c -> c.isDigit() || c == '.' } }, Modifier.fillMaxWidth(),
            label = { Text(t("रकम (₹)", "Amount (₹)")) }, keyboardOptions = dec, singleLine = true, enabled = !useItems)
        if (type == "INCOME" || type == "EXPENSE") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (if (type == "INCOME") INC else EXP).forEach { (hi, en) ->
                    FilterChip(cat == hi, { cat = hi }, { Text(t(hi, en)) })
                }
            }
        }
        OutlinedTextField(person, { person = it }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text(when (type) {
                "INCOME" -> t("किस ठेकेदार से मिला", "Paid by (contractor)")
                "EXPENSE" -> t("किसे दिया (वैकल्पिक)", "Paid to (optional)")
                else -> t("व्यक्ति का नाम", "Person name") }) })
        val sug = names.filter { it.contains(person, true) && it != person }.take(5)
        if (sug.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            sug.forEach { n -> AssistChip({ person = n }, { Text(n) }) }
        }
        OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), label = { Text(t("विवरण", "Note")) })
        OutlinedButton({ pickDateTime(ctx, time) { time = it } }, Modifier.fillMaxWidth()) { Text("📅 " + fmtDate(time)) }
        if (isLoan(type)) {
            OutlinedButton({ pickDateTime(ctx, due) { due = it } }, Modifier.fillMaxWidth()) {
                Text("⏰ " + t("भुगतान की तारीख: ", "Due date: ") + (if (due > 0) fmtDate(due) else t("चुनें", "pick")))
            }
            OutlinedTextField(interest, { interest = it.filter { c -> c.isDigit() || c == '.' } }, Modifier.fillMaxWidth(),
                label = { Text(t("ब्याज % (यदि लागू)", "Interest % (if any)")) }, keyboardOptions = dec, singleLine = true)
            CheckRow(t("पारिवारिक / पुराना पारिवारिक कर्ज", "Family / old family debt"), fam) { fam = it }
            CheckRow(t("बैलेंस में जोड़ें (पुराने हिसाब के लिए बंद करें)", "Count in balance (turn off for old accounts)"), inBal) { inBal = it }
        }
        OutlinedButton({ pick.launch("image/*") }, Modifier.fillMaxWidth()) { Text("📷 " + t("फोटो / रसीद जोड़ें", "Add photo / receipt")) }
        if (receipt.isNotBlank()) {
            Thumb(receipt)
            TextButton({ receipt = "" }) { Text(t("फोटो हटाएँ", "Remove photo")) }
        }
        Button({
            val err = when {
                total <= 0.0 -> t("रकम डालें", "Enter amount")
                isLoan(type) && person.isBlank() -> t("व्यक्ति का नाम डालें", "Enter person name")
                else -> null
            }
            if (err != null) toast(ctx, err)
            else onSave(init.copy(
                type = type, amount = total, category = cat, person = person.trim(), note = note.trim(),
                items = if (type == "EXPENSE") encodeItems(items) else "", time = time,
                dueDate = if (isLoan(type)) due else 0L,
                interest = if (isLoan(type)) (interest.toDoubleOrNull() ?: 0.0) else 0.0,
                inBalance = if (isLoan(type)) inBal else true, family = isLoan(type) && fam,
                receipt = receipt, updated = System.currentTimeMillis()))
        }, Modifier.fillMaxWidth().height(56.dp)) { Text(t("सेव करें", "Save"), fontSize = 18.sp) }
        Spacer(Modifier.height(24.dp))
    }
}
