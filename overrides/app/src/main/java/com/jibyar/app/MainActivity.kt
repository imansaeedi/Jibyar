package com.jibyar.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.gson.Gson
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import java.security.MessageDigest
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Bg = Color(0xFF080D1B)
private val Panel = Color(0xFF111B2E)
private val Panel2 = Color(0xFF202D49)
private val Mint = Color(0xFF76E8CC)
private val Violet = Color(0xFF9B8CFF)
private val Muted = Color(0xFF9AAAC0)
private val Red = Color(0xFFFF788C)
private val White = Color(0xFFF5F7FF)

data class Entry(val id: Long, val title: String, val amount: Long, val category: String, val isIncome: Boolean, val date: String)
data class Debt(val id: Long, val title: String, val amount: Long, val paid: Long, val isOwedToMe: Boolean, val dueDate: String) {
    val remaining: Long get() = (amount - paid).coerceAtLeast(0L)
}
data class SavingsGoal(val id: Long, val title: String, val target: Long, val saved: Long, val dueDate: String) {
    val remaining: Long get() = (target - saved).coerceAtLeast(0L)
}
data class BackupData(val version: Int = 2, val entries: List<Entry>? = emptyList(), val debts: List<Debt>? = emptyList(), val goals: List<SavingsGoal>? = emptyList(), val exportedAt: Long = System.currentTimeMillis())

class MainActivity : ComponentActivity() {
    private var csvPending = ""
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("jibyar_data", MODE_PRIVATE)
        val gson = Gson()
        val type = object : TypeToken<MutableList<Entry>>() {}.type
        val initial: List<Entry> = try { gson.fromJson(prefs.getString("entries", "[]"), type) ?: emptyList<Entry>() } catch (_: Exception) { emptyList() }
        val debtType = object : TypeToken<MutableList<Debt>>() {}.type
        val initialDebts: List<Debt> = try { gson.fromJson(prefs.getString("debts", "[]"), debtType) ?: emptyList<Debt>() } catch (_: Exception) { emptyList() }
        val goalType = object : TypeToken<MutableList<SavingsGoal>>() {}.type
        val initialGoals: List<SavingsGoal> = try { gson.fromJson(prefs.getString("goals", "[]"), goalType) ?: emptyList<SavingsGoal>() } catch (_: Exception) { emptyList() }
        val restored = mutableStateOf<String?>(null)
        val backup = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri != null) runCatching {
                val rows = gson.fromJson<List<Entry>>(prefs.getString("entries", "[]") ?: "[]", type) ?: emptyList()
                val debts = gson.fromJson<List<Debt>>(prefs.getString("debts", "[]") ?: "[]", debtType) ?: emptyList()
                val goals = gson.fromJson<List<SavingsGoal>>(prefs.getString("goals", "[]") ?: "[]", goalType) ?: emptyList()
                val snapshot = gson.toJson(BackupData(entries = rows, debts = debts, goals = goals))
                contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(snapshot) }
            }
        }
        val restore = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) runCatching {
                restored.value = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: "[]"
            }
        }
        val csv = registerForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
            if (uri != null) runCatching { contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(csvPending) } }
        }
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Mint, background = Bg, surface = Panel, onSurface = White)) {
                JibyarApp(initial, initialDebts, initialGoals, restored.value, prefs,
                    { backup.launch("Jibyar-backup.json") },
                    { restore.launch(arrayOf("application/json", "text/*")) },
                    { rows -> csvPending = rows; csv.launch("Jibyar-transactions.csv") })
            }
        }
    }
}

