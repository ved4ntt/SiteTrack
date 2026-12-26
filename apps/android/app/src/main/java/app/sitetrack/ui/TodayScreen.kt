package app.sitetrack.ui

import android.content.Context
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.sitetrack.data.AttendanceRow
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** The daily register: three clear buttons on every worker, and one row to mark everyone. */
@Composable
fun TodayScreen(vm: AppViewModel) {
    val s by vm.today.collectAsStateWithLifecycle()
    val sites by vm.sites.collectAsStateWithLifecycle()
    val session by vm.session.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var extraFor by remember { mutableStateOf<AttendanceRow?>(null) }
    var everyone by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf("") }
    var siteFor by remember { mutableStateOf<AttendanceRow?>(null) }
    LaunchedEffect(Unit) {
        vm.loadToday()
        vm.loadSites()
    }
    val unmarked = s.rows.count { it.mark == null }
    val failed = s.rows.count { s.save[it.workerId] == SaveState.Failed }
    val canMark = vm.can("attendance.mark")
    val business = session.access?.orgName ?: ""
    val copied = L("Filled from the day before", "पिछले दिन से भर दिया")
    val nothing = L("Nothing to copy from the day before", "पिछले दिन से भरने को कुछ नहीं")

    // Mark everyone straight away unless that would overwrite marks already made.
    fun askEveryone(status: String) {
        if (s.rows.any { it.mark != null && it.mark != status && !it.locked }) everyone = status else vm.markEveryone(status, false)
    }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            ScreenHeader(L("Attendance", "हाज़िरी")) {
                IconBtn(Icn.Share2, "Share the day's report", { shareDay(context, business, s.date, s.rows) })
            }
            WeekStrip(s.date, { vm.setDate(it) }, { vm.changeDate(it) })
        }
        item {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Count(L("Present", "हाज़िर"), s.rows.count { it.mark == "present" }, Tone.Green, Modifier.weight(1f))
                    Count(L("Half day", "आधा दिन"), s.rows.count { it.mark == "half" }, Tone.Ochre, Modifier.weight(1f))
                    Count(L("Absent", "गैरहाज़िर"), s.rows.count { it.mark == "absent" }, Tone.Kiln, Modifier.weight(1f))
                    Count(L("Not marked", "बाकी"), unmarked, Tone.Muted, Modifier.weight(1f))
                }
                if (sites.sites.size > 1) {
                    Chips {
                        Choice(L("All sites", "सभी साइट"), s.siteId == null, { vm.filterSite(null) })
                        sites.sites.forEach { site -> Choice(site.name, s.siteId == site.id, { vm.filterSite(site.id) }) }
                    }
                }
                if (canMark && s.rows.isNotEmpty()) {
                    Card {
                        Text(L("Mark everyone", "सबकी एक साथ हाज़िरी"), style = AppText.bodyStrong, color = Site.colors.ink)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BigMark(Icn.Check, L("All present", "सब हाज़िर"), Tone.Green, false, Modifier.weight(1f)) { askEveryone("present") }
                            BigMark(Icn.Clock, L("All half day", "सब आधा दिन"), Tone.Ochre, false, Modifier.weight(1f)) { askEveryone("half") }
                            BigMark(Icn.X, L("All absent", "सब गैरहाज़िर"), Tone.Kiln, false, Modifier.weight(1f)) { askEveryone("absent") }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            GhostButton(L("Same as day before", "पिछले दिन जैसा"), { vm.copyYesterday { n -> note = if (n > 0) copied else nothing } }, Modifier.weight(1f), icon = Icn.History)
                        }
                        if (note.isNotEmpty()) Text(note, style = AppText.small, color = Site.colors.muted)
                    }
                }
            }
        }
        if (failed > 0) item { Banner(L("Some marks are not saved. Tap to retry.", "कुछ हाज़िरी सेव नहीं हुई। दोबारा कोशिश के लिए टैप करें।"), Tone.Ochre, onClick = { vm.retryFailed() }) }
        s.loadError?.let { item { Banner(msgText(it), Tone.Kiln, onClick = { vm.loadToday() }) } }
        if (s.rows.isEmpty() && s.loading) item { Box(Modifier.padding(horizontal = 16.dp)) { Skeletons(3) } }
        if (s.rows.isEmpty() && !s.loading && s.loadError == null) item { Hint(L("No workers yet. Add them under Workers.", "अभी कोई कामगार नहीं। कामगार में जोड़ें।")) }
        itemsIndexed(s.rows, key = { _, r -> r.workerId }) { i, row ->
            WorkerCard(
                row, i, s.save[row.workerId] ?: SaveState.Saved, canMark,
                onMark = { status -> vm.mark(row.workerId, if (row.mark == status) null else status) },
                onExtra = { extraFor = row },
                onSite = { siteFor = row },
                onAnswer = { accept ->
                    val body = JSONObject().put("ids", JSONArray().put(row.reportId)).put("accept", accept)
                    vm.act("POST", "${vm.orgPath}/approvals", body) { vm.loadToday() }
                },
            )
        }
        item { DockSpace() }
    }

    val status = everyone
    if (status != null) {
        Sheet({ everyone = null }) {
            Text(L("Some workers are already marked", "कुछ कामगार पहले से दर्ज हैं"), style = AppText.title, color = Site.colors.ink)
            PrimaryButton(L("Only those not marked", "सिर्फ़ बाकी लोगों को"), {
                vm.markEveryone(status, true)
                everyone = null
            }, Modifier.fillMaxWidth())
            GhostButton(L("Change everyone", "सबको बदलें"), {
                vm.markEveryone(status, false)
                everyone = null
            }, Modifier.fillMaxWidth())
        }
    }

    val row = extraFor
    if (row != null) ExtraHoursSheet(vm, row, s.date) { extraFor = null }
    val moving = siteFor
    if (moving != null) SitePicker(vm, listOf(moving.workerId), moving.siteId ?: "") {
        siteFor = null
        vm.loadToday()
    }
}

