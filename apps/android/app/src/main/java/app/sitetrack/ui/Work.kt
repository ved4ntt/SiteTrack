package app.sitetrack.ui

import android.graphics.BitmapFactory
import android.util.Base64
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId

@Composable
fun requestName(kind: String): String = when (kind) {
    "leave" -> L("Leave request", "छुट्टी का अनुरोध")
    "advance" -> L("Advance request", "एडवांस का अनुरोध")
    "material" -> L("Material request", "सामान का अनुरोध")
    "expense" -> L("Expense claim", "खर्च का दावा")
    else -> L("SOS emergency", "SOS आपातकाल")
}

fun requestIcon(kind: String): ImageVector = when (kind) {
    "leave" -> Icn.CalendarOff
    "advance" -> Icn.HandCoins
    "material" -> Icn.Package
    "expense" -> Icn.Wallet
    else -> Icn.Siren
}

private fun dateOf(iso: String): String = Instant.parse(iso).atZone(ZoneId.of("Asia/Kolkata")).toLocalDate().toString()

/** One request, for the contractor or the worker. */
@Composable
fun RequestCard(r: JSONObject, content: @Composable ColumnScope.() -> Unit = {}) {
    val c = Site.colors
    val kind = r.text("kind")
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBubble(requestIcon(kind), if (kind == "sos") c.kiln else c.accent)
            RowSpacer()
            Column(Modifier.weight(1f)) {
                Text(requestName(kind), style = AppText.bodyStrong, color = c.ink)
                val who = r.text("full_name")
                Text(listOf(who, dayTitle(dateOf(r.text("created_at"))), clock(r.text("created_at"))).filter { it.isNotEmpty() }.joinToString(" · "), style = AppText.small, color = c.muted)
            }
            when (r.text("status")) {
                "approved" -> Stamp(if (kind == "sos") L("Handled", "देख लिया") else L("Approved", "मंज़ूर"), Tone.Green)
                "rejected" -> Stamp(L("Rejected", "नामंज़ूर"), Tone.Kiln)
                else -> Stamp(L("Waiting", "बाकी"), Tone.Ochre)
            }
        }
        if (!r.isNull("amount_paise")) Text(rupees(r.long("amount_paise")), style = AppText.figure, color = c.ink)
        if (r.text("from_date").isNotEmpty()) Text(dayTitle(r.text("from_date")) + " – " + dayTitle(r.text("to_date")), style = AppText.body, color = c.ink)
        if (r.text("note").isNotEmpty()) Text(r.text("note"), style = AppText.body, color = c.ink)
        content()
    }
}

/** Leave, advance, material, expense and SOS from workers. */
@Composable
fun RequestsScreen(vm: AppViewModel) {
    val load = useLoad(vm, "${vm.orgPath}/requests")
    val context = LocalContext.current
    val items = load.data?.list("requests") ?: emptyList()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenHeader(L("Requests", "अनुरोध"), onBack = { vm.back() }) {
            IconBtn(Icn.RefreshCw, "Refresh", load.retry)
        }
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            LoadNote(load)
            if (items.isEmpty() && load.data != null) Hint(L("No requests yet.", "अभी कोई अनुरोध नहीं।"))
            items.forEach { r ->
                RequestCard(r) {
                    val sos = r.text("kind") == "sos"
                    if (sos) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (r.text("phone").isNotEmpty()) GhostButton(L("Call", "कॉल करें"), { dial(context, r.text("phone")) }, Modifier.weight(1f))
                            if (!r.isNull("latitude")) GhostButton(L("Where", "कहाँ"), { openMap(context, r.optDouble("latitude"), r.optDouble("longitude"), r.text("full_name")) }, Modifier.weight(1f))
                        }
                    }
                    if (r.text("status") == "pending") {
                        val path = "${vm.orgPath}/requests/${r.text("id")}"
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PrimaryButton(if (sos) L("Mark handled", "देख लिया") else L("Approve", "मंज़ूर करें"), { vm.act("POST", path, JSONObject().put("approve", true)) }, Modifier.weight(1f))
                            if (!sos) GhostButton(L("Reject", "नामंज़ूर"), { vm.act("POST", path, JSONObject().put("approve", false)) }, Modifier.weight(1f))
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

/** A task with its progress bar, for both sides. */
@Composable
fun TaskCard(t: JSONObject, today: String, onClick: () -> Unit) {
    val c = Site.colors
    val progress = t.optInt("progress")
    val due = t.text("due_date")
    val late = progress < 100 && due.isNotEmpty() && due < today
    val color = if (progress == 100) c.green else if (late) c.kiln else c.accent
    Card(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBubble(if (progress == 100) Icn.CircleCheck else Icn.Briefcase, color)
            RowSpacer()
            Column(Modifier.weight(1f)) {
                Text(t.text("title"), style = AppText.heading, color = c.ink)
                val who = listOf(t.text("worker_name"), t.text("site_name")).filter { it.isNotEmpty() }.joinToString(" · ")
                if (who.isNotEmpty()) Text(who, style = AppText.small, color = c.muted)
            }
            when {
                progress == 100 -> Stamp(L("Done", "पूरा"), Tone.Green)
                late -> Stamp(L("Delayed", "देरी"), Tone.Kiln)
                progress > 0 -> Stamp(L("In progress", "चालू"), Tone.Accent)
                else -> Stamp(L("To do", "बाकी"), Tone.Muted)
            }
        }
        if (t.text("note").isNotEmpty()) Text(t.text("note"), style = AppText.small, color = c.muted)
        if (due.isNotEmpty()) Text(L("Due ", "तारीख़ ") + dayTitle(due), style = AppText.small, color = if (late) c.kiln else c.muted)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(50)).background(c.rule)) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(progress / 100f).clip(RoundedCornerShape(50)).background(color))
            }
            RowSpacer(10)
            Text("$progress%", style = AppText.label, color = c.ink)
        }
    }
}