@Composable
private fun JibyarApp(initial: List<Entry>, initialDebts: List<Debt>, initialGoals: List<SavingsGoal>, restored: String?, prefs: android.content.SharedPreferences,
                      backup: () -> Unit, restore: () -> Unit, exportCsv: (String) -> Unit) {
    val entries = remember { mutableStateListOf<Entry>().also { it.addAll(initial) } }
    val debts = remember { mutableStateListOf<Debt>().also { it.addAll(initialDebts) } }
    val goals = remember { mutableStateListOf<SavingsGoal>().also { it.addAll(initialGoals) } }
    var showGoalDialog by remember { mutableStateOf(false) }
    var contributingGoal by remember { mutableStateOf<SavingsGoal?>(null) }
    var showDebtDialog by remember { mutableStateOf(false) }
    var settlingDebt by remember { mutableStateOf<Debt?>(null) }
    var page by remember { mutableStateOf("خانه") }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("همه") }
    var editing by remember { mutableStateOf<Entry?>(null) }
    var showEntry by remember { mutableStateOf(false) }
    var deleteEntry by remember { mutableStateOf<Entry?>(null) }
    var budgetDialog by remember { mutableStateOf(false) }
    var budgetText by remember { mutableStateOf(prefs.getLong("budget", 0L).takeIf { it > 0 }?.toString() ?: "") }
    var pinHash by remember { mutableStateOf(prefs.getString("pin", "") ?: "") }
    var locked by remember { mutableStateOf(pinHash.isNotBlank()) }
    var pinDialog by remember { mutableStateOf(false) }
    var settingPin by remember { mutableStateOf(false) }
    var splash by remember { mutableStateOf(true) }
    var notice by remember { mutableStateOf("") }

    LaunchedEffect(Unit) { kotlinx.coroutines.delay(2400); splash = false }
    LaunchedEffect(restored) {
        if (restored != null) {
            val gson = Gson()
            val backupObject = runCatching { gson.fromJson(restored, BackupData::class.java) }.getOrNull()
            val legacyRows = if (backupObject?.entries == null) runCatching {
                val parsed = JsonParser.parseString(restored)
                if (parsed.isJsonArray) gson.fromJson<List<Entry>>(restored, object : TypeToken<List<Entry>>() {}.type) else emptyList()
            }.getOrDefault(emptyList()) else emptyList()
            val rows = backupObject?.entries ?: legacyRows
            val restoredDebts = backupObject?.debts ?: emptyList()
            val restoredGoals = backupObject?.goals ?: emptyList()
            entries.clear(); entries.addAll(rows)
            debts.clear(); debts.addAll(restoredDebts)
            goals.clear(); goals.addAll(restoredGoals)
            prefs.edit().putString("entries", gson.toJson(rows))
                .putString("debts", gson.toJson(restoredDebts))
                .putString("goals", gson.toJson(restoredGoals)).apply()
            notice = "پشتیبان کامل بازیابی شد"
        }
    }
    val income = entries.filter { it.isIncome }.sumOf { it.amount }
    val expense = entries.filter { !it.isIncome }.sumOf { it.amount }
    val monthKey = SimpleDateFormat("yyyy/MM", Locale("fa", "IR")).format(Date())
    val monthExpense = entries.filter { !it.isIncome && it.date.startsWith(monthKey) }.sumOf { it.amount }
    val budget = prefs.getLong("budget", 0L)
    val ratio = if (budget > 0) (monthExpense.toFloat() / budget).coerceIn(0f, 1f) else 0f
    val save: () -> Unit = { prefs.edit().putString("entries", Gson().toJson(entries.toList())).apply() }

    CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Rtl) {
        Scaffold(containerColor = Bg, floatingActionButton = {
            if (page == "خانه" || page == "تراکنش‌ها") FloatingActionButton(onClick = { editing = null; showEntry = true }, containerColor = Mint, contentColor = Bg) { Icon(Icons.Default.Add, "افزودن") }
        }, bottomBar = {
            NavigationBar(containerColor = Panel) {
                listOf("خانه" to Icons.Default.Home, "تراکنش‌ها" to Icons.Default.ReceiptLong, "گزارش" to Icons.Default.Analytics, "اهداف" to Icons.Default.Flag, "ابزارها" to Icons.Default.Tune).forEach { (name, icon) ->
                    NavigationBarItem(selected = page == name, onClick = { page = name }, icon = { Icon(icon, null) }, label = { Text(name, fontSize = 9.sp) },
                        colors = NavigationBarItemDefaults.colors(selectedIconColor = Mint, selectedTextColor = Mint, indicatorColor = Panel2, unselectedIconColor = Muted, unselectedTextColor = Muted))
                }
            }
        }) { padding ->
            when (page) {
                "خانه" -> HomePage(Modifier.padding(padding), income - expense, income, expense, monthExpense, entries.takeLast(5).reversed(), budget, ratio, entries,
                    { page = "تراکنش‌ها" }, { editing = it; showEntry = true }, { deleteEntry = it })
                "تراکنش‌ها" -> TransactionsPage(Modifier.padding(padding), entries, query, { query = it }, filter, { filter = it },
                    { editing = it; showEntry = true }, { deleteEntry = it })
                "گزارش" -> ReportsPage(Modifier.padding(padding), income, expense, entries)
                "اهداف" -> GoalsPage(Modifier.padding(padding), goals, { showGoalDialog = true }, { contributingGoal = it }, { goal -> goals.remove(goal); prefs.edit().putString("goals", Gson().toJson(goals.toList())).apply() })
                "بدهی‌ها" -> DebtsPage(Modifier.padding(padding), debts, { showDebtDialog = true }, { settlingDebt = it }, { debt -> debts.remove(debt); prefs.edit().putString("debts", Gson().toJson(debts.toList())).apply() }, { page = "ابزارها" })
                "ابزارها" -> ToolsPage(Modifier.padding(padding), budget, backup, restore, { exportCsv(csvFor(entries)) },
                    { settingPin = true }, { pinHash = ""; prefs.edit().remove("pin").apply(); notice = "قفل غیرفعال شد" }, { budgetText = budget.toString(); budgetDialog = true }, { page = "بدهی‌ها" }, { page = "درباره" })
                "درباره" -> AboutPage(Modifier.padding(padding))
                else -> AboutPage(Modifier.padding(padding))
            }
        }
        if (splash) Splash()
        if (locked && !splash) PinDialog("قفل جیب‌یار", "رمز چهاررقمی را وارد کن", "ورود", false, { pin ->
            if (hash(pin) == pinHash) locked = false else notice = "رمز واردشده صحیح نیست"
        }, {})
        if (settingPin) PinDialog("تنظیم رمز ورود", "یک رمز چهاررقمی انتخاب کن", "فعال‌سازی", true, { pin ->
            pinHash = hash(pin); prefs.edit().putString("pin", pinHash).apply()
            settingPin = false; notice = "قفل برنامه فعال شد"
        }, { settingPin = false })
        if (showGoalDialog) GoalDialog({ showGoalDialog = false }) { goal ->
            goals.add(goal); prefs.edit().putString("goals", Gson().toJson(goals.toList())).apply()
            showGoalDialog = false
        }
        if (contributingGoal != null) GoalContributionDialog(contributingGoal!!, { contributingGoal = null }) { amount ->
            val current = contributingGoal!!
            val updated = current.copy(saved = (current.saved + amount).coerceAtMost(current.target))
            val index = goals.indexOfFirst { it.id == current.id }
            if (index >= 0) goals[index] = updated
            prefs.edit().putString("goals", Gson().toJson(goals.toList())).apply()
            contributingGoal = null
        }
        if (showDebtDialog) DebtDialog({ showDebtDialog = false }) { debt ->
            debts.add(debt); prefs.edit().putString("debts", Gson().toJson(debts.toList())).apply()
            showDebtDialog = false
        }
        if (settlingDebt != null) SettleDebtDialog(settlingDebt!!, { settlingDebt = null }) { amount ->
            val current = settlingDebt!!
            val updated = current.copy(paid = (current.paid + amount).coerceAtMost(current.amount))
            val index = debts.indexOfFirst { it.id == current.id }
            if (index >= 0) debts[index] = updated
            prefs.edit().putString("debts", Gson().toJson(debts.toList())).apply()
            settlingDebt = null
        }
        if (showEntry) EntryDialog(editing, { showEntry = false }, { entry ->
            if (editing == null) entries.add(entry) else {
                val index = entries.indexOfFirst { it.id == editing!!.id }
                if (index >= 0) entries[index] = entry
            }
            save(); showEntry = false; editing = null
        })
        if (deleteEntry != null) AlertDialog(onDismissRequest = { deleteEntry = null }, containerColor = Panel,
            title = { Text("حذف تراکنش؟", color = White) }, text = { Text("این مورد از فهرست حذف خواهد شد.", color = Muted) },
            confirmButton = { TextButton(onClick = { deleteEntry?.let { entries.remove(it) }; save(); deleteEntry = null }) { Text("حذف", color = Red) } },
            dismissButton = { TextButton(onClick = { deleteEntry = null }) { Text("انصراف", color = Muted) } })
        if (budgetDialog) AlertDialog(onDismissRequest = { budgetDialog = false }, containerColor = Panel,
            title = { Text("بودجه ماهانه", color = White) },
            text = { OutlinedTextField(budgetText, { budgetText = it.filter(Char::isDigit) }, label = { Text("سقف هزینه به تومان") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)) },
            confirmButton = { TextButton(onClick = { prefs.edit().putLong("budget", budgetText.toLongOrNull() ?: 0L).apply(); budgetDialog = false }) { Text("ذخیره", color = Mint) } })
        if (notice.isNotBlank()) AlertDialog(onDismissRequest = { notice = "" }, containerColor = Panel, text = { Text(notice, color = White) },
            confirmButton = { TextButton(onClick = { notice = "" }) { Text("باشه", color = Mint) } })
    }
}

