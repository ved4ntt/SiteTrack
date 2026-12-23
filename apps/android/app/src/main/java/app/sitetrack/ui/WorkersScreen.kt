package app.sitetrack.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.sitetrack.R
import app.sitetrack.data.Worker

@Composable
fun WorkersScreen(vm: AppViewModel) {
    val st by vm.workers.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(Unit) { vm.loadWorkers() }
    val canWrite = vm.can("workers.write")
    val q = query.trim().lowercase()
    val list = remember(st.workers, q) {
        val sorted = st.workers.sortedWith(compareBy({ !it.active }, { it.name.lowercase() }))
        if (q.isEmpty()) sorted else sorted.filter { it.name.lowercase().contains(q) || it.code.lowercase().contains(q) || (it.phone ?: "").contains(q) }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(stringResource(R.string.workers_title)) {
            if (canWrite) TextAction(stringResource(R.string.add_worker), { vm.go(Route.WorkerForm(null)) }, tone = Tone.Kiln)
        }
        Column(Modifier.padding(horizontal = 20.dp)) {
            Field(stringResource(R.string.search_workers), query, { query = it }, capitalization = KeyboardCapitalization.None)
        }
        if (canWrite) {
            Row(Modifier.padding(horizontal = 16.dp)) { TextAction(stringResource(R.string.add_many), { vm.go(Route.WorkersPaste) }) }
        }
        st.error?.let { Banner(msgText(it), Tone.Kiln, onClick = { vm.loadWorkers() }) }
        when {
            list.isEmpty() && st.loading -> Hint(stringResource(R.string.loading))
            list.isEmpty() && st.error == null -> Hint(stringResource(R.string.no_workers))
            else -> LazyColumn(Modifier.fillMaxSize()) {
                items(list, key = { it.id }) { w ->
                    WorkerLine(w, onClick = if (canWrite) ({ vm.go(Route.WorkerForm(w)) }) else null)
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}

@Composable
private fun WorkerLine(w: Worker, onClick: (() -> Unit)?) {
    Row(
        Modifier
            .padding(horizontal = 16.dp, vertical = 5.dp)
            .fillMaxWidth()
            .cardSurface()
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(w.name)
        RowSpacer()
        Column(Modifier.weight(1f)) {
            Text(w.name, style = AppText.bodyStrong, color = if (w.active) Site.colors.ink else Site.colors.muted)
            Text(listOfNotNull(w.code, w.skill).joinToString(" · "), style = AppText.small, color = Site.colors.muted)
            val line2 = listOfNotNull(w.phone, w.siteName).joinToString(" · ")
            if (line2.isNotEmpty()) Text(line2, style = AppText.small, color = Site.colors.muted)
        }
        if (!w.active) Stamp(stringResource(R.string.inactive_stamp), Tone.Muted)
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
