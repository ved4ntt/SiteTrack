package app.sitetrack.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime

@Composable
fun greeting(): String {
    val h = LocalTime.now().hour
    return if (h < 12) L("Good morning 👋", "सुप्रभात 👋") else if (h < 17) L("Good afternoon 👋", "नमस्कार 👋") else L("Good evening 👋", "शुभ संध्या 👋")
}

/** A ring with something written inside it. `part` runs from 0 to 1. */
@Composable
fun Ring(part: Float, size: Int, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.size(size.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = 7.dp.toPx()
            val arc = Size(this.size.width - w, this.size.height - w)
            val at = Offset(w / 2, w / 2)
            drawArc(Color.White.copy(alpha = 0.28f), 0f, 360f, false, at, arc, style = Stroke(w))
            drawArc(Color.White, -90f, 360f * part.coerceIn(0f, 1f), false, at, arc, style = Stroke(w, cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, content = content)
    }
}

/** The contractor's home: today at a glance, money, shortcuts and what just happened. */
@Composable
fun DashboardScreen(vm: AppViewModel) {
    val session by vm.session.collectAsStateWithLifecycle()
    val load = useLoad(vm, "${vm.orgPath}/dashboard")
    val d = load.data ?: JSONObject()
    val c = Site.colors
    val total = d.optInt("total_workers")
    val present = d.optInt("present_today")
    val pending = d.optInt("pending_requests")

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenHeader(session.userName, subtitle = greeting()) {
            IconBtn(Icn.Bell, "Requests", { vm.go(Route.Requests) }, badge = pending)
        }
        Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            LoadNote(load)
            if (d.optInt("sos") > 0) {
                Banner(L("A worker pressed SOS. Tap to see.", "किसी कामगार ने SOS दबाया है। देखने के लिए टैप करें।"), Tone.Kiln, onClick = { vm.go(Route.Requests) })
            }
            Row(
                Modifier.fillMaxWidth().clip(CardShape).background(brandBrush()).clickable { vm.selectTab(Tab.Today) }.padding(20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(session.access?.orgName ?: "", style = AppText.small, color = Color.White.copy(alpha = 0.8f))
                    Text(L("$present of $total present", "$total में से $present हाज़िर"), style = AppText.title, color = Color.White)
                    Text(L("Tap to mark attendance ›", "हाज़िरी लगाने के लिए टैप करें ›"), style = AppText.small, color = Color.White.copy(alpha = 0.9f))
                }
                Ring(if (total == 0) 0f else present.toFloat() / total, 96) {
                    Text("${if (total == 0) 0 else present * 100 / total}%", style = AppText.figure, color = Color.White)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard(Icn.Users, c.ochre, L("Total workers", "कुल कामगार"), total.toString(), Modifier.weight(1f)) { vm.selectTab(Tab.Workers) }
                StatCard(Icn.CircleCheck, c.green, L("Present today", "आज हाज़िर"), present.toString(), Modifier.weight(1f)) { vm.selectTab(Tab.Today) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard(Icn.User, c.accent, L("Working now", "अभी काम पर"), d.optInt("working_now").toString(), Modifier.weight(1f)) { vm.go(Route.Live) }
                StatCard(Icn.AlarmClock, c.ochre, L("On overtime", "ओवरटाइम पर"), d.optInt("on_overtime").toString(), Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard(Icn.IndianRupee, c.accent, L("This month's labour", "इस महीने की मज़दूरी"), rupees(d.long("month_cost_paise")), Modifier.weight(1f)) { vm.go(Route.Reports) }
                StatCard(Icn.Wallet, c.kiln, L("To be paid", "देना बाकी"), rupees(d.long("pending_paise")), Modifier.weight(1f)) { vm.go(Route.Reports) }
            }
            Card {
                Row {
                    Tile(Icn.Map, c.green, L("Live location", "लाइव लोकेशन"), Modifier.weight(1f)) { vm.go(Route.Live) }
                    Tile(Icn.ListChecks, c.accent, L("Tasks", "काम") + " (${d.optInt("open_tasks")})", Modifier.weight(1f)) { vm.go(Route.Tasks) }
                    Tile(Icn.HandCoins, c.ochre, L("Requests", "अनुरोध"), Modifier.weight(1f)) { vm.go(Route.Requests) }
                    Tile(Icn.FileText, c.kiln, L("Reports", "रिपोर्ट"), Modifier.weight(1f)) { vm.go(Route.Reports) }
                }
            }
            val week = d.list("week")
            if (week.isNotEmpty()) {
                Card {
                    SectionLabel(L("Present, last 7 days", "हाज़िर, पिछले 7 दिन"))
                    val top = week.maxOf { it.optInt("present") }.coerceAtLeast(1)
                    Row(Modifier.fillMaxWidth().height(120.dp), verticalAlignment = Alignment.Bottom) {
                        week.forEach { day ->
                            val n = day.optInt("present")
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(n.toString(), style = AppText.nav, color = c.muted)
                                Box(Modifier.width(18.dp).height((4 + 70 * n / top).dp).clip(RoundedCornerShape(6.dp)).background(brandBrush()))
                                Text(LocalDate.parse(day.text("date")).dayOfMonth.toString(), style = AppText.nav, color = c.muted)
                            }
                        }
                    }
                }
            }
            Card {
                SectionLabel(L("Recent activity", "हाल की गतिविधि"))
                val activity = d.list("activity")
                if (activity.isEmpty()) Text(L("Check-ins and requests will show here.", "हाज़िरी और अनुरोध यहाँ दिखेंगे।"), style = AppText.small, color = c.muted)
                activity.forEach { a ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(a.text("name"), 36)
                        RowSpacer(10)
                        Column(Modifier.weight(1f)) {
                            Text(a.text("name"), style = AppText.bodyStrong, color = c.ink)
                            Text(actionWord(a.text("action"), a.optInt("inside") == 1), style = AppText.small, color = c.muted)
                        }
                        Text(clock(a.text("at")), style = AppText.small, color = c.muted)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun actionWord(action: String, inside: Boolean): String = when (action) {
    "in" -> if (inside) L("Checked in", "आ गए") else L("Tried to check in away from site", "साइट से दूर हाज़िरी की कोशिश")
    "out" -> L("Checked out", "चले गए")
    else -> requestName(action)
}