@Composable
private fun Splash() {
    var go by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { go = true }
    val scale = animateFloatAsState(if (go) 1f else .65f, tween(900, easing = FastOutSlowInEasing), label = "scale")
    val alpha = animateFloatAsState(if (go) 1f else 0f, tween(900), label = "alpha")
    Box(Modifier.fillMaxSize().background(Bg), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(112.dp).scale(scale.value).alpha(alpha.value).background(Panel2, RoundedCornerShape(34.dp)), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.AccountBalanceWallet, null, tint = Mint, modifier = Modifier.size(64.dp))
            }
            Spacer(Modifier.height(18.dp))
            Text("جیب‌یار", color = White, fontSize = 35.sp, fontWeight = FontWeight.Black, modifier = Modifier.alpha(alpha.value))
            Text("مدیریت هوشمند پول", color = Muted, fontSize = 13.sp, modifier = Modifier.alpha(alpha.value))
            Spacer(Modifier.height(30.dp))
            Text("توسعه‌دهنده: ایمان سعیدی", color = Mint, fontSize = 12.sp, modifier = Modifier.alpha(alpha.value))
        }
        Text("نسخه ۴.۰", color = Muted, fontSize = 10.sp, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 26.dp))
    }
}

@Composable
private fun Heading(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, color = White, fontSize = 25.sp, fontWeight = FontWeight.ExtraBold)
        Text(subtitle, color = Muted, fontSize = 12.sp)
    }
}

@Composable
private fun HomePage(modifier: Modifier, balance: Long, income: Long, expense: Long, monthExpense: Long, recent: List<Entry>, budget: Long, ratio: Float, allEntries: List<Entry>,
                     all: () -> Unit, edit: (Entry) -> Unit, delete: (Entry) -> Unit) {
    val positive = balance >= 0
    LazyColumn(
        modifier.fillMaxSize().background(Bg).padding(horizontal = 17.dp),
        contentPadding = PaddingValues(top = 18.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("سلام، خوش اومدی 👋", color = Muted, fontSize = 12.sp)
                    Text("داشبورد مالی تو", color = White, fontSize = 25.sp, fontWeight = FontWeight.Black)
                }
                Box(Modifier.size(48.dp).background(Panel2, RoundedCornerShape(17.dp)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.AccountBalanceWallet, null, tint = Mint, modifier = Modifier.size(26.dp))
                }
            }
        }
        item {
            Card(shape = RoundedCornerShape(28.dp), colors = CardDefaults.cardColors(containerColor = Panel2), modifier = Modifier.fillMaxWidth()) {
                Box(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFF24385B), Color(0xFF142B43), Panel2)))) {
                    Canvas(Modifier.matchParentSize()) {
                        drawCircle(Mint.copy(alpha = .07f), radius = size.width * .42f, center = androidx.compose.ui.geometry.Offset(size.width * 1.02f, size.height * .08f))
                        drawCircle(Mint.copy(alpha = .045f), radius = size.width * .28f, center = androidx.compose.ui.geometry.Offset(size.width * .86f, size.height * .12f))
                    }
                    Column(Modifier.fillMaxWidth().padding(21.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Wallet, null, tint = Mint, modifier = Modifier.size(19.dp))
                                Spacer(Modifier.width(8.dp)); Text("موجودی خالص ثبت‌شده", color = Muted, fontSize = 12.sp)
                            }
                            Surface(color = (if (positive) Mint else Red).copy(alpha = .13f), shape = RoundedCornerShape(30.dp)) {
                                Text(if (positive) "وضعیت مثبت" else "نیازمند توجه", color = if (positive) Mint else Red, fontSize = 10.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                            }
                        }
                        Spacer(Modifier.height(13.dp))
                        Text(money(balance), color = White, fontSize = 34.sp, fontWeight = FontWeight.Black, letterSpacing = (-1).sp)
                        Text("تومان", color = Muted, fontSize = 11.sp)
                        Spacer(Modifier.height(20.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Surface(Modifier.weight(1f), color = Bg.copy(alpha = .42f), shape = RoundedCornerShape(17.dp)) {
                                Column(Modifier.padding(13.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.TrendingUp, null, tint = Mint, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(5.dp)); Text("کل درآمد", color = Muted, fontSize = 10.sp)
                                    }
                                    Spacer(Modifier.height(7.dp)); Text(money(income), color = Mint, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            Surface(Modifier.weight(1f), color = Bg.copy(alpha = .42f), shape = RoundedCornerShape(17.dp)) {
                                Column(Modifier.padding(13.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.TrendingDown, null, tint = Red, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(5.dp)); Text("کل هزینه", color = Muted, fontSize = 10.sp)
                                    }
                                    Spacer(Modifier.height(7.dp)); Text(money(expense), color = Red, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(17.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("خرج‌و‌مخارج این ماه", color = White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text(if (budget > 0) "میزان مصرف بودجه ماهانه" else "جمع هزینه‌های ثبت‌شده در ماه جاری", color = Muted, fontSize = 10.sp)
                        }
                        Box(Modifier.size(38.dp).background(Panel2, RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.CalendarMonth, null, tint = Mint)
                        }
                    }
                    Spacer(Modifier.height(12.dp)); Text(money(monthExpense) + " تومان", color = White, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold)
                    Spacer(Modifier.height(12.dp))
                    if (budget > 0) {
                        LinearProgressIndicator(progress = { ratio }, modifier = Modifier.fillMaxWidth().height(8.dp), color = if (ratio >= .9f) Red else Mint, trackColor = Panel2)
                        Spacer(Modifier.height(7.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("مصرف‌شده: " + (ratio * 100).toInt() + "٪", color = if (ratio >= .9f) Red else Mint, fontSize = 10.sp)
                            Text("بودجه: " + money(budget), color = Muted, fontSize = 10.sp)
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Lightbulb, null, tint = Mint, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(6.dp)); Text("با تعیین بودجه، کنترل هزینه‌ها دقیق‌تر می‌شود.", color = Muted, fontSize = 10.sp)
                        }
                    }
                }
            }
        }
        item { InsightCard(allEntries, monthExpense, budget) }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("تراکنش‌های اخیر", color = White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text("آخرین تغییرات کیف پولت", color = Muted, fontSize = 10.sp)
                }
                TextButton(onClick = all) { Text("همه تراکنش‌ها  ←", color = Mint, fontSize = 11.sp) }
            }
        }
        if (recent.isEmpty()) item { Empty() }
        else items(recent, key = { it.id }) { EntryRow(it, { edit(it) }, { delete(it) }) }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                Text("جیب‌یار  •  طراحی و توسعه: ایمان سعیدی", color = Muted.copy(alpha = .7f), fontSize = 10.sp)
            }
        }
    }
}


