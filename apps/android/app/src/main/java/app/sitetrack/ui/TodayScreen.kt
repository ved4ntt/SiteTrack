package app.sitetrack.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.sitetrack.R
import app.sitetrack.data.AttendanceRow
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** The daily register: a date strip, totals, then one card per worker. Tap to cycle present, half day, absent. */
@Composable
fun TodayScreen(vm: AppViewModel) {
    val s by vm.today.collectAsStateWithLifecycle()
    val sites by vm.sites.collectAsStateWithLifecycle()
    val session by vm.session.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        vm.loadToday()
        vm.loadSites()
    }
    val present = s.rows.count { it.mark == "present" }
    val half = s.rows.count { it.mark == "half" }
    val absent = s.rows.count { it.mark == "absent" }
    val unmarked = s.rows.count { it.mark == null }
    val failed = s.rows.count { s.save[it.workerId] == SaveState.Failed }
    val canMark = vm.can("attendance.mark")

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            ScreenHeader(
                title = stringResource(R.string.hello_name, session.userName),
                subtitle = session.access?.orgName,
                below = { DateStrip(s.date, { vm.setDate(it) }, { vm.changeDate(it) }) },
            )
        }
        item {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionLabel(stringResource(R.string.today_title))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Total(stringResource(R.string.status_present), present, Tone.Green, Modifier.weight(1f))
                    Total(stringResource(R.string.status_half), half, Tone.Ochre, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Total(stringResource(R.string.status_absent), absent, Tone.Kiln, Modifier.weight(1f))
                    Total(stringResource(R.string.status_unmarked), unmarked, Tone.Muted, Modifier.weight(1f))
                }
                if (sites.sites.size > 1) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Choice(stringResource(R.string.all_sites), s.siteId == null, { vm.filterSite(null) })
                        sites.sites.forEach { site -> Choice(site.name, s.siteId == site.id, { vm.filterSite(site.id) }) }
                    }
                }
                if (canMark && unmarked > 0) {
                    PrimaryButton(stringResource(R.string.mark_all_present), { vm.markAllPresent() }, Modifier.fillMaxWidth())
                }
            }
        }
        if (failed > 0) item { Banner(stringResource(R.string.not_saved), Tone.Ochre, onClick = { vm.retryFailed() }) }
        s.loadError?.let { item { Banner(msgText(it), Tone.Kiln, onClick = { vm.loadToday() }) } }
        if (s.rows.isEmpty() && s.loading) item { Hint(stringResource(R.string.loading)) }
        if (s.rows.isEmpty() && !s.loading && s.loadError == null) item { Hint(stringResource(R.string.no_workers_today)) }
        items(s.rows, key = { it.workerId }) { row ->
            WorkerCard(row, s.save[row.workerId] ?: SaveState.Saved, onTap = { vm.tapRow(row.workerId) })
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

/** Five days at a time inside the dark header. The arrows move one day; you cannot go past today. */
@Composable
private fun DateStrip(selected: LocalDate, onPick: (LocalDate) -> Unit, onStep: (Long) -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val end = selected.plusDays(2).let { if (it.isAfter(istToday())) istToday() else it }
    val days = (4 downTo 0).map { end.minusDays(it.toLong()) }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(22.dp)).background(Color.Black.copy(alpha = 0.45f)).padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StripArrow("‹") { onStep(-1) }
        days.forEach { d ->
            val on = d == selected
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(if (on) Site.colors.accent else Color.Transparent)
                    .clickable { onPick(d) }.padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(d.format(DateTimeFormatter.ofPattern("EEE", locale)), style = AppText.small, color = Color.White.copy(alpha = 0.7f))
                Text(d.dayOfMonth.toString(), style = AppText.bodyStrong, color = Color.White)
            }
        }
        StripArrow("›") { onStep(1) }
    }
}

@Composable
private fun StripArrow(text: String, onClick: () -> Unit) {
    Box(Modifier.size(width = 30.dp, height = 52.dp).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text(text, style = AppText.title, color = Color.White)
    }
}

@Composable
private fun Total(label: String, count: Int, tone: Tone, modifier: Modifier) {
    Row(modifier.cardSurface().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(RoundedCornerShape(50)).background(toneColor(tone)))
        RowSpacer(8)
        Text(label, style = AppText.small, color = Site.colors.muted, modifier = Modifier.weight(1f))
        Text(count.toString(), style = AppText.figure, color = Site.colors.ink)
    }
}

@Composable
private fun WorkerCard(row: AttendanceRow, save: SaveState, onTap: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    Row(
        Modifier
            .padding(horizontal = 16.dp, vertical = 5.dp)
            .fillMaxWidth()
            .cardSurface()
            .clickable(enabled = !row.locked, onClick = onTap)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(row.name)
        RowSpacer()
        Column(Modifier.weight(1f)) {
            Text(row.name, style = AppText.bodyStrong, color = Site.colors.ink)
            Text(listOfNotNull(row.code, row.skill).joinToString(" · "), style = AppText.small, color = Site.colors.muted)
            if (row.selfInAt != null) {
                if (row.selfInInside) {
                    Text(stringResource(R.string.checked_in_at, istTime(row.selfInAt, locale)), style = AppText.small, color = Site.colors.green)
                } else {
                    Text(stringResource(R.string.tried_from, row.selfInDistance), style = AppText.small, color = Site.colors.ochre)
                }
            }
            if (row.locked) {
                Text(stringResource(R.string.locked_day), style = AppText.small, color = Site.colors.ochre)
            } else if (row.markedBy != null && row.mark != null && save == SaveState.Saved) {
                Text(stringResource(R.string.marked_by, row.markedBy), style = AppText.small, color = Site.colors.muted)
            }
        }
        val modifier = if (save == SaveState.Saving) Modifier.alpha(0.55f) else Modifier
        when {
            save == SaveState.Failed -> Stamp("!", Tone.Ochre, modifier, filled = true)
            row.mark == "present" -> Stamp(stringResource(R.string.status_present), Tone.Green, modifier, filled = true)
            row.mark == "half" -> Stamp(stringResource(R.string.status_half), Tone.Ochre, modifier, filled = true)
            row.mark == "absent" -> Stamp(stringResource(R.string.status_absent), Tone.Kiln, modifier, filled = true)
            else -> Stamp("—", Tone.Muted, modifier)
        }
    }
}
