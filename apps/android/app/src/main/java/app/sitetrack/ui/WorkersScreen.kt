package app.sitetrack.ui

import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.sitetrack.R
import app.sitetrack.data.Worker
import org.json.JSONObject

/** Everyone on the books, with what they are doing today and what is owed to them. */
@Composable
fun WorkersScreen(vm: AppViewModel) {
    val load = useLoad(vm, "${vm.orgPath}/roster")
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("all") }
    var adding by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        vm.loadWorkers()
        vm.loadSites()
    }
    val canWrite = vm.can("workers.write")
    val q = query.trim().lowercase()
    val shown = (load.data?.list("workers") ?: emptyList()).filter { w ->
        val matches = q.isEmpty() || w.text("full_name").lowercase().contains(q) || w.text("worker_code").lowercase().contains(q) || w.text("phone").contains(q)
        matches && when (filter) {
            "working" -> w.text("state") == "working" || w.text("state") == "overtime"
            "present" -> w.text("mark") == "present" || w.text("mark") == "half"
            "absent" -> w.text("mark") == "absent"
            "due" -> w.long("balance_paise") > 0
            else -> true
        }
    }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            ScreenHeader(L("Workers", "कामगार")) {
                if (canWrite) IconBtn(Icn.Plus, "Add worker", { adding = true }, filled = true)
            }
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Field(L("Search workers", "कामगार खोजें"), query, { query = it }, placeholder = L("Name, code or number", "नाम, कोड या नंबर"))
                Chips {
                    Choice(L("All", "सभी"), filter == "all", { filter = "all" })
                    Choice(L("Working", "काम पर"), filter == "working", { filter = "working" })
                    Choice(L("Present", "हाज़िर"), filter == "present", { filter = "present" })
                    Choice(L("Absent", "गैरहाज़िर"), filter == "absent", { filter = "absent" })
                    Choice(L("To pay", "देना है"), filter == "due", { filter = "due" })
                }
            }
            LoadNote(load)
        }
        if (shown.isEmpty() && load.data != null) item { Hint(L("No workers to show.", "दिखाने के लिए कोई कामगार नहीं।")) }
        itemsIndexed(shown, key = { _, w -> w.text("id") }) { i, w -> WorkerRow(w, i) { vm.go(Route.Profile(w.text("id"))) } }
        item { DockSpace() }
    }
    if (adding) QuickAdd(vm) { adding = false }
}

/** The few things needed to start: name, number, wage and site. More can be edited later. */
@Composable
private fun QuickAdd(vm: AppViewModel, close: () -> Unit) {
    val sites by vm.sites.collectAsStateWithLifecycle()
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var wage by remember { mutableStateOf("") }
    var site by remember { mutableStateOf("") }
    val c = Site.colors
    val added = L("Worker added", "कामगार जुड़ गया")
    val needName = L("Type the name", "नाम लिखें")
    var problem by remember { mutableStateOf("") }

    Sheet(close) {
        Text(L("Add a worker", "कामगार जोड़ें"), style = AppText.title, color = c.ink)
        Field(L("Name", "नाम"), name, { name = it.take(80) })
        Field(L("Mobile number (to sign in on their phone)", "मोबाइल नंबर (अपने फ़ोन पर साइन इन के लिए)"), phone, { phone = it.take(16) }, keyboardType = KeyboardType.Phone)
        Field(L("Wage for one day (₹)", "एक दिन की मज़दूरी (₹)"), wage, { wage = it.take(7) }, keyboardType = KeyboardType.Decimal)
        Chips { listOf(400, 500, 600, 700, 800, 1000).forEach { r -> Choice("₹$r", wage == "$r", { wage = "$r" }) } }
        if (sites.sites.isNotEmpty()) {
            Text(L("Works at", "कहाँ काम करेगा"), style = AppText.small, color = c.muted)
            Chips { sites.sites.forEach { s -> Choice(s.name, site == s.id, { site = if (site == s.id) "" else s.id }) } }
        }
        if (problem.isNotEmpty()) Text(problem, style = AppText.body, color = c.kiln)
        PrimaryButton(L("Add worker", "कामगार जोड़ें"), {
            if (name.isBlank()) {
                problem = needName
            } else {
                vm.addWorker(name.trim(), phone.trim(), site, toPaise(wage), added) { close() }
            }
        }, Modifier.fillMaxWidth(), icon = Icn.Plus)
        TextAction(L("Add many at once", "एक साथ कई जोड़ें"), {
            close()
            vm.go(Route.WorkersPaste)
        })
    }
}