@Composable
private fun InsightCard(entries: List<Entry>, monthExpense: Long, budget: Long) {
    val expenses = entries.filter { !it.isIncome }
    val top = expenses.groupBy { it.category }.mapValues { it.value.sumOf(Entry::amount) }.maxByOrNull { it.value }
    val biggest = expenses.maxByOrNull { it.amount }
    val average = if (expenses.isNotEmpty()) expenses.sumOf { it.amount } / expenses.size else 0L
    val usage = if (budget > 0) (monthExpense.toFloat() / budget).coerceIn(0f, 1f) else 0f
    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(17.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(36.dp).background(Mint.copy(alpha = .13f), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.AutoAwesome, null, tint = Mint)
                }
                Spacer(Modifier.width(9.dp))
                Column {
                    Text("هوش مالی جیب‌یار", color = White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text("چند نکته از الگوی خرج‌کردنت", color = Muted, fontSize = 10.sp)
                }
            }
            if (expenses.isEmpty()) {
                Text("با ثبت چند هزینه، اینجا الگوی خرج‌کردنت و پیشنهادهای کاربردی نمایش داده می‌شود.", color = Muted, fontSize = 11.sp, lineHeight = 18.sp)
            } else {
                if (top != null) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("بیشترین هزینه در دسته", color = Muted, fontSize = 11.sp)
                        Text(top.key + "  •  " + money(top.value) + " تومان", color = White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
                if (biggest != null) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("بزرگ‌ترین تراکنش هزینه", color = Muted, fontSize = 11.sp)
                        Text(biggest.title + "  •  " + money(biggest.amount), color = Red, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("میانگین هر هزینه ثبت‌شده", color = Muted, fontSize = 11.sp)
                    Text(money(average) + " تومان", color = Mint, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                if (budget > 0) {
                    Divider(color = Panel2)
                    Text(when {
                        usage >= 1f -> "بودجه ماهانه‌ات پر شده؛ قبل از هزینه بعدی، اولویت‌ها را مرور کن."
                        usage >= .8f -> "به ۸۰٪ بودجه ماهانه رسیده‌ای؛ کمی محتاط‌تر خرج کن."
                        else -> "تا اینجای ماه در محدوده بودجه ثبت‌شده هستی. همین روند را حفظ کن."
                    }, color = if (usage >= .8f) Red else Mint, fontSize = 11.sp, lineHeight = 18.sp)
                }
            }
        }
    }
}

@Composable
private fun MoneyTile(label: String, amount: Long, color: Color, modifier: Modifier, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Surface(modifier, color = Bg.copy(alpha = .55f), shape = RoundedCornerShape(17.dp)) {
        Column(Modifier.padding(13.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) { Icon(icon, null, tint = color, modifier = Modifier.size(17.dp)); Spacer(Modifier.width(5.dp)); Text(label, color = Muted, fontSize = 11.sp) }
            Spacer(Modifier.height(9.dp)); Text(money(amount), color = color, fontSize = 17.sp, fontWeight = FontWeight.Bold); Text("تومان", color = Muted, fontSize = 10.sp)
        }
    }
}

@Composable
private fun TransactionsPage(modifier: Modifier, entries: List<Entry>, query: String, setQuery: (String) -> Unit, filter: String, setFilter: (String) -> Unit,
                            edit: (Entry) -> Unit, delete: (Entry) -> Unit) {
    val shown = entries.filter { (query.isBlank() || it.title.contains(query, true) || it.category.contains(query, true)) &&
        when (filter) { "درآمد" -> it.isIncome; "هزینه" -> !it.isIncome; else -> true } }.reversed()
    Column(modifier.fillMaxSize().padding(horizontal = 18.dp).padding(top = 22.dp)) {
        Heading("تراکنش‌ها", "تمام دریافت‌ها و پرداخت‌ها در یک نگاه")
        Spacer(Modifier.height(15.dp))
        OutlinedTextField(query, setQuery, Modifier.fillMaxWidth(), placeholder = { Text("جست‌وجوی عنوان یا دسته‌بندی") },
            leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true, shape = RoundedCornerShape(16.dp))
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("همه", "درآمد", "هزینه").forEach { FilterChip(selected = filter == it, onClick = { setFilter(it) }, label = { Text(it) }) } }
        Spacer(Modifier.height(8.dp))
        if (shown.isEmpty()) Empty() else LazyColumn(verticalArrangement = Arrangement.spacedBy(9.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
            items(shown, key = { it.id }) { EntryRow(it, { edit(it) }, { delete(it) }) }
        }
    }
}

@Composable
private fun ReportsPage(modifier: Modifier, income: Long, expense: Long, entries: List<Entry>) {
    val total = (income + expense).coerceAtLeast(1L)
    Column(modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(15.dp)) {
        Heading("گزارش مالی", "تصویر روشن‌تری از جریان پولت داشته باش")
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.fillMaxWidth().padding(18.dp)) {
                Text("نسبت درآمد به هزینه", color = White, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(18.dp))
                Canvas(Modifier.fillMaxWidth().height(14.dp)) {
                    drawRoundRect(Panel2, cornerRadius = androidx.compose.ui.geometry.CornerRadius(20f))
                    drawRoundRect(Mint, size = androidx.compose.ui.geometry.Size(size.width * income.toFloat() / total, size.height), cornerRadius = androidx.compose.ui.geometry.CornerRadius(20f))
                }
                Spacer(Modifier.height(15.dp)); ReportLine("مجموع درآمد", income, Mint); ReportLine("مجموع هزینه", expense, Red)
                Divider(color = Panel2, modifier = Modifier.padding(vertical = 10.dp)); ReportLine("تعداد تراکنش‌ها", entries.size.toLong(), White)
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.padding(18.dp)) {
                Text("هزینه بر اساس دسته‌بندی", color = White, fontWeight = FontWeight.Bold); Spacer(Modifier.height(12.dp))
                val groups = entries.filter { !it.isIncome }.groupBy { it.category }.mapValues { it.value.sumOf(Entry::amount) }.toList().sortedByDescending { it.second }
                if (groups.isEmpty()) Text("با ثبت هزینه‌ها، گزارش اینجا نمایش داده می‌شود.", color = Muted, fontSize = 12.sp)
                groups.forEach { ReportLine(it.first, it.second, Red) }
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.padding(18.dp)) {
                Text("تراز مالی", color = White, fontWeight = FontWeight.Bold)
                Text(money(income - expense) + " تومان", color = if (income >= expense) Mint else Red, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}

@Composable
private fun ReportLine(label: String, amount: Long, color: Color) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = Muted, fontSize = 12.sp)
        Text(if (label == "تعداد تراکنش‌ها") money(amount) + " عدد" else money(amount) + " تومان", color = color, fontWeight = FontWeight.Bold, fontSize = 12.sp)
    }
}

