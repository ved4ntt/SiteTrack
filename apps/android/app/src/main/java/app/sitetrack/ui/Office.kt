package app.sitetrack.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject

/** Days workers have spoken for, waiting for the contractor. Clashes are shown in red. */
@Composable
fun ApprovalsScreen(vm: AppViewModel) {
    val load = useLoad(vm, "${vm.orgPath}/approvals")
    val items = load.data?.list("approvals") ?: emptyList()
    val easy = items.filter { it.isNull("mark") }
    val c = Site.colors
    val done = L("Saved", "सेव हुआ")

    fun answer(ids: List<String>, accept: Boolean) {
        val body = JSONObject().put("ids", JSONArray().apply { ids.forEach { put(it) } }).put("accept", accept)
        vm.act("POST", "${vm.orgPath}/approvals", body, done)
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenHeader(L("Approvals", "मंज़ूरी"), onBack = { vm.back() })
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            LoadNote(load)
            if (items.isEmpty() && load.data != null) Hint(L("Nothing waiting. All settled ✓", "कुछ बाकी नहीं। सब तय है ✓"))
            if (easy.size > 1) PrimaryButton(L("Approve all ${easy.size} without clash", "बिना फ़र्क़ वाले ${easy.size} मंज़ूर करें"), { answer(easy.map { it.text("id") }, true) }, Modifier.fillMaxWidth(), icon = Icn.Check)
            items.forEachIndexed { i, a ->
                val clash = !a.isNull("mark")
                Card(Modifier.appear(i)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(a.text("full_name"))
                        RowSpacer()
                        Column(Modifier.weight(1f)) {
                            Text(a.text("full_name"), style = AppText.bodyStrong, color = c.ink)
                            Text(dayTitle(a.text("date")), style = AppText.small, color = c.muted)
                        }
                        Stamp(if (clash) L("Clash", "फ़र्क़") else L("Waiting", "बाकी"), if (clash) Tone.Kiln else Tone.Ochre, filled = clash)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Said(L("Worker says", "कामगार"), markName(a.text("self_status")), c.accent, Modifier.weight(1f))
                        Said(L("Your mark", "आपका"), if (clash) markName(a.text("mark")) else "—", if (clash) c.kiln else c.muted, Modifier.weight(1f))
                    }
                    if (a.text("note").isNotEmpty()) Text("“" + a.text("note") + "”", style = AppText.small, color = c.muted)
                    if (vm.can("attendance.mark")) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PrimaryButton(if (clash) L("Use worker's", "कामगार की मानें") else L("Approve", "मंज़ूर"), { answer(listOf(a.text("id")), true) }, Modifier.weight(1f))
                            GhostButton(if (clash) L("Keep mine", "मेरी रखें") else L("Reject", "नामंज़ूर"), { answer(listOf(a.text("id")), false) }, Modifier.weight(1f))
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun Said(label: String, value: String, color: Color, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(color.copy(alpha = 0.10f)).padding(12.dp)) {
        Text(label, style = AppText.small, color = Site.colors.muted)
        Text(value, style = AppText.heading, color = color)
    }
}

private val CATEGORIES = listOf("material", "petrol", "travel", "food", "tools", "other")

@Composable
private fun categoryName(c: String): String = when (c) {
    "material" -> L("Material", "सामान")
    "petrol" -> L("Petrol", "पेट्रोल")
    "travel" -> L("Travel", "किराया")
    "food" -> L("Food", "खाना")
    "tools" -> L("Tools", "औज़ार")
    else -> L("Other", "अन्य")
}

private fun categoryIcon(c: String): ImageVector = when (c) {
    "material" -> Icn.Package
    "petrol" -> Icn.Zap
    "travel" -> Icn.Navigation
    "food" -> Icn.Wallet
    "tools" -> Icn.Briefcase
    else -> Icn.FileText
}

/** What the business spends besides wages, by month and kind. */
@Composable
fun ExpensesScreen(vm: AppViewModel) {
    var month by rememberSaveable { mutableStateOf(thisMonth()) }
    val load = useLoad(vm, "${vm.orgPath}/expenses?month=$month")
    val items = load.data?.list("expenses") ?: emptyList()
    var adding by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf("") }
    val c = Site.colors
    val total = load.data?.long("total_paise") ?: 0L

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenHeader(L("Expenses", "खर्च"), onBack = { vm.back() }) {
            IconBtn(Icn.Plus, "Add expense", { adding = true }, filled = true)
        }
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            MonthPicker(month) { month = it }
            LoadNote(load)
            Card {
                Text(L("Spent this month", "इस महीने खर्च"), style = AppText.small, color = c.muted)
                Text(rupees(total), style = AppText.hero, color = c.ink)
                CATEGORIES.forEach { k ->
                    val sum = items.filter { it.text("category") == k }.sumOf { it.long("amount_paise") }
                    if (sum > 0L) {
                        val part by animateFloatAsState(if (total == 0L) 0f else sum.toFloat() / total, tween(700), label = "share")
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            InfoRow(categoryName(k), rupees(sum))
                            Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)).background(c.soft)) {
                                Box(Modifier.fillMaxHeight().fillMaxWidth(part).clip(RoundedCornerShape(50)).background(brandBrush()))
                            }
                        }
                    }
                }
            }
            items.forEachIndexed { i, e ->
                Card(Modifier.appear(i), onClick = { removing = e.text("id") }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBubble(categoryIcon(e.text("category")), c.ochre)
                        RowSpacer()
                        Column(Modifier.weight(1f)) {
                            Text(categoryName(e.text("category")), style = AppText.bodyStrong, color = c.ink)
                            Text(listOf(dayTitle(e.text("spent_on")), e.text("site_name"), e.text("note")).filter { it.isNotEmpty() }.joinToString(" · "), style = AppText.small, color = c.muted)
                        }
                        Text(rupees(e.long("amount_paise")), style = AppText.heading, color = c.ink)
                    }
                }
            }
            if (items.isEmpty() && load.data != null) Hint(L("No expenses this month. Tap + to add one.", "इस महीने कोई खर्च नहीं। जोड़ने के लिए + दबाएँ।"))
            Spacer(Modifier.height(16.dp))
        }
    }

    if (adding) NewExpense(vm) { adding = false }
    if (removing.isNotEmpty()) {
        val id = removing
        Dialog(L("Remove this expense?", "यह खर्च हटाएँ?"), L("Remove", "हटाएँ"), {
            vm.act("POST", "${vm.orgPath}/expenses/$id/void")
            removing = ""
        }, { removing = "" }) {}
    }
}

