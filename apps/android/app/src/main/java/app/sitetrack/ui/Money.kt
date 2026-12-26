package app.sitetrack.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.json.JSONObject

fun methodIcon(method: String): ImageVector = when (method) {
    "upi" -> Icn.Smartphone
    "bank" -> Icn.Briefcase
    else -> Icn.IndianRupee
}

/** A two or three way switch with a sliding feel. */
@Composable
fun Segments(options: List<Pair<String, String>>, selected: String, onPick: (String) -> Unit) {
    val c = Site.colors
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(c.soft).padding(4.dp)) {
        options.forEach { (key, label) ->
            val on = key == selected
            val grow by animateFloatAsState(if (on) 1f else 0.96f, spring(dampingRatio = 0.55f), label = "segment")
            Box(
                Modifier.weight(1f).graphicsLayer { scaleX = grow; scaleY = grow }.clip(RoundedCornerShape(14.dp))
                    .background(if (on) c.card else Color.Transparent).clickable { onPick(key) }.padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = AppText.bodyStrong, color = if (on) c.accent else c.muted, maxLines = 1)
            }
        }
    }
}

/** Everything about money in one place: who is owed, pay them, and what has been paid. */
@Composable
fun MoneyScreen(vm: AppViewModel) {
    val load = useLoad(vm, "${vm.orgPath}/money")
    var view by rememberSaveable { mutableStateOf("pay") }
    var paying by remember { mutableStateOf<Pair<JSONObject, String>?>(null) }
    val d = load.data ?: JSONObject()
    val c = Site.colors
    val canPay = vm.can("payments.prepare")
    val workers = d.list("workers").sortedByDescending { it.long("balance_paise") }
    val recent = d.list("recent")

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            ScreenHeader(L("Payments", "भुगतान")) {
                IconBtn(Icn.FileText, "Reports", { vm.go(Route.Reports) })
            }
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                LoadNote(load)
                Column(Modifier.fillMaxWidth().appear().clip(CardShape).background(brandBrush()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(L("You have to pay", "आपको देना है"), style = AppText.body, color = Color.White.copy(alpha = 0.85f))
                    Text(rupees(counted((d.long("due_paise") / 100).toInt()) * 100L), style = AppText.hero, color = Color.White)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        HeroFact(L("Paid this month", "इस महीने दिया"), rupees(d.long("paid_month_paise")), Modifier.weight(1f))
                        HeroFact(L("Extra given", "ज़्यादा दिया"), rupees(d.long("ahead_paise")), Modifier.weight(1f))
                    }
                }
                Segments(listOf("pay" to L("Pay workers", "भुगतान करें"), "history" to L("History", "इतिहास")), view) { view = it }
            }
        }
        if (view == "pay") {
            if (workers.isEmpty() && load.data != null) item { Hint(L("Add workers and set their wage to see what is due.", "बाकी देखने के लिए कामगार जोड़ें और मज़दूरी तय करें।")) }
            itemsIndexed(workers, key = { _, w -> w.text("id") }) { i, w ->
                val due = w.long("balance_paise")
                Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).appear(i).fillMaxWidth().cardSurface().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.clickable { vm.go(Route.Profile(w.text("id"))) }, verticalAlignment = Alignment.CenterVertically) {
                        Avatar(w.text("full_name"))
                        RowSpacer()
                        Column(Modifier.weight(1f)) {
                            Text(w.text("full_name"), style = AppText.bodyStrong, color = c.ink)
                            Text(if (w.long("daily_paise") == 0L) L("Wage not set", "मज़दूरी तय नहीं") else rupees(w.long("daily_paise")) + L(" a day", " रोज़"), style = AppText.small, color = if (w.long("daily_paise") == 0L) c.ochre else c.muted)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(rupees(kotlin.math.abs(due)), style = AppText.figure, color = if (due > 0) c.ink else if (due < 0) c.ochre else c.muted)
                            Text(if (due >= 0) L("to pay", "देना") else L("given extra", "ज़्यादा दिया"), style = AppText.nav, color = c.muted)
                        }
                    }
                    if (canPay) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PrimaryButton(L("Pay", "भुगतान"), { paying = w to "payment" }, Modifier.weight(1f), icon = Icn.IndianRupee)
                            GhostButton(L("Advance", "एडवांस"), { paying = w to "advance" }, Modifier.weight(1f), icon = Icn.HandCoins)
                        }
                    }
                }
            }
        } else {
            if (recent.isEmpty() && load.data != null) item { Hint(L("No payments yet.", "अभी कोई भुगतान नहीं।")) }
            itemsIndexed(recent, key = { _, e -> e.text("id") }) { i, e ->
                val gone = e.text("voided_at").isNotEmpty()
                val adds = e.text("kind") == "bonus" || e.text("kind") == "reimbursement"
                Row(Modifier.padding(horizontal = 16.dp, vertical = 5.dp).appear(i).fillMaxWidth().cardSurface().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconBubble(methodIcon(e.text("method")), if (gone) c.muted else if (adds) c.green else c.accent)
                    RowSpacer()
                    Column(Modifier.weight(1f)) {
                        Text(e.text("full_name"), style = AppText.bodyStrong, color = c.ink)
                        Text(listOf(entryName(e.text("kind")), e.text("method").uppercase(), dayTitle(e.text("entry_date"))).filter { it.isNotEmpty() }.joinToString(" · "), style = AppText.small, color = c.muted)
                    }
                    if (gone) Stamp(L("Removed", "हटाया"), Tone.Muted) else Text(rupees(e.long("amount_paise")), style = AppText.heading, color = c.ink)
                }
            }
        }
        item { DockSpace() }
    }

    val p = paying
    if (p != null) PaySheet(vm, p.first, p.second) { paying = null }
}