@Composable
private fun ToolsPage(modifier: Modifier, budget: Long, backup: () -> Unit, restore: () -> Unit, csv: () -> Unit,
                      setPin: () -> Unit, removePin: () -> Unit, editBudget: () -> Unit, openDebts: () -> Unit, openAbout: () -> Unit) {
    Column(modifier.fillMaxSize().padding(20.dp)) {
        Heading("ابزارهای جیب‌یار", "تنظیمات و امکانات کاربردی")
        Spacer(Modifier.height(16.dp))
        Tool(Icons.Default.Flag, "بودجه‌بندی ماهانه", if (budget > 0) "سقف فعلی: " + money(budget) + " تومان" else "برای هزینه‌هایت سقف تعیین کن", editBudget)
        Tool(Icons.Default.Handshake, "مدیریت بدهی و طلب", "ثبت بدهی، طلب و تسویه مرحله‌ای", openDebts)
        Tool(Icons.Default.FileDownload, "پشتیبان‌گیری کامل", "ذخیره تراکنش‌ها، بدهی‌ها و اهداف در یک فایل", backup)
        Tool(Icons.Default.Restore, "بازیابی اطلاعات", "بازگردانی فایل پشتیبان جیب‌یار", restore)
        Tool(Icons.Default.TableChart, "خروجی CSV", "قابل بازشدن در Excel و Google Sheets", csv)
        Tool(Icons.Default.Lock, "تنظیم رمز ورود", "قفل محلی چهاررقمی برای ورود به برنامه", setPin)
        Tool(Icons.Default.LockOpen, "حذف قفل برنامه", "غیرفعال‌کردن رمز ورود", removePin)
        Tool(Icons.Default.Info, "درباره جیب‌یار", "نسخه برنامه و اطلاعات سازنده", openAbout)
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp), modifier = Modifier.padding(top = 8.dp)) {
            Column(Modifier.padding(15.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Default.PrivacyTip, null, tint = Mint); Spacer(Modifier.width(8.dp)); Text("حریم خصوصی", color = White, fontWeight = FontWeight.Bold) }
                Spacer(Modifier.height(8.dp))
                Text("اطلاعات مالی در حافظه محلی همین دستگاه ذخیره می‌شود و این نسخه برای ارسال خودکار اطلاعات به سرور طراحی نشده است. برای جلوگیری از ازدست‌رفتن داده‌ها، مرتب پشتیبان بگیر.", color = Muted, fontSize = 11.sp, lineHeight = 18.sp)
            }
        }
    }
}




