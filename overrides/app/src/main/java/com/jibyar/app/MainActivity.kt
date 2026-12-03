package com.jibyar.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Ink = Color(0xFF0A1220)
private val Panel = Color(0xFF151F30)
private val Panel2 = Color(0xFF1D2B40)
private val Mint = Color(0xFF65E0B5)
private val Muted = Color(0xFF91A0B5)
private val Red = Color(0xFFFF7D88)
private val White = Color(0xFFF4F7FB)

data class Entry(val id: Long, val title: String, val amount: Long, val category: String, val isIncome: Boolean, val date: String)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("jibyar_data", MODE_PRIVATE)
        val gson = Gson()
        val type = object : TypeToken<MutableList<Entry>>() {}.type
        val initial: MutableList<Entry> = try { gson.fromJson(prefs.getString("entries", "[]"), type) ?: mutableListOf() } catch (_: Exception) { mutableListOf() }
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Mint, background = Ink, surface = Panel, onSurface = White)) {
                JibYarApp(initial) { prefs.edit().putString("entries", gson.toJson(it)).apply() }
            }
        }
    }
}

@Composable
fun JibYarApp(starting: List<Entry>, save: (List<Entry>) -> Unit) {
    val entries = remember { mutableStateListOf<Entry>().also { it.addAll(starting) } }
    var page by remember { mutableStateOf("خانه") }
    var dialog by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Entry?>(null) }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("همه") }
    val income = entries.filter { it.isIncome }.sumOf { it.amount }
    val expense = entries.filter { !it.isIncome }.sumOf { it.amount }
    val balance = income - expense
    CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Rtl) {
        Scaffold(containerColor = Ink, floatingActionButton = {
            if (page != "درباره") FloatingActionButton(onClick = { editing = null; dialog = true }, containerColor = Mint, contentColor = Ink, shape = CircleShape) { Icon(Icons.Default.Add, "افزودن") }
        }, bottomBar = {
            NavigationBar(containerColor = Panel, contentColor = White) {
                listOf("خانه" to Icons.Default.Home, "تراکنش‌ها" to Icons.Default.ReceiptLong, "گزارش" to Icons.Default.BarChart, "درباره" to Icons.Default.Person).forEach { (name, icon) ->
                    NavigationBarItem(selected = page == name, onClick = { page = name }, icon = { Icon(icon, null) }, label = { Text(name, fontSize = 10.sp) }, colors = NavigationBarItemDefaults.colors(selectedIconColor = Mint, selectedTextColor = Mint, indicatorColor = Panel2, unselectedIconColor = Muted, unselectedTextColor = Muted))
                }
            }
        }) { pad ->
            when (page) {
                "خانه" -> HomePage(Modifier.padding(pad), balance, income, expense, entries.takeLast(5).reversed(), onAll = { page = "تراکنش‌ها" }, onEdit = { editing = it; dialog = true }, onDelete = { entries.remove(it); save(entries.toList()) })
                "تراکنش‌ها" -> TransactionsPage(Modifier.padding(pad), entries, query, { query = it }, filter, { filter = it }, { editing = it; dialog = true }, { entries.remove(it); save(entries.toList()) })
                "گزارش" -> ReportsPage(Modifier.padding(pad), income, expense, entries)
                else -> AboutPage(Modifier.padding(pad))
            }
        }
        if (dialog) EntryDialog(editing, onDismiss = { dialog = false; editing = null }, onSave = { item ->
            if (editing == null) entries.add(item) else { val i = entries.indexOfFirst { it.id == editing!!.id }; if (i >= 0) entries[i] = item }
            save(entries.toList()); dialog = false; editing = null
        })
    }
}

@Composable
private fun ScreenTitle(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, color = White, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
        Text(subtitle, color = Muted, fontSize = 12.sp)
    }
}

@Composable
private fun HomePage(modifier: Modifier, balance: Long, income: Long, expense: Long, recent: List<Entry>, onAll: () -> Unit, onEdit: (Entry) -> Unit, onDelete: (Entry) -> Unit) {
    LazyColumn(modifier.fillMaxSize().padding(horizontal = 18.dp), contentPadding = PaddingValues(top = 22.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column { Text("جیب‌یار", color = White, fontSize = 29.sp, fontWeight = FontWeight.Black); Text("مدیریت هوشمند پول", color = Muted, fontSize = 12.sp) }
            Box(Modifier.size(48.dp).background(Panel2, RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) { Icon(Icons.Default.AccountBalanceWallet, null, tint = Mint, modifier = Modifier.size(26.dp)) }
        } }
        item { Card(shape = RoundedCornerShape(26.dp), colors = CardDefaults.cardColors(containerColor = Panel2)) {
            Column(Modifier.fillMaxWidth().padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Default.Wallet, null, tint = Mint); Spacer(Modifier.width(8.dp)); Text("موجودی خالص", color = Muted, fontSize = 13.sp) }
                Spacer(Modifier.height(12.dp))
                Text("${money(balance)}", color = White, fontSize = 31.sp, fontWeight = FontWeight.ExtraBold)
                Text("تومان", color = Muted, fontSize = 11.sp)
                Spacer(Modifier.height(22.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MoneyTile("درآمد کل", income, Mint, Modifier.weight(1f), Icons.Default.TrendingUp)
                    MoneyTile("هزینه کل", expense, Red, Modifier.weight(1f), Icons.Default.TrendingDown)
                }
            }
        } }
        item { Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) { Text("آخرین تراکنش‌ها", color = White, fontSize = 18.sp, fontWeight = FontWeight.Bold); TextButton(onClick = onAll) { Text("مشاهده همه", color = Mint) } } }
        if (recent.isEmpty()) item { EmptyState() } else items(recent, key = { it.id }) { EntryCard(it, { onEdit(it) }, { onDelete(it) }) }
        item { Text("ساخته‌شده با دقت برای مدیریت بهتر پول", color = Muted, fontSize = 10.sp, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) }
    }
}