@Composable
private fun ExtraHoursSheet(vm: AppViewModel, row: AttendanceRow, date: LocalDate, close: () -> Unit) {
    var minutes by remember(row.workerId) { mutableIntStateOf(row.otMinutes) }
    val c = Site.colors
    val saved = L("Extra hours saved", "अतिरिक्त घंटे सेव हुए")
    Dialog(
        L("Extra hours", "अतिरिक्त घंटे"),
        L("Save", "सेव करें"),
        {
            val body = JSONObject().put("date", date.toString()).put("minutes", minutes)
            vm.act("PUT", "${vm.orgPath}/workers/${row.workerId}/overtime", body, saved) { vm.loadToday() }
            close()
        },
        close,
    ) {
        Text(L("Time ${row.name} worked after the normal shift.", "${row.name} ने शिफ़्ट के बाद कितना काम किया।"), style = AppText.body, color = c.muted)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            Step("−") { minutes = (minutes - 30).coerceAtLeast(0) }
            Text(hours(minutes), style = AppText.hero, color = c.ink, textAlign = TextAlign.Center, modifier = Modifier.width(130.dp))
            Step("+") { minutes = (minutes + 30).coerceAtMost(960) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0, 60, 120, 180, 240).forEach { m -> Choice(if (m == 0) "0" else "${m / 60} h", minutes == m, { minutes = m }, Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun Step(sign: String, onClick: () -> Unit) {
    Box(Modifier.size(54.dp).pressable(onClick = onClick).clip(CircleShape).background(Site.colors.soft), contentAlignment = Alignment.Center) {
        Text(sign, style = AppText.hero, color = Site.colors.accent)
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
                val fill by animateColorAsState(if (on) c.accent else Color.Transparent, label = "day")
                val grow by animateFloatAsState(if (on) 1.12f else 1f, spring(dampingRatio = 0.5f), label = "grow")
                Column(Modifier.weight(1f).clickable { onPick(d) }.padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(d.format(DateTimeFormatter.ofPattern("EEE", locale)), style = AppText.nav, color = c.muted)
                    Box(Modifier.size(36.dp).graphicsLayer { scaleX = grow; scaleY = grow }.clip(CircleShape).background(fill), contentAlignment = Alignment.Center) {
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
        Text(counted(count).toString(), style = AppText.figure, color = toneColor(tone))
        Text(label, style = AppText.nav, color = Site.colors.muted, maxLines = 1)
    }
}

/** A large coloured button with a picture and a word; fills with its colour when chosen. */
@Composable
fun BigMark(icon: ImageVector, label: String, tone: Tone, selected: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val color = toneColor(tone)
    val fill by animateColorAsState(if (selected) color else color.copy(alpha = 0.11f), label = "mark")
    val ink by animateColorAsState(if (selected) Color.White else color, label = "markInk")
    val pop by animateFloatAsState(if (selected) 1.04f else 1f, spring(dampingRatio = 0.35f, stiffness = 500f), label = "pop")
    Column(
        modifier.graphicsLayer { scaleX = pop; scaleY = pop }.pressable(enabled = enabled, onClick = onClick)
            .clip(RoundedCornerShape(16.dp)).background(fill).padding(vertical = 9.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(20.dp))
        Text(label, style = AppText.label, color = ink, maxLines = 1)
    }
}

@Composable
private fun WorkerCard(
    row: AttendanceRow,
    index: Int,
    save: SaveState,
    canMark: Boolean,
    onMark: (String) -> Unit,
    onExtra: () -> Unit,
    onSite: () -> Unit,
    onAnswer: (Boolean) -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val c = Site.colors
    val open = canMark && !row.locked
    Column(
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp).appear(index).fillMaxWidth().cardSurface().animateContentSize().padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(row.name)
            RowSpacer()
            Column(Modifier.weight(1f)) {
                Text(row.name, style = AppText.bodyStrong, color = c.ink)
                Text(listOfNotNull(row.code, row.skill).joinToString(" · "), style = AppText.small, color = c.muted)
            }
            when {
                save == SaveState.Saving -> Spinner(c.accent, 18.dp)
                save == SaveState.Failed -> Stamp(L("Not saved", "सेव नहीं"), Tone.Ochre, filled = true)
                row.locked -> Stamp(L("Locked", "बंद"), Tone.Muted)
            }
        }
        if (row.selfInAt != null) {
            if (row.selfInInside) {
                Text(L("Checked in at ", "आने का समय: ") + istTime(row.selfInAt, locale), style = AppText.small, color = c.green)
            } else {
                Text(L("Tried from ${row.selfInDistance} m away", "${row.selfInDistance} मी दूर से कोशिश"), style = AppText.small, color = c.ochre)
            }
        }
        if (row.onLeave) Text(L("On approved leave", "मंज़ूर छुट्टी पर"), style = AppText.small, color = c.ochre)
        Row(Modifier.clip(RoundedCornerShape(50)).background(c.soft).clickable(enabled = open, onClick = onSite).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icn.MapPin, contentDescription = null, tint = c.accent, modifier = Modifier.size(15.dp))
            RowSpacer(6)
            Text(row.siteName ?: L("Choose site", "साइट चुनें"), style = AppText.label, color = c.accent)
            if (open) Text("  ▾", style = AppText.label, color = c.accent)
        }
        val said = row.reportStatus
        if (said != null && row.reportResolution == "pending" && said != row.mark) {
            val clash = row.mark != null
            val tone = if (clash) c.kiln else c.ochre
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(tone.copy(alpha = 0.10f)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val mine = row.mark?.let { markName(it) } ?: ""
                Text(
                    if (clash) L("Clash: you marked $mine, worker says ${markName(said)}", "फ़र्क़: आपने $mine लिखा, कामगार ने ${markName(said)} बताया")
                    else L("Worker says: ${markName(said)}", "कामगार ने बताया: ${markName(said)}"),
                    style = AppText.bodyStrong, color = tone,
                )
                if (canMark) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PrimaryButton(if (clash) L("Use worker's", "कामगार की मानें") else L("Approve", "मंज़ूर करें"), { onAnswer(true) }, Modifier.weight(1f))
                        GhostButton(if (clash) L("Keep mine", "मेरी रखें") else L("Reject", "नामंज़ूर"), { onAnswer(false) }, Modifier.weight(1f))
                    }
                }
            }
        } else if (row.selfInInside && row.mark == "absent") {
            Text(L("Clash: marked absent, but checked in at the site", "फ़र्क़: गैरहाज़िर लिखा, पर साइट पर हाज़िरी लगाई थी"), style = AppText.small, color = c.kiln)
        } else if (said != null && said == row.mark) {
            Text(L("Worker agrees ✓", "कामगार सहमत ✓"), style = AppText.small, color = c.green)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BigMark(Icn.Check, L("Present", "हाज़िर"), Tone.Green, row.mark == "present", Modifier.weight(1f), open) { onMark("present") }
            BigMark(Icn.Clock, L("Half day", "आधा दिन"), Tone.Ochre, row.mark == "half", Modifier.weight(1f), open) { onMark("half") }
            BigMark(Icn.X, L("Absent", "गैरहाज़िर"), Tone.Kiln, row.mark == "absent", Modifier.weight(1f), open) { onMark("absent") }
        }
        if (open && (row.mark == "present" || row.mark == "half") && save == SaveState.Saved) {
            GhostButton(
                if (row.otMinutes > 0) L("Extra hours: ", "अतिरिक्त घंटे: ") + hours(row.otMinutes) else L("Add extra hours", "अतिरिक्त घंटे जोड़ें"),
                onExtra, Modifier.fillMaxWidth(), icon = Icn.AlarmClock,
            )
        }
    }
}

@Composable
fun markName(mark: String): String = when (mark) {
    "present" -> L("Present", "हाज़िर")
    "half" -> L("Half day", "आधा दिन")
    "absent" -> L("Absent", "गैरहाज़िर")
    else -> L("Not marked", "दर्ज नहीं")
}

/** A short text of the day, ready to send on WhatsApp. */
private fun shareDay(context: Context, business: String, date: LocalDate, rows: List<AttendanceRow>) {
    val text = StringBuilder("$business\nAttendance ${date.format(DateTimeFormatter.ofPattern("d MMM yyyy", java.util.Locale.ENGLISH))}\n")
    listOf("present" to "Present", "half" to "Half day", "absent" to "Absent", "" to "Not marked").forEach { (mark, title) ->
        val names = rows.filter { (it.mark ?: "") == mark }.map { if (it.otMinutes > 0) "${it.name} (+${hours(it.otMinutes)} extra)" else it.name }
        if (names.isNotEmpty()) text.append("\n$title: ${names.size}\n").append(names.joinToString(", ")).append('\n')
    }
    shareText(context, text.toString())
}