@Composable
fun ProgressChips(progress: Int, onPick: (Int) -> Unit) {
    Chips { listOf(0, 25, 50, 75, 100).forEach { p -> Choice("$p%", progress == p, { onPick(p) }) } }
}

@Composable
fun TasksScreen(vm: AppViewModel) {
    val load = useLoad(vm, "${vm.orgPath}/tasks")
    val people = useLoad(vm, "${vm.orgPath}/roster")
    var filter by rememberSaveable { mutableStateOf("open") }
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<JSONObject?>(null) }
    val canWrite = vm.can("tasks.write")
    val today = load.data?.text("today") ?: ""
    val tasks = (load.data?.list("tasks") ?: emptyList()).filter {
        when (filter) {
            "open" -> it.optInt("progress") < 100
            "done" -> it.optInt("progress") == 100
            else -> true
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenHeader(L("Tasks", "काम"), onBack = { vm.back() }) {
            if (canWrite) IconBtn(Icn.Plus, "Add task", { adding = true }, filled = true)
        }
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Chips {
                Choice(L("Open", "बाकी"), filter == "open", { filter = "open" })
                Choice(L("Done", "पूरे"), filter == "done", { filter = "done" })
                Choice(L("All", "सभी"), filter == "all", { filter = "all" })
            }
            LoadNote(load)
            if (tasks.isEmpty() && load.data != null) Hint(L("No tasks here.", "यहाँ कोई काम नहीं।"))
            tasks.forEach { t -> TaskCard(t, today) { if (canWrite) editing = t } }
            Spacer(Modifier.height(16.dp))
        }
    }

    if (adding) NewTaskDialog(vm, people.data?.list("workers") ?: emptyList()) { adding = false }
    val t = editing
    if (t != null) {
        var progress by remember(t.text("id")) { mutableIntStateOf(t.optInt("progress")) }
        val path = "${vm.orgPath}/tasks/${t.text("id")}"
        Dialog(t.text("title"), L("Save", "सेव करें"), { vm.act("PATCH", path, JSONObject().put("progress", progress)) { editing = null } }, { editing = null }) {
            ProgressChips(progress) { progress = it }
            TextAction(L("Delete this task", "यह काम हटाएँ"), { vm.act("DELETE", path) { editing = null } }, tone = Tone.Kiln)
        }
    }
}

@Composable
private fun NewTaskDialog(vm: AppViewModel, workers: List<JSONObject>, close: () -> Unit) {
    var title by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var worker by remember { mutableStateOf("") }
    var days by remember { mutableIntStateOf(-1) }
    Dialog(
        L("New task", "नया काम"),
        L("Add", "जोड़ें"),
        {
            if (title.isNotBlank()) {
                val body = JSONObject().put("title", title.trim())
                if (note.isNotBlank()) body.put("note", note.trim())
                if (worker.isNotEmpty()) body.put("worker_id", worker)
                if (days >= 0) body.put("due_date", istToday().plusDays(days.toLong()).toString())
                vm.act("POST", "${vm.orgPath}/tasks", body) { close() }
            }
        },
        close,
    ) {
        Field(L("What has to be done", "क्या काम है"), title, { title = it.take(120) }, capitalization = KeyboardCapitalization.Sentences)
        Field(L("Details (optional)", "जानकारी (वैकल्पिक)"), note, { note = it.take(300) }, capitalization = KeyboardCapitalization.Sentences)
        Text(L("Give to", "किसे दें"), style = AppText.small, color = Site.colors.muted)
        Chips {
            Choice(L("Everyone", "सभी"), worker.isEmpty(), { worker = "" })
            workers.forEach { w -> Choice(w.text("full_name"), worker == w.text("id"), { worker = w.text("id") }) }
        }
        Text(L("Due", "कब तक"), style = AppText.small, color = Site.colors.muted)
        Chips {
            Choice(L("No date", "कोई नहीं"), days == -1, { days = -1 })
            Choice(L("Today", "आज"), days == 0, { days = 0 })
            Choice(L("Tomorrow", "कल"), days == 1, { days = 1 })
            Choice(L("In a week", "एक हफ़्ते में"), days == 7, { days = 7 })
        }
    }
}

/** Photos workers sent of their work. */
@Composable
fun PhotosScreen(vm: AppViewModel) {
    val load = useLoad(vm, "${vm.orgPath}/photos")
    val photos = load.data?.list("photos") ?: emptyList()
    val c = Site.colors

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenHeader(L("Work photos", "काम की फ़ोटो"), onBack = { vm.back() })
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            LoadNote(load)
            if (photos.isEmpty() && load.data != null) Hint(L("No photos yet. Workers can send them from their app.", "अभी कोई फ़ोटो नहीं। कामगार अपने ऐप से भेज सकते हैं।"))
            photos.forEach { p ->
                val image = remember(p.text("id")) {
                    val bytes = Base64.decode(p.text("data"), Base64.DEFAULT)
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                }
                Card {
                    Text(p.text("full_name"), style = AppText.bodyStrong, color = c.ink)
                    Text(dayTitle(dateOf(p.text("created_at"))) + " · " + clock(p.text("created_at")), style = AppText.small, color = c.muted)
                    if (image != null) Image(bitmap = image, contentDescription = p.text("caption"), contentScale = ContentScale.FillWidth, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)))
                    if (p.text("caption").isNotEmpty()) Text(p.text("caption"), style = AppText.body, color = c.ink)
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
