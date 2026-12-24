package app.sitetrack.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.json.JSONObject
import kotlin.math.roundToLong

@Composable
fun entryName(kind: String): String = when (kind) {
    "advance" -> L("Advance", "एडवांस")
    "payment" -> L("Payment", "भुगतान")
    "bonus" -> L("Bonus", "बोनस")
    "deduction" -> L("Deduction", "कटौती")
    else -> L("Expense repaid", "खर्च वापसी")
}

fun toPaise(text: String): Long = ((text.trim().toDoubleOrNull() ?: 0.0) * 100).roundToLong()
private fun plain(paise: Long): String = if (paise == 0L) "" else if (paise % 100 == 0L) (paise / 100).toString() else (paise / 100.0).toString()

/** One worker: what is owed, money given, wage, the month's days and the salary slip. */
@Composable
fun WorkerProfileScreen(vm: AppViewModel, workerId: String) {
    var month by rememberSaveable { mutableStateOf(thisMonth()) }
    val path = "${vm.orgPath}/workers/$workerId/summary?month=$month"
    val load = useLoad(vm, path)
    val workers by vm.workers.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var giving by remember { mutableStateOf<String?>(null) }
    var editingWage by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<String?>(null) }
    val w = load.data?.optJSONObject("worker")
    val t = load.data?.optJSONObject("totals")
    val c = Site.colors
    LaunchedEffect(Unit) { vm.loadWorkers() }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        val model = workers.workers.firstOrNull { it.id == workerId }
        ScreenHeader(L("Worker", "कामगार"), onBack = { vm.back() }) {
            if (model != null && vm.can("workers.write")) TextAction(L("Edit", "बदलें"), { vm.go(Route.WorkerForm(model)) })
        }
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            LoadNote(load)
            if (w != null && t != null) {
                Card {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(w.text("full_name"), 60)
                        RowSpacer()
                        Column(Modifier.weight(1f)) {
                            Text(w.text("full_name"), style = AppText.heading, color = c.ink)
                            Text(w.text("worker_code") + if (w.text("phone").isNotEmpty()) " · " + w.text("phone") else "", style = AppText.small, color = c.muted)
                            if (w.text("site_name").isNotEmpty()) Text(w.text("site_name"), style = AppText.small, color = c.accent)
                        }
                        if (w.text("phone").isNotEmpty()) IconBtn(Icn.Phone, "Call", { dial(context, w.text("phone")) })
                    }
                }
                val balance = w.long("balance_paise")
                Column(Modifier.fillMaxWidth().clip(CardShape).background(brandBrush()).padding(20.dp)) {
                    Text(if (balance >= 0) L("To be paid", "देना बाकी") else L("Paid in advance", "एडवांस दिया हुआ"), style = AppText.body, color = Color.White.copy(alpha = 0.85f))
                    Text(rupees(kotlin.math.abs(balance)), style = AppText.hero, color = Color.White)
                }
                if (vm.can("payments.prepare")) {
                    Card {
                        Row {
                            Tile(Icn.Wallet, c.green, L("Pay", "भुगतान"), Modifier.weight(1f)) { giving = "payment" }
                            Tile(Icn.HandCoins, c.ochre, L("Advance", "एडवांस"), Modifier.weight(1f)) { giving = "advance" }
                            Tile(Icn.Plus, c.accent, L("Bonus", "बोनस"), Modifier.weight(1f)) { giving = "bonus" }
                            Tile(Icn.X, c.kiln, L("Deduct", "कटौती"), Modifier.weight(1f)) { giving = "deduction" }
                        }
                    }
                }
                Card {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SectionLabel(L("Wage", "मज़दूरी"), Modifier.weight(1f))
                        if (vm.can("payroll.prepare")) TextAction(L("Change", "बदलें"), { editingWage = true })
                    }
                    InfoRow(L("Per day", "प्रति दिन"), if (w.long("daily_paise") == 0L) L("Not set", "तय नहीं") else rupees(w.long("daily_paise")))
                    InfoRow(L("Overtime per hour", "ओवरटाइम प्रति घंटा"), rupees(w.long("ot_hour_paise")))
                    if (w.text("upi_id").isNotEmpty()) InfoRow("UPI", w.text("upi_id"))
                }
                MonthPicker(month) { month = it }
                Card {
                    InfoRow(L("Days present", "हाज़िर दिन"), t.optInt("present").toString())
                    InfoRow(L("Half days", "आधे दिन"), t.optInt("half").toString())
                    InfoRow(L("Days absent", "गैरहाज़िर दिन"), t.optInt("absent").toString())
                    InfoRow(L("Overtime hours", "ओवरटाइम घंटे"), hours(t.optInt("ot_minutes")))
                    Rule()
                    InfoRow(L("Earned", "कमाया"), rupees(t.long("earned_paise")))
                    InfoRow(L("Advances", "एडवांस"), rupees(t.long("advance_paise")), c.ochre)
                    InfoRow(L("Paid", "दिया"), rupees(t.long("paid_paise")), c.green)
                }
                PrimaryButton(L("Salary slip", "वेतन पर्ची"), { vm.go(Route.Slip(path)) }, Modifier.fillMaxWidth(), icon = Icn.FileText)
                val entries = load.data?.list("entries") ?: emptyList()
                if (entries.isNotEmpty()) {
                    Card {
                        SectionLabel(L("Money this month", "इस महीने का हिसाब"))
                        entries.forEach { e ->
                            val voided = e.text("voided_at").isNotEmpty()
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(entryName(e.text("kind")) + if (voided) " (" + L("removed", "हटाया") + ")" else "", style = AppText.bodyStrong, color = if (voided) c.muted else c.ink)
                                    Text(listOf(dayTitle(e.text("entry_date")), e.text("method").uppercase(), e.text("note")).filter { it.isNotEmpty() }.joinToString(" · "), style = AppText.small, color = c.muted)
                                }
                                Text(rupees(e.long("amount_paise")), style = AppText.bodyStrong, color = if (voided) c.muted else c.ink)
                                if (!voided && vm.can("payments.release")) IconBtn(Icn.X, "Remove", { removing = e.text("id") })
                            }
                        }
                    }
                }
                DaysCard(load.data?.list("days") ?: emptyList())
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    val kind = giving
    if (kind != null && w != null) MoneyDialog(vm, workerId, kind, w) { giving = null }
    if (editingWage && w != null) WageDialog(vm, workerId, w) { editingWage = false }
    val entry = removing
    if (entry != null) {
        Dialog(L("Remove this entry?", "यह एंट्री हटाएँ?"), L("Remove", "हटाएँ"), { vm.act("POST", "${vm.orgPath}/entries/$entry/void") { removing = null } }, { removing = null }) {
            Text(L("It stays in the list, marked as removed.", "यह सूची में ‘हटाया’ लिखकर रहेगी।"), style = AppText.body, color = Site.colors.muted)
        }
    }
}