@Composable
private fun WorkerRow(w: JSONObject, index: Int, onClick: () -> Unit) {
    val c = Site.colors
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 5.dp).appear(index).fillMaxWidth().pressable(onClick = onClick).cardSurface().padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(w.text("full_name"))
        RowSpacer()
        Column(Modifier.weight(1f)) {
            Text(w.text("full_name"), style = AppText.bodyStrong, color = c.ink)
            Text(listOf(w.text("worker_code"), w.text("skill")).filter { it.isNotEmpty() }.joinToString(" · "), style = AppText.small, color = c.muted)
        }
        Column(horizontalAlignment = Alignment.End) {
            StateDot(w.text("state"))
            val due = w.long("balance_paise")
            if (due != 0L) Text(rupees(due), style = AppText.small, color = if (due > 0) c.ink else c.kiln)
        }
    }
}

@Composable
fun StateDot(state: String) {
    when (state) {
        "working" -> StatusDot(L("Working", "काम पर"), Tone.Green)
        "overtime" -> StatusDot(L("Extra hours", "अतिरिक्त घंटे"), Tone.Ochre)
        "checked_out" -> StatusDot(L("Checked out", "चले गए"), Tone.Muted)
        "present" -> StatusDot(L("Present", "हाज़िर"), Tone.Green)
        "half" -> StatusDot(L("Half day", "आधा दिन"), Tone.Ochre)
        "absent" -> StatusDot(L("Absent", "गैरहाज़िर"), Tone.Kiln)
        else -> StatusDot(L("Not marked", "दर्ज नहीं"), Tone.Muted)
    }
}

/** Choose a site for a worker: a row of square choices, plus "no site yet". */
@Composable
private fun SiteChoices(selected: String?, onSelect: (String?) -> Unit, sites: List<app.sitetrack.data.Site>) {
    SectionLabel(stringResource(R.string.site_label))
    Spacer(Modifier.height(8.dp))
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Choice(stringResource(R.string.no_site), selected == null, { onSelect(null) })
        sites.forEach { s -> Choice(s.name, selected == s.id, { onSelect(s.id) }) }
    }
}

@Composable
fun WorkerFormScreen(vm: AppViewModel, worker: Worker?) {
    val busy by vm.busy.collectAsStateWithLifecycle()
    val sites by vm.sites.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.loadSites() }
    var name by rememberSaveable { mutableStateOf(worker?.name ?: "") }
    var phone by rememberSaveable { mutableStateOf(worker?.phone ?: "") }
    var skill by rememberSaveable { mutableStateOf(worker?.skill ?: "") }
    var notes by rememberSaveable { mutableStateOf(worker?.notes ?: "") }
    var siteId by rememberSaveable { mutableStateOf(worker?.siteId) }
    var active by rememberSaveable { mutableStateOf(worker?.active ?: true) }

    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState())) {
        ScreenHeader(
            title = stringResource(if (worker == null) R.string.new_worker else R.string.edit_worker),
            backText = stringResource(R.string.back),
            onBack = { vm.back() },
        )
        Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (worker != null) Text(worker.code, style = AppText.label, color = Site.colors.muted)
            Field(stringResource(R.string.full_name), name, { name = it })
            Field(stringResource(R.string.phone_optional), phone, { phone = it.take(16) }, keyboardType = KeyboardType.Phone)
            Field(stringResource(R.string.skill_optional), skill, { skill = it })
            SiteChoices(siteId, { siteId = it }, sites.sites)
            if (worker != null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Choice(stringResource(R.string.worker_active), active, { active = true })
                    Choice(stringResource(R.string.worker_inactive), !active, { active = false })
                }
            }
            Field(stringResource(R.string.notes_optional), notes, { notes = it }, capitalization = KeyboardCapitalization.Sentences)
            PrimaryButton(stringResource(R.string.save), { vm.saveWorker(worker, name, phone, skill, notes, siteId, active) }, Modifier.fillMaxWidth(), busy = busy)
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
fun WorkersPasteScreen(vm: AppViewModel) {
    val busy by vm.busy.collectAsStateWithLifecycle()
    val sites by vm.sites.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.loadSites() }
    var text by rememberSaveable { mutableStateOf("") }
    var siteId by rememberSaveable { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState())) {
        ScreenHeader(stringResource(R.string.paste_title), backText = stringResource(R.string.back), onBack = { vm.back() })
        Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(stringResource(R.string.paste_body), style = AppText.body, color = Site.colors.muted)
            Field(
                label = stringResource(R.string.workers_title),
                value = text,
                onValueChange = { text = it },
                singleLine = false,
                capitalization = KeyboardCapitalization.Words,
                placeholder = stringResource(R.string.paste_example),
            )
            SiteChoices(siteId, { siteId = it }, sites.sites)
            PrimaryButton(stringResource(R.string.save), { vm.pasteWorkers(text, siteId) }, Modifier.fillMaxWidth(), enabled = text.isNotBlank(), busy = busy)
            Spacer(Modifier.height(24.dp))
        }
    }
}