@Composable
private fun MoneyTile(label: String, amount: Long, color: Color, modifier: Modifier, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Surface(modifier, color = Ink.copy(alpha = .55f), shape = RoundedCornerShape(17.dp)) {
        Column(Modifier.padding(13.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) { Icon(icon, null, tint = color, modifier = Modifier.size(17.dp)); Spacer(Modifier.width(5.dp)); Text(label, color = Muted, fontSize = 11.sp) }
            Spacer(Modifier.height(9.dp)); Text(money(amount), color = color, fontSize = 17.sp, fontWeight = FontWeight.Bold); Text("تومان", color = Muted, fontSize = 10.sp)
        }
    }
}

@Composable
private fun TransactionsPage(modifier: Modifier, entries: List<Entry>, query: String, setQuery: (String) -> Unit, filter: String, setFilter: (String) -> Unit, edit: (Entry) -> Unit, delete: (Entry) -> Unit) {
    val visible = entries.filter { (query.isBlank() || it.title.contains(query, true) || it.category.contains(query, true)) && when(filter) { "درآمد" -> it.isIncome; "هزینه" -> !it.isIncome; else -> true } }.reversed()
    Column(modifier.fillMaxSize().padding(horizontal = 18.dp).padding(top = 22.dp)) {
        ScreenTitle("تراکنش‌ها", "تمام دریافت‌ها و پرداخت‌ها در یک نگاه")
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(query, setQuery, Modifier.fillMaxWidth(), placeholder = { Text("جست‌وجوی عنوان یا دسته‌بندی") }, leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true, shape = RoundedCornerShape(16.dp))
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("همه", "درآمد", "هزینه").forEach { FilterChip(selected = filter == it, onClick = { setFilter(it) }, label = { Text(it) }) } }
        Spacer(Modifier.height(8.dp))
        if (visible.isEmpty()) EmptyState() else LazyColumn(verticalArrangement = Arrangement.spacedBy(9.dp), contentPadding = PaddingValues(bottom = 24.dp)) { items(visible, key = { it.id }) { EntryCard(it, { edit(it) }, { delete(it) }) } }
    }
}

@Composable
private fun ReportsPage(modifier: Modifier, income: Long, expense: Long, entries: List<Entry>) {
    val total = (income + expense).coerceAtLeast(1L)
    Column(modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        ScreenTitle("گزارش مالی", "خلاصه عملکرد بر اساس تراکنش‌های ثبت‌شده")
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.fillMaxWidth().padding(18.dp)) {
                Text("نسبت درآمد به هزینه", color = White, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(18.dp))
                Canvas(Modifier.fillMaxWidth().height(14.dp)) {
                    val w = size.width
                    drawRoundRect(Panel2, cornerRadius = androidx.compose.ui.geometry.CornerRadius(20f))
                    drawRoundRect(Mint, size = androidx.compose.ui.geometry.Size(w * income.toFloat() / total, size.height), cornerRadius = androidx.compose.ui.geometry.CornerRadius(20f))
                }
                Spacer(Modifier.height(16.dp))
                ReportLine("مجموع درآمد", income, Mint)
                ReportLine("مجموع هزینه", expense, Red)
                Divider(color = Panel2, modifier = Modifier.padding(vertical = 10.dp))
                ReportLine("تعداد تراکنش‌ها", entries.size.toLong(), White)
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.padding(18.dp)) {
                Text("دسته‌بندی هزینه‌ها", color = White, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))
                val groups = entries.filter { !it.isIncome }.groupBy { it.category }.mapValues { it.value.sumOf(Entry::amount) }.toList().sortedByDescending { it.second }
                if (groups.isEmpty()) Text("با ثبت هزینه‌ها، گزارش دسته‌بندی اینجا نمایش داده می‌شود.", color = Muted, fontSize = 12.sp)
                groups.forEach { ReportLine(it.first, it.second, Red) }
            }
        }
    }
}

@Composable
private fun ReportLine(label: String, amount: Long, color: Color) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), horizontalArrangement = Arrangement.SpaceBetween) { Text(label, color = Muted, fontSize = 12.sp); Text("${money(amount)} ${if (label == "تعداد تراکنش‌ها") "عدد" else "تومان"}", color = color, fontWeight = FontWeight.Bold, fontSize = 12.sp) }
}