@Composable
private fun HeroFact(label: String, value: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.16f)).padding(12.dp)) {
        Text(label, style = AppText.small, color = Color.White.copy(alpha = 0.8f))
        Text(value, style = AppText.heading, color = Color.White)
    }
}

/** Indian grouping for what has been typed so far. */
private fun grouped(typed: String): String {
    val whole = typed.substringBefore('.').ifEmpty { "0" }
    val rest = if (typed.contains('.')) "." + typed.substringAfter('.') else ""
    return rupees((whole.toLongOrNull() ?: 0L) * 100) + rest
}

private fun press(current: String, key: String): String = when {
    key == "⌫" -> current.dropLast(1)
    key == "." -> if (current.contains('.')) current else current.ifEmpty { "0" } + "."
    current.contains('.') -> if (current.substringAfter('.').length >= 2) current else current + key
    current == "0" -> key
    current.length >= 7 -> current
    else -> current + key
}

/**
 * Pay, give an advance, a bonus or a deduction: big number pad, how it was paid, one button.
 * `worker` needs id, full_name, balance_paise and upi_id.
 */
@Composable
fun PaySheet(vm: AppViewModel, worker: JSONObject, startKind: String, close: () -> Unit) {
    var kind by remember { mutableStateOf(startKind) }
    val due = worker.long("balance_paise").coerceAtLeast(0L)
    var typed by remember { mutableStateOf(if (startKind == "payment" && due > 0) plainRupees(due) else "") }
    var method by remember { mutableStateOf("cash") }
    var note by remember { mutableStateOf("") }
    val context = LocalContext.current
    val c = Site.colors
    val paise = toPaise(typed)
    val paid = kind == "payment" || kind == "advance"
    val pop by animateFloatAsState(if (typed.length % 2 == 0) 1f else 1.04f, spring(dampingRatio = 0.4f, stiffness = 700f), label = "pop")
    val doneText = L("${rupees(paise)} recorded", "${rupees(paise)} दर्ज हुआ")

    Sheet(close) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(worker.text("full_name"))
            RowSpacer()
            Column(Modifier.weight(1f)) {
                Text(worker.text("full_name"), style = AppText.heading, color = c.ink)
                Text(L("To pay: ", "देना: ") + rupees(due), style = AppText.small, color = c.muted)
            }
        }
        Segments(listOf("payment" to L("Pay", "भुगतान"), "advance" to L("Advance", "एडवांस"), "bonus" to L("Bonus", "बोनस"), "deduction" to L("Cut", "कटौती")), kind) { kind = it }
        Text(
            grouped(typed), style = AppText.hero, color = if (paise > 0) c.ink else c.muted, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().graphicsLayer { scaleX = pop * 1.2f; scaleY = pop * 1.2f }.padding(vertical = 4.dp),
        )
        Chips {
            if (due > 0) Choice(L("All due ", "पूरा बाकी ") + rupees(due), paise == due, { typed = plainRupees(due) })
            listOf(500, 1000, 2000, 5000).forEach { r -> Choice(rupees(r * 100L), paise == r * 100L, { typed = r.toString() }) }
        }
        Keypad { typed = press(typed, it) }
        if (paid) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BigMark(Icn.IndianRupee, L("Cash", "नकद"), Tone.Accent, method == "cash", Modifier.weight(1f)) { method = "cash" }
                BigMark(Icn.Smartphone, "UPI", Tone.Accent, method == "upi", Modifier.weight(1f)) { method = "upi" }
                BigMark(Icn.Briefcase, L("Bank", "बैंक"), Tone.Accent, method == "bank", Modifier.weight(1f)) { method = "bank" }
            }
            val upi = worker.text("upi_id")
            if (method == "upi") {
                if (upi.isEmpty()) {
                    Text(L("Add this worker's UPI ID on their page to open a UPI app from here.", "यहाँ से UPI ऐप खोलने के लिए कामगार के पेज पर UPI ID जोड़ें।"), style = AppText.small, color = c.muted)
                } else if (paise > 0) {
                    GhostButton(L("Open UPI app and pay", "UPI ऐप खोलकर भुगतान करें"), { openUpi(context, upi, worker.text("full_name"), paise) }, Modifier.fillMaxWidth(), icon = Icn.Smartphone)
                    Text(L("Come back and press the button below after the money has gone.", "पैसे जाने के बाद लौटकर नीचे का बटन दबाएँ।"), style = AppText.small, color = c.muted)
                }
            }
        }
        Field(L("Note (optional)", "नोट (वैकल्पिक)"), note, { note = it.take(200) }, capitalization = KeyboardCapitalization.Sentences)
        PrimaryButton(
            L("Record ", "दर्ज करें ") + rupees(paise),
            {
                val body = JSONObject().put("kind", kind).put("amount_paise", paise)
                if (paid) body.put("method", method)
                if (note.isNotBlank()) body.put("note", note.trim())
                vm.act("POST", "${vm.orgPath}/workers/${worker.text("id")}/entries", body, doneText) { close() }
            },
            Modifier.fillMaxWidth(), enabled = paise > 0, icon = Icn.Check,
        )
    }
}

fun plainRupees(paise: Long): String = if (paise % 100 == 0L) (paise / 100).toString() else "%d.%02d".format(java.util.Locale.US, paise / 100, paise % 100)

/** A large number pad, easier than the phone keyboard for money. */
@Composable
fun Keypad(onKey: (String) -> Unit) {
    val haptics = LocalHapticFeedback.current
    Column(Modifier.animateContentSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf(".", "0", "⌫")).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { key ->
                    Box(
                        Modifier.weight(1f).height(50.dp).pressable {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onKey(key)
                        }.clip(RoundedCornerShape(16.dp)).background(Site.colors.soft),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(key, style = AppText.title, color = Site.colors.ink)
                    }
                }
            }
        }
    }
}