@Composable
private fun GoalsPage(modifier: Modifier, goals: List<SavingsGoal>, add: () -> Unit, contribute: (SavingsGoal) -> Unit, delete: (SavingsGoal) -> Unit) {
    val totalTarget = goals.sumOf { it.target }
    val totalSaved = goals.sumOf { it.saved }
    Column(modifier.fillMaxSize().padding(horizontal = 18.dp).padding(top = 20.dp)) {
        Heading("هدف‌های پس‌انداز", "برای چیزهایی که واقعاً برات مهم‌اند برنامه بساز")
        Spacer(Modifier.height(15.dp))
        Card(colors = CardDefaults.cardColors(containerColor = Panel2), shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp)) {
                Text("مجموع پس‌انداز هدف‌ها", color = Muted, fontSize = 12.sp)
                Spacer(Modifier.height(7.dp))
                Text(money(totalSaved) + " تومان", color = White, fontSize = 27.sp, fontWeight = FontWeight.Black)
                Text("از " + money(totalTarget) + " تومان هدف تعیین‌شده", color = Muted, fontSize = 11.sp)
                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(progress = { if (totalTarget > 0) (totalSaved.toFloat() / totalTarget).coerceIn(0f,1f) else 0f }, modifier = Modifier.fillMaxWidth().height(8.dp), color = Mint, trackColor = Panel)
            }
        }
        Spacer(Modifier.height(14.dp))
        Button(onClick = add, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Bg)) {
            Icon(Icons.Default.Add, null); Spacer(Modifier.width(7.dp)); Text("ساخت هدف جدید")
        }
        Spacer(Modifier.height(12.dp))
        if (goals.isEmpty()) {
            Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.Flag, null, tint = Violet, modifier = Modifier.size(40.dp))
                    Spacer(Modifier.height(10.dp))
                    Text("هنوز هدفی نساختی", color = White, fontWeight = FontWeight.Bold)
                    Text("برای خرید، سفر یا هر برنامه‌ای یک هدف پس‌انداز بساز.", color = Muted, fontSize = 11.sp)
                }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                items(goals.sortedByDescending { it.id }, key = { it.id }) { goal ->
                    val progress = if (goal.target > 0) (goal.saved.toFloat() / goal.target).coerceIn(0f,1f) else 0f
                    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(42.dp).background(Violet.copy(alpha=.14f), RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                                    Icon(Icons.Default.Savings, null, tint = Violet)
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(goal.title, color = White, fontWeight = FontWeight.Bold)
                                    Text("مهلت: " + goal.dueDate, color = Muted, fontSize = 10.sp)
                                }
                                IconButton(onClick = { delete(goal) }) { Icon(Icons.Default.DeleteOutline, "حذف هدف", tint = Muted) }
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("پس‌انداز: " + money(goal.saved), color = Mint, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                Text("هدف: " + money(goal.target), color = Muted, fontSize = 11.sp)
                            }
                            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(7.dp), color = Violet, trackColor = Panel2)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(if (goal.remaining == 0L) "هدف تکمیل شد 🎉" else money(goal.remaining) + " تومان تا هدف", color = if (goal.remaining == 0L) Mint else Muted, fontSize = 10.sp)
                                TextButton(enabled = goal.remaining > 0, onClick = { contribute(goal) }) { Text("ثبت پس‌انداز", color = Mint) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GoalDialog(dismiss: () -> Unit, save: (SavingsGoal) -> Unit) {
    var title by remember { mutableStateOf("") }
    var target by remember { mutableStateOf("") }
    var due by remember { mutableStateOf("بدون مهلت") }
    AlertDialog(onDismissRequest = dismiss, containerColor = Panel,
        title = { Text("ساخت هدف پس‌انداز", color = White) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            OutlinedTextField(title, { title = it }, label = { Text("عنوان هدف؛ مثلاً خرید لپ‌تاپ") }, singleLine = true)
            OutlinedTextField(target, { target = it.filter(Char::isDigit) }, label = { Text("مبلغ هدف به تومان") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
            OutlinedTextField(due, { due = it }, label = { Text("مهلت (اختیاری)") }, singleLine = true)
        } },
        confirmButton = { TextButton(enabled = title.isNotBlank() && (target.toLongOrNull() ?: 0L) > 0, onClick = { save(SavingsGoal(System.currentTimeMillis(), title.trim(), target.toLong(), 0L, due.ifBlank { "بدون مهلت" })) }) { Text("ذخیره هدف", color = Mint) } },
        dismissButton = { TextButton(onClick = dismiss) { Text("انصراف", color = Muted) } })
}

@Composable
private fun GoalContributionDialog(goal: SavingsGoal, dismiss: () -> Unit, confirm: (Long) -> Unit) {
    var amount by remember(goal.id, goal.saved) { mutableStateOf(goal.remaining.toString()) }
    AlertDialog(onDismissRequest = dismiss, containerColor = Panel,
        title = { Text("افزودن به " + goal.title, color = White) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("مانده تا هدف: " + money(goal.remaining) + " تومان", color = Muted, fontSize = 12.sp)
            OutlinedTextField(amount, { amount = it.filter(Char::isDigit) }, label = { Text("مبلغ پس‌انداز جدید") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
        } },
        confirmButton = { TextButton(enabled = (amount.toLongOrNull() ?: 0L) in 1..goal.remaining, onClick = { confirm(amount.toLong()) }) { Text("ثبت پس‌انداز", color = Mint) } },
        dismissButton = { TextButton(onClick = dismiss) { Text("انصراف", color = Muted) } })
}

@Composable
private fun DebtsPage(modifier: Modifier, debts: List<Debt>, add: () -> Unit, settle: (Debt) -> Unit, delete: (Debt) -> Unit, back: () -> Unit) {
    val owedToMe = debts.filter { it.isOwedToMe && it.remaining > 0 }.sumOf { it.remaining }
    val iOwe = debts.filter { !it.isOwedToMe && it.remaining > 0 }.sumOf { it.remaining }
    Column(modifier.fillMaxSize().padding(horizontal = 18.dp).padding(top = 18.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
                Heading("بدهی و طلب", "همه حساب‌های باز، مرتب و شفاف")
            }
            TextButton(onClick = back) { Text("بازگشت", color = Mint) }
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            DebtSummary("طلب من", owedToMe, Mint, Modifier.weight(1f))
            DebtSummary("بدهی من", iOwe, Red, Modifier.weight(1f))
        }
        Spacer(Modifier.height(14.dp))
        Button(onClick = add, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Bg), shape = RoundedCornerShape(15.dp)) {
            Icon(Icons.Default.Add, null); Spacer(Modifier.width(7.dp)); Text("ثبت بدهی یا طلب")
        }
        Spacer(Modifier.height(12.dp))
        if (debts.isEmpty()) {
            Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.Handshake, null, tint = Mint, modifier = Modifier.size(38.dp))
                    Spacer(Modifier.height(9.dp))
                    Text("هنوز حسابی ثبت نکردی", color = White, fontWeight = FontWeight.Bold)
                    Text("با ثبت اولین بدهی یا طلب، مانده حساب‌ها اینجا نمایش داده می‌شود.", color = Muted, fontSize = 11.sp)
                }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(9.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                items(debts.sortedByDescending { it.id }, key = { it.id }) { debt ->
                    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(38.dp).background((if (debt.isOwedToMe) Mint else Red).copy(alpha = .13f), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                                    Icon(if (debt.isOwedToMe) Icons.Default.CallReceived else Icons.Default.CallMade, null, tint = if (debt.isOwedToMe) Mint else Red)
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(debt.title, color = White, fontWeight = FontWeight.Bold)
                                    Text((if (debt.isOwedToMe) "طلب از دیگران" else "بدهی من") + " • سررسید: " + debt.dueDate, color = Muted, fontSize = 10.sp)
                                }
                                IconButton(onClick = { delete(debt) }) { Icon(Icons.Default.DeleteOutline, "حذف", tint = Muted) }
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("مبلغ اولیه: " + money(debt.amount), color = Muted, fontSize = 10.sp)
                                Text("باقی‌مانده: " + money(debt.remaining) + " تومان", color = if (debt.isOwedToMe) Mint else Red, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                            LinearProgressIndicator(progress = { if (debt.amount > 0) debt.paid.toFloat() / debt.amount else 0f }, modifier = Modifier.fillMaxWidth().height(6.dp), color = Mint, trackColor = Panel2)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("تسویه‌شده: " + money(debt.paid), color = Muted, fontSize = 10.sp)
                                TextButton(enabled = debt.remaining > 0, onClick = { settle(debt) }) { Text(if (debt.isOwedToMe) "ثبت دریافت" else "ثبت پرداخت", color = Mint) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DebtSummary(label: String, amount: Long, color: Color, modifier: Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(17.dp)) {
        Column(Modifier.padding(13.dp)) {
            Text(label, color = Muted, fontSize = 11.sp)
            Spacer(Modifier.height(6.dp))
            Text(money(amount), color = color, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
            Text("تومان", color = Muted, fontSize = 9.sp)
        }
    }
}

@Composable
private fun DebtDialog(dismiss: () -> Unit, save: (Debt) -> Unit) {
    var title by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var due by remember { mutableStateOf("بدون سررسید") }
    var isOwedToMe by remember { mutableStateOf(true) }
    AlertDialog(onDismissRequest = dismiss, containerColor = Panel,
        title = { Text("ثبت بدهی یا طلب", color = White) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                FilterChip(selected = isOwedToMe, onClick = { isOwedToMe = true }, label = { Text("از من طلب دارند؟ خیر، طلب من است") })
                FilterChip(selected = !isOwedToMe, onClick = { isOwedToMe = false }, label = { Text("من بدهکارم") })
            }
            OutlinedTextField(title, { title = it }, label = { Text("نام شخص یا توضیح") }, singleLine = true)
            OutlinedTextField(amount, { amount = it.filter(Char::isDigit) }, label = { Text("مبلغ کل به تومان") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
            OutlinedTextField(due, { due = it }, label = { Text("سررسید (مثلاً ۱۴۰۵/۱۰/۱۵)") }, singleLine = true)
        } },
        confirmButton = { TextButton(enabled = title.isNotBlank() && (amount.toLongOrNull() ?: 0L) > 0, onClick = {
            save(Debt(System.currentTimeMillis(), title.trim(), amount.toLong(), 0L, isOwedToMe, due.ifBlank { "بدون سررسید" }))
        }) { Text("ذخیره", color = Mint) } },
        dismissButton = { TextButton(onClick = dismiss) { Text("انصراف", color = Muted) } })
}

@Composable
private fun SettleDebtDialog(debt: Debt, dismiss: () -> Unit, confirm: (Long) -> Unit) {
    var amount by remember(debt.id, debt.paid) { mutableStateOf(debt.remaining.toString()) }
    AlertDialog(onDismissRequest = dismiss, containerColor = Panel,
        title = { Text(if (debt.isOwedToMe) "ثبت دریافت از " + debt.title else "ثبت پرداخت به " + debt.title, color = White) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("مانده حساب: " + money(debt.remaining) + " تومان", color = Muted, fontSize = 12.sp)
            OutlinedTextField(amount, { amount = it.filter(Char::isDigit) }, label = { Text("مبلغ این تسویه") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
        } },
        confirmButton = { TextButton(enabled = (amount.toLongOrNull() ?: 0L) in 1..debt.remaining, onClick = { confirm(amount.toLong()) }) { Text("ثبت تسویه", color = Mint) } },
        dismissButton = { TextButton(onClick = dismiss) { Text("انصراف", color = Muted) } })
}

@Composable
private fun Tool(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, sub: String, click: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(17.dp),
        modifier = Modifier.fillMaxWidth().padding(bottom = 9.dp).clickable { click() }) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).background(Panel2, RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) { Icon(icon, null, tint = Mint) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) { Text(title, color = White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp); Text(sub, color = Muted, fontSize = 10.sp) }
            Icon(Icons.Default.ChevronLeft, null, tint = Muted)
        }
    }
}

@Composable
private fun AboutPage(modifier: Modifier) {
    Column(modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(15.dp)) {
        Heading("درباره جیب‌یار", "ابزاری برای مدیریت آگاهانه پول")
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(24.dp)) {
            Column(Modifier.fillMaxWidth().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(82.dp).background(Panel2, RoundedCornerShape(25.dp)), contentAlignment = Alignment.Center) { Icon(Icons.Default.AccountBalanceWallet, null, tint = Mint, modifier = Modifier.size(42.dp)) }
                Spacer(Modifier.height(14.dp)); Text("جیب‌یار", color = White, fontSize = 25.sp, fontWeight = FontWeight.Black)
                Text("همراه هوشمند مدیریت مالی شخصی", color = Muted, fontSize = 12.sp)
                Divider(color = Panel2, modifier = Modifier.padding(vertical = 20.dp))
                Text("طراحی و توسعه", color = Muted, fontSize = 12.sp); Text("ایمان سعیدی", color = Mint, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp)); Text("نسخه ۴.۰", color = Muted, fontSize = 11.sp)
            }
        }
        Text("جیب‌یار برای ثبت دستی درآمدها و هزینه‌ها و بررسی روند مالی شخصی ساخته شده است. گزارش‌ها بر اساس اطلاعاتی هستند که خودت ثبت می‌کنی.", color = Muted, fontSize = 12.sp, lineHeight = 19.sp)
    }
}