@Composable
private fun AboutPage(modifier: Modifier) {
    Column(modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        ScreenTitle("درباره جیب‌یار", "هویت و اطلاعات برنامه")
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(24.dp)) {
            Column(Modifier.fillMaxWidth().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(82.dp).background(Panel2, RoundedCornerShape(25.dp)), contentAlignment = Alignment.Center) { Icon(Icons.Default.AccountBalanceWallet, null, tint = Mint, modifier = Modifier.size(42.dp)) }
                Spacer(Modifier.height(14.dp)); Text("جیب‌یار", color = White, fontSize = 25.sp, fontWeight = FontWeight.Black)
                Text("همراه هوشمند مدیریت مالی شخصی", color = Muted, fontSize = 12.sp)
                Divider(color = Panel2, modifier = Modifier.padding(vertical = 20.dp))
                Text("طراحی و توسعه", color = Muted, fontSize = 12.sp)
                Text("ایمان سعیدی", color = Mint, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp)); Text("نسخه ۲.۰", color = Muted, fontSize = 11.sp)
            }
        }
        Text("اطلاعات مالی شما روی همین دستگاه ذخیره می‌شود.", color = Muted, fontSize = 12.sp)
    }
}

@Composable
private fun EntryCard(entry: Entry, edit: () -> Unit, delete: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth().clickable { edit() }) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).background(if (entry.isIncome) Mint.copy(alpha = .13f) else Red.copy(alpha = .13f), CircleShape), contentAlignment = Alignment.Center) { Icon(if (entry.isIncome) Icons.Default.ArrowDownward else Icons.Default.ArrowUpward, null, tint = if (entry.isIncome) Mint else Red) }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) { Text(entry.title, color = White, fontWeight = FontWeight.SemiBold); Text("${entry.category}  •  ${entry.date}", color = Muted, fontSize = 10.sp) }
            Column(horizontalAlignment = Alignment.End) { Text("${if (entry.isIncome) "+" else "−"}${money(entry.amount)}", color = if (entry.isIncome) Mint else Red, fontWeight = FontWeight.Bold, fontSize = 13.sp); Text("تومان", color = Muted, fontSize = 9.sp) }
            IconButton(onClick = delete) { Icon(Icons.Default.DeleteOutline, "حذف", tint = Muted) }
        }
    }
}

@Composable
private fun EmptyState() {
    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Default.Inbox, null, tint = Mint, modifier = Modifier.size(34.dp))
            Spacer(Modifier.height(8.dp)); Text("هنوز تراکنشی ثبت نشده", color = White, fontWeight = FontWeight.Bold)
            Text("برای شروع، دکمه + را لمس کن.", color = Muted, fontSize = 11.sp)
        }
    }
}

@Composable
private fun EntryDialog(existing: Entry?, onDismiss: () -> Unit, onSave: (Entry) -> Unit) {
    var title by remember(existing) { mutableStateOf(existing?.title ?: "") }
    var amount by remember(existing) { mutableStateOf(existing?.amount?.toString() ?: "") }
    var category by remember(existing) { mutableStateOf(existing?.category ?: "سایر") }
    var income by remember(existing) { mutableStateOf(existing?.isIncome ?: false) }
    val cats = if (income) listOf("حقوق", "فروش", "هدیه", "سایر") else listOf("خوراک", "خرید", "رفت‌وآمد", "قبض", "تفریح", "سایر")
    AlertDialog(onDismissRequest = onDismiss, containerColor = Panel, title = { Text(if (existing == null) "ثبت تراکنش جدید" else "ویرایش تراکنش", color = White) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { FilterChip(selected = !income, onClick = { income = false; category = "سایر" }, label = { Text("هزینه") }); FilterChip(selected = income, onClick = { income = true; category = "سایر" }, label = { Text("درآمد") }) }
            OutlinedTextField(title, { title = it }, label = { Text("عنوان") }, singleLine = true)
            OutlinedTextField(amount, { amount = it.filter(Char::isDigit) }, label = { Text("مبلغ به تومان") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
            Text("دسته‌بندی", color = Muted, fontSize = 12.sp)
            cats.chunked(3).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) { row.forEach { c -> FilterChip(selected = category == c, onClick = { category = c }, label = { Text(c, fontSize = 10.sp) }) } } }
        }
    }, confirmButton = { TextButton(enabled = title.isNotBlank() && (amount.toLongOrNull() ?: 0L) > 0, onClick = {
        val date = existing?.date ?: SimpleDateFormat("yyyy/MM/dd", Locale("fa", "IR")).format(Date())
        onSave(Entry(existing?.id ?: System.currentTimeMillis(), title.trim(), amount.toLong(), category, income, date))
    }) { Text("ذخیره", color = Mint) } }, dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف", color = Muted) } })
}

private fun money(value: Long): String = DecimalFormat("#,###").format(value)
