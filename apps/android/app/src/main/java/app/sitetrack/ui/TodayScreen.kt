package app.sitetrack.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.sitetrack.data.AttendanceRow
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** The daily register. Tap a worker to cycle present, half day, absent. */
@Composable
fun TodayScreen(vm: AppViewModel) {
    val s by vm.today.collectAsStateWithLifecycle()
    val sites by vm.sites.collectAsStateWithLifecycle()
    var overtimeFor by remember { mutableStateOf<AttendanceRow?>(null) }
    LaunchedEffect(Unit) {
        vm.loadToday()
        vm.loadSites()
    }
    val unmarked = s.rows.count { it.mark == null }
    val failed = s.rows.count { s.save[it.workerId] == SaveState.Failed }
    val canMark = vm.can("attendance.mark")

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            ScreenHeader(L("Attendance", "हाज़िरी"))
            WeekStrip(s.date, { vm.setDate(it) }, { vm.changeDate(it) })
        }
        item {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Count(L("Present", "हाज़िर"), s.rows.count { it.mark == "present" }, Tone.Green, Modifier.weight(1f))
                    Count(L("Half", "आधा"), s.rows.count { it.mark == "half" }, Tone.Ochre, Modifier.weight(1f))
                    Count(L("Absent", "गैरहाज़िर"), s.rows.count { it.mark == "absent" }, Tone.Kiln, Modifier.weight(1f))
                    Count(L("Left", "बाकी"), unmarked, Tone.Muted, Modifier.weight(1f))
                }
                if (sites.sites.size > 1) {
                    Chips {
                        Choice(L("All sites", "सभी साइट"), s.siteId == null, { vm.filterSite(null) })
                        sites.sites.forEach { site -> Choice(site.name, s.siteId == site.id, { vm.filterSite(site.id) }) }
                    }
                }
                if (canMark && unmarked > 0) {
                    PrimaryButton(L("Mark all present", "सबको हाज़िर करें"), { vm.markAllPresent() }, Modifier.fillMaxWidth(), icon = Icn.Check)
                }
            }
        }
        if (failed > 0) item { Banner(L("Some marks are not saved. Tap to retry.", "कुछ हाज़िरी सेव नहीं हुई। दोबारा कोशिश के लिए टैप करें।"), Tone.Ochre, onClick = { vm.retryFailed() }) }
        s.loadError?.let { item { Banner(msgText(it), Tone.Kiln, onClick = { vm.loadToday() }) } }
        if (s.rows.isEmpty() && s.loading) item { Hint(L("Loading…", "लोड हो रहा है…")) }
        if (s.rows.isEmpty() && !s.loading && s.loadError == null) item { Hint(L("No workers yet. Add them under Workers.", "अभी कोई कामगार नहीं। कामगार में जोड़ें।")) }
        items(s.rows, key = { it.workerId }) { row ->
            WorkerCard(row, s.save[row.workerId] ?: SaveState.Saved, canMark, { vm.tapRow(row.workerId) }, { overtimeFor = row })
        }
        item { Spacer(Modifier.height(16.dp)) }
    }

    val row = overtimeFor
    if (row != null) {
        var minutes by remember(row.workerId) { mutableIntStateOf(row.otMinutes) }
        Dialog(
            L("Overtime for ${row.name}", "${row.name} का ओवरटाइम"),
            L("Save", "सेव करें"),
            {
                val body = JSONObject().put("date", s.date.toString()).put("minutes", minutes)
                vm.act("PUT", "${vm.orgPath}/workers/${row.workerId}/overtime", body) { vm.loadToday() }
                overtimeFor = null
            },
            { overtimeFor = null },
        ) {
            listOf(listOf(0, 30, 60), listOf(90, 120, 180), listOf(240, 300, 360)).forEach { line ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    line.forEach { m -> Choice(hours(m), minutes == m, { minutes = m }, Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** Month and day on top, then seven days; you cannot go past today. */
@Composable
fun WeekStrip(selected: LocalDate, onPick: (LocalDate) -> Unit, onStep: (Long) -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val c = Site.colors
    val end = selected.plusDays(3).let { if (it.isAfter(istToday())) istToday() else it }
    val days = (6 downTo 0).map { end.minusDays(it.toLong()) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconBtn(Icn.ChevronLeft, "Previous day", { onStep(-1) })
            Text(selected.format(DateTimeFormatter.ofPattern("d MMMM yyyy", locale)), style = AppText.heading, color = c.ink, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            IconBtn(Icn.ChevronRight, "Next day", { onStep(1) })
        }
        Row(Modifier.fillMaxWidth()) {
            days.forEach { d ->
                val on = d == selected
                Column(Modifier.weight(1f).clickable { onPick(d) }.padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(d.format(DateTimeFormatter.ofPattern("EEE", locale)), style = AppText.nav, color = c.muted)
                    Box(Modifier.size(36.dp).clip(CircleShape).background(if (on) c.accent else Color.Transparent), contentAlignment = Alignment.Center) {
                        Text(d.dayOfMonth.toString(), style = AppText.bodyStrong, color = if (on) Color.White else c.ink)
                    }
                }
            }
        }
    }
}

@Composable
private fun Count(label: String, count: Int, tone: Tone, modifier: Modifier) {
    Column(modifier.cardSurface().padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(count.toString(), style = AppText.figure, color = toneColor(tone))
        Text(label, style = AppText.nav, color = Site.colors.muted, maxLines = 1)
    }
}

@Composable
private fun WorkerCard(row: AttendanceRow, save: SaveState, canMark: Boolean, onTap: () -> Unit, onOvertime: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val c = Site.colors
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 5.dp).fillMaxWidth().cardSurface().clickable(enabled = canMark && !row.locked, onClick = onTap).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(row.name)
        RowSpacer()
        Column(Modifier.weight(1f)) {
            Text(row.name, style = AppText.bodyStrong, color = c.ink)
            Text(listOfNotNull(row.code, row.skill).joinToString(" · "), style = AppText.small, color = c.muted)
            if (row.selfInAt != null) {
                if (row.selfInInside) {
                    Text(L("Checked in ", "आए ") + istTime(row.selfInAt, locale), style = AppText.small, color = c.green)
                } else {
                    Text(L("Tried from ${row.selfInDistance} m away", "${row.selfInDistance} मी दूर से कोशिश"), style = AppText.small, color = c.ochre)
                }
            }
            if (row.onLeave) Text(L("On approved leave", "मंज़ूर छुट्टी पर"), style = AppText.small, color = c.ochre)
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val modifier = if (save == SaveState.Saving) Modifier.alpha(0.55f) else Modifier
            when {
                save == SaveState.Failed -> Stamp("!", Tone.Ochre, modifier, filled = true)
                row.mark == "present" -> Stamp(L("Present", "हाज़िर"), Tone.Green, modifier, filled = true)
                row.mark == "half" -> Stamp(L("Half day", "आधा दिन"), Tone.Ochre, modifier, filled = true)
                row.mark == "absent" -> Stamp(L("Absent", "गैरहाज़िर"), Tone.Kiln, modifier, filled = true)
                else -> Stamp(L("Tap to mark", "टैप करें"), Tone.Muted, modifier)
            }
            if (canMark && (row.mark == "present" || row.mark == "half")) {
                Stamp(if (row.otMinutes > 0) "OT " + hours(row.otMinutes) else "+ OT", Tone.Accent, Modifier.clickable(onClick = onOvertime))
            }
        }
    }
}