@Composable
private fun EntryRow(entry: Entry, edit: () -> Unit, delete: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth().clickable { edit() }) {
        Row(Modifier.fillMaxWidth().padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).background((if (entry.isIncome) Mint else Red).copy(alpha = .13f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(if (entry.isIncome) Icons.Default.ArrowDownward else Icons.Default.ArrowUpward, null, tint = if (entry.isIncome) Mint else Red)
            }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) { Text(entry.title, color = White, fontWeight = FontWeight.SemiBold); Text(entry.category + " • " + entry.date, color = Muted, fontSize = 10.sp) }
            Column(horizontalAlignment = Alignment.End) { Text((if (entry.isIncome) "+" else "−") + money(entry.amount), color = if (entry.isIncome) Mint else Red, fontWeight = FontWeight.Bold, fontSize = 13.sp); Text("تومان", color = Muted, fontSize = 9.sp) }
            IconButton(onClick = delete) { Icon(Icons.Default.DeleteOutline, "حذف", tint = Muted) }
        }
    }
}

@Composable
private fun Empty() {
    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Default.Inbox, null, tint = Mint, modifier = Modifier.size(34.dp))
            Spacer(Modifier.height(8.dp)); Text("هنوز تراکنشی ثبت نشده", color = White, fontWeight = FontWeight.Bold)
            Text("برای شروع، دکمه + را لمس کن.", color = Muted, fontSize = 11.sp)
        }
    }
}