@Composable
private fun NewExpense(vm: AppViewModel, close: () -> Unit) {
    var category by remember { mutableStateOf("material") }
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    val saved = L("Expense added", "खर्च जुड़ गया")
    Dialog(L("New expense", "नया खर्च"), L("Add", "जोड़ें"), {
        if (toPaise(amount) > 0) {
            val body = JSONObject().put("category", category).put("amount_paise", toPaise(amount))
            if (note.isNotBlank()) body.put("note", note.trim())
            vm.act("POST", "${vm.orgPath}/expenses", body, saved) { close() }
        }
    }, close) {
        CATEGORIES.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { k -> BigMark(categoryIcon(k), categoryName(k), Tone.Accent, category == k, Modifier.weight(1f)) { category = k } }
            }
        }
        Field(L("Amount (₹)", "रकम (₹)"), amount, { amount = it.take(9) }, keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal)
        Field(L("Note (optional)", "नोट (वैकल्पिक)"), note, { note = it.take(200) }, capitalization = KeyboardCapitalization.Sentences)
    }
}

/** Short messages every worker sees on their home screen. */
@Composable
fun NoticesScreen(vm: AppViewModel) {
    val load = useLoad(vm, "${vm.orgPath}/notices")
    var text by remember { mutableStateOf("") }
    val items = load.data?.list("notices") ?: emptyList()
    val c = Site.colors
    val sent = L("Sent to workers", "कामगारों को भेजा")

    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState())) {
        ScreenHeader(L("Notices", "सूचना"), onBack = { vm.back() })
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (vm.can("workers.write")) {
                Card {
                    Field(L("Message for all workers", "सभी कामगारों के लिए संदेश"), text, { text = it.take(300) }, capitalization = KeyboardCapitalization.Sentences, singleLine = false, placeholder = L("e.g. Tomorrow come at 8 am", "जैसे: कल सुबह 8 बजे आना"))
                    PrimaryButton(L("Send", "भेजें"), {
                        vm.act("POST", "${vm.orgPath}/notices", JSONObject().put("message", text.trim()), sent) { text = "" }
                    }, Modifier.fillMaxWidth(), enabled = text.isNotBlank(), icon = Icn.Share2)
                }
            }
            LoadNote(load)
            items.forEachIndexed { i, n ->
                Card(Modifier.appear(i)) {
                    Text(n.text("message"), style = AppText.body, color = c.ink)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(dayTitle(n.text("created_at").take(10)) + " · " + clock(n.text("created_at")), style = AppText.small, color = c.muted, modifier = Modifier.weight(1f))
                        if (vm.can("workers.write")) TextAction(L("Delete", "हटाएँ"), { vm.act("DELETE", "${vm.orgPath}/notices/${n.text("id")}") }, tone = Tone.Kiln)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