/** The month's days with times, pay and status. */
@Composable
fun DaysCard(days: List<JSONObject>) {
    val c = Site.colors
    Card {
        SectionLabel(L("Days", "दिन"))
        if (days.isEmpty()) Text(L("Nothing recorded this month.", "इस महीने कुछ दर्ज नहीं।"), style = AppText.small, color = c.muted)
        days.forEachIndexed { i, d ->
            if (i > 0) Rule()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(dayTitle(d.text("date")), style = AppText.bodyStrong, color = c.ink)
                    val times = if (d.text("in_at").isEmpty()) "" else clock(d.text("in_at")) + " – " + clock(d.text("out_at"))
                    val ot = if (d.optInt("ot_minutes") > 0) "OT " + hours(d.optInt("ot_minutes")) else ""
                    val line = listOf(times, ot).filter { it.isNotEmpty() }.joinToString(" · ")
                    if (line.isNotEmpty()) Text(line, style = AppText.small, color = c.muted)
                }
                when (d.text("mark")) {
                    "present" -> Stamp(L("Present", "हाज़िर"), Tone.Green)
                    "half" -> Stamp(L("Half day", "आधा दिन"), Tone.Ochre)
                    "absent" -> Stamp(L("Absent", "गैरहाज़िर"), Tone.Kiln)
                    else -> Stamp("—", Tone.Muted)
                }
            }
        }
    }
}

