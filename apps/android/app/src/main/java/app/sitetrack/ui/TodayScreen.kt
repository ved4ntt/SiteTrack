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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.sitetrack.R
import app.sitetrack.data.AttendanceRow
import java.time.format.DateTimeFormatter

/** The daily register: one line per worker, tap to cycle present, half day, absent. */
@Composable
fun TodayScreen(vm: AppViewModel) {
    val s by vm.today.collectAsStateWithLifecycle()
    val sites by vm.sites.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        vm.loadToday()
        vm.loadSites()
    }
    val locale = LocalConfiguration.current.locales[0]
    val dateText = remember(s.date, locale) { s.date.format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy", locale)) }
    val isToday = s.date == istToday()
    val present = s.rows.count { it.mark == "present" }
    val half = s.rows.count { it.mark == "half" }
    val absent = s.rows.count { it.mark == "absent" }
    val unmarked = s.rows.count { it.mark == null }
    val failed = s.rows.count { s.save[it.workerId] == SaveState.Failed }
    val canMark = vm.can("attendance.mark")

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(stringResource(R.string.today_title))

        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            TextAction("‹", { vm.changeDate(-1) }, Modifier.padding(horizontal = 8.dp))
            Text(dateText, style = AppText.heading, color = Site.colors.ink)
            if (isToday) {
                Spacer(Modifier.width(10.dp))
                Stamp(stringResource(R.string.today_label), Tone.Ink)
            }
            Spacer(Modifier.weight(1f))
            TextAction("›", { vm.changeDate(1) }, Modifier.padding(horizontal = 8.dp), tone = if (isToday) Tone.Muted else Tone.Ink)
        }

        Text(
            stringResource(R.string.total_line, present, half, absent, unmarked),
            style = AppText.bodyStrong,
            color = Site.colors.ink,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
        )

        if (sites.sites.size > 1) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Choice(stringResource(R.string.all_sites), s.siteId == null, { vm.filterSite(null) })
                sites.sites.forEach { site -> Choice(site.name, s.siteId == site.id, { vm.filterSite(site.id) }) }
            }
        }

        if (canMark && unmarked > 0) {
            GhostButton(
                stringResource(R.string.mark_all_present),
                { vm.markAllPresent() },
                Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }

        if (failed > 0) Banner(stringResource(R.string.not_saved), Tone.Ochre, onClick = { vm.retryFailed() })
        s.loadError?.let { Banner(msgText(it), Tone.Kiln, onClick = { vm.loadToday() }) }

        Rule()
        when {
            s.rows.isEmpty() && s.loading -> Hint(stringResource(R.string.loading))
            s.rows.isEmpty() && s.loadError == null -> Hint(stringResource(R.string.no_workers_today))
            else -> LazyColumn(Modifier.fillMaxSize()) {
                items(s.rows, key = { it.workerId }) { row ->
                    RegisterLine(row, s.save[row.workerId] ?: SaveState.Saved, onTap = { vm.tapRow(row.workerId) })
                    Rule(Modifier.padding(horizontal = 20.dp))
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}

@Composable
private fun RegisterLine(row: AttendanceRow, save: SaveState, onTap: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = !row.locked, onClick = onTap)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(row.name, style = AppText.bodyStrong, color = Site.colors.ink)
            val detail = listOfNotNull(row.code, row.skill).joinToString(" · ")
            Text(detail, style = AppText.small, color = Site.colors.muted)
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
            row.mark == "half" -> Stamp(stringResource(R.string.status_half), Tone.Green, modifier)
            row.mark == "absent" -> Stamp(stringResource(R.string.status_absent), Tone.Kiln, modifier)
            else -> Stamp("—", Tone.Muted, modifier)
        }
    }
}