@Composable
private fun EntryDialog(existing: Entry?, dismiss: () -> Unit, save: (Entry) -> Unit) {
    var title by remember(existing) { mutableStateOf(existing?.title ?: "") }
    var amount by remember(existing) { mutableStateOf(existing?.amount?.toString() ?: "") }
    var category by remember(existing) { mutableStateOf(existing?.category ?: "سایر") }
    var income by remember(existing) { mutableStateOf(existing?.isIncome ?: false) }
    val categories = if (income) listOf("حقوق", "فروش", "هدیه", "سرمایه‌گذاری", "سایر") else listOf("خوراک", "خرید", "رفت‌وآمد", "قبض", "سلامت", "تفریح", "خانه", "سایر")
    AlertDialog(onDismissRequest = dismiss, containerColor = Panel,
        title = { Text(if (existing == null) "ثبت تراکنش جدید" else "ویرایش تراکنش", color = White) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !income, onClick = { income = false; category = "سایر" }, label = { Text("هزینه") })
                FilterChip(selected = income, onClick = { income = true; category = "سایر" }, label = { Text("درآمد") })
            }
            OutlinedTextField(title, { title = it }, label = { Text("عنوان تراکنش") }, singleLine = true)
            OutlinedTextField(amount, { amount = it.filter(Char::isDigit) }, label = { Text("مبلغ به تومان") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
            Text("دسته‌بندی", color = Muted, fontSize = 12.sp)
            categories.chunked(3).forEach { group -> Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { group.forEach { c ->
                FilterChip(selected = category == c, onClick = { category = c }, label = { Text(c, fontSize = 9.sp) })
            } } }
        } },
        confirmButton = { TextButton(enabled = title.isNotBlank() && (amount.toLongOrNull() ?: 0L) > 0, onClick = {
            val date = existing?.date ?: SimpleDateFormat("yyyy/MM/dd", Locale("fa", "IR")).format(Date())
            save(Entry(existing?.id ?: System.currentTimeMillis(), title.trim(), amount.toLong(), category, income, date))
        }) { Text("ذخیره", color = Mint) } },
        dismissButton = { TextButton(onClick = dismiss) { Text("انصراف", color = Muted) } })
}

@Composable
private fun PinDialog(title: String, subtitle: String, button: String, dismissible: Boolean, confirm: (String) -> Unit, dismiss: () -> Unit) {
    var pin by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = { if (dismissible) dismiss() }, containerColor = Panel,
        title = { Text(title, color = White) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(subtitle, color = Muted, fontSize = 12.sp)
            OutlinedTextField(pin, { if (it.length <= 4 && it.all(Char::isDigit)) pin = it }, label = { Text("رمز چهاررقمی") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), visualTransformation = PasswordVisualTransformation(), singleLine = true)
        } },
        confirmButton = { TextButton(enabled = pin.length == 4, onClick = { confirm(pin); pin = "" }) { Text(button, color = Mint) } },
        dismissButton = { if (dismissible) TextButton(onClick = dismiss) { Text("انصراف", color = Muted) } })
}

private fun hash(pin: String): String = MessageDigest.getInstance("SHA-256").digest(pin.toByteArray()).joinToString("") { "%02x".format(it) }
private fun money(value: Long): String = DecimalFormat("#,###").format(value)
private fun csvFor(entries: List<Entry>): String {
    val rows = entries.map { (if (it.isIncome) "درآمد" else "هزینه") + "," + it.title.replace(",", " ") + "," + it.amount + "," + it.category + "," + it.date }
    return (listOf("نوع,عنوان,مبلغ (تومان),دسته‌بندی,تاریخ") + rows).joinToString("\n")
}