@Composable
private fun MoneyDialog(vm: AppViewModel, workerId: String, kind: String, worker: JSONObject, close: () -> Unit) {
    val context = LocalContext.current
    var amount by remember { mutableStateOf(if (kind == "payment") plain(worker.long("balance_paise").coerceAtLeast(0)) else "") }
    var note by remember { mutableStateOf("") }
    var method by remember { mutableStateOf("cash") }
    val paid = kind == "payment" || kind == "advance"
    Dialog(
        entryName(kind),
        L("Record", "दर्ज करें"),
        {
            val paise = toPaise(amount)
            if (paise > 0) {
                val body = JSONObject().put("kind", kind).put("amount_paise", paise)
                if (paid) body.put("method", method)
                if (note.isNotBlank()) body.put("note", note.trim())
                vm.act("POST", "${vm.orgPath}/workers/$workerId/entries", body) { close() }
            }
        },
        close,
    ) {
        Field(L("Amount (₹)", "रकम (₹)"), amount, { amount = it.take(9) }, keyboardType = KeyboardType.Decimal)
        if (paid) {
            Chips {
                Choice(L("Cash", "नकद"), method == "cash", { method = "cash" })
                Choice("UPI", method == "upi", { method = "upi" })
                Choice(L("Bank", "बैंक"), method == "bank", { method = "bank" })
            }
            val upi = worker.text("upi_id")
            if (method == "upi" && upi.isNotEmpty() && toPaise(amount) > 0) {
                GhostButton(L("Open UPI app to pay", "भुगतान के लिए UPI ऐप खोलें"), { openUpi(context, upi, worker.text("full_name"), toPaise(amount)) }, Modifier.fillMaxWidth())
                Text(L("Come back and press Record after the money has gone.", "पैसे जाने के बाद लौटकर ‘दर्ज करें’ दबाएँ।"), style = AppText.small, color = Site.colors.muted)
            }
        }
        Field(L("Note (optional)", "नोट (वैकल्पिक)"), note, { note = it.take(200) }, capitalization = KeyboardCapitalization.Sentences)
    }
}

@Composable
private fun WageDialog(vm: AppViewModel, workerId: String, worker: JSONObject, close: () -> Unit) {
    var daily by remember { mutableStateOf(plain(worker.long("daily_paise"))) }
    var ot by remember { mutableStateOf(plain(worker.long("ot_hour_paise"))) }
    var upi by remember { mutableStateOf(worker.text("upi_id")) }
    Dialog(
        L("Wage", "मज़दूरी"),
        L("Save", "सेव करें"),
        {
            val body = JSONObject().put("daily_paise", toPaise(daily)).put("ot_hour_paise", toPaise(ot))
                .put("upi_id", if (upi.isBlank()) JSONObject.NULL else upi.trim())
            vm.act("PUT", "${vm.orgPath}/workers/$workerId/wage", body) { close() }
        },
        close,
    ) {
        Field(L("Per day (₹)", "प्रति दिन (₹)"), daily, { daily = it.take(7) }, keyboardType = KeyboardType.Decimal)
        Field(L("Overtime per hour (₹)", "ओवरटाइम प्रति घंटा (₹)"), ot, { ot = it.take(6) }, keyboardType = KeyboardType.Decimal)
        Field(L("UPI ID (optional)", "UPI ID (वैकल्पिक)"), upi, { upi = it.take(80) }, capitalization = KeyboardCapitalization.None)
        Text(L("A new rate applies to days marked from now on.", "नई दर आगे दर्ज होने वाले दिनों पर लगेगी।"), style = AppText.small, color = Site.colors.muted)
    }
}
