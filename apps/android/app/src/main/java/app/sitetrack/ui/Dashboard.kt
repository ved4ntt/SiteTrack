package app.sitetrack.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.vector.ImageVector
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

/** A ring that sweeps to its value, with something written inside. `part` runs from 0 to 1. */
@Composable
fun Ring(part: Float, size: Int, content: @Composable ColumnScope.() -> Unit) {
    val swept by animateFloatAsState(part.coerceIn(0f, 1f), tween(900), label = "ring")
    Box(Modifier.size(size.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = 8.dp.toPx()
            val arc = Size(this.size.width - w, this.size.height - w)
            val at = Offset(w / 2, w / 2)
            drawArc(Color.White.copy(alpha = 0.25f), 0f, 360f, false, at, arc, style = Stroke(w))
            drawArc(Color.White, -90f, 360f * swept, false, at, arc, style = Stroke(w, cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, content = content)
    }
}

/** Sun or moon: switches between the light and dark looks. */
@Composable
fun ThemeButton(vm: AppViewModel) {
    val dark = Site.colors.dark
    IconBtn(if (dark) Icn.Sun else Icn.Moon, "Light or dark", { vm.setTheme(if (dark) "light" else "dark") })
}

/** The contractor's home: what needs attention, today at a glance, money and shortcuts. */
@Composable
fun DashboardScreen(vm: AppViewModel) {
    val session by vm.session.collectAsStateWithLifecycle()
    val load = useLoad(vm, "${vm.orgPath}/dashboard")
    val d = load.data ?: JSONObject()
    val c = Site.colors
    val total = d.optInt("total_workers")
    val present = d.optInt("present_today")
    val approvals = d.optInt("approvals")
    val clashes = d.optInt("clashes")
    val pending = d.optInt("pending_requests")

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenHeader(session.userName, subtitle = greeting()) {
            Row {
                ThemeButton(vm)
                IconBtn(Icn.Bell, "Requests", { vm.go(Route.Requests) }, badge = pending)
            }
        }
        Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            LoadNote(load)
            if (d.optInt("sos") > 0) {
                Banner(L("A worker pressed SOS. Tap to see.", "किसी कामगार ने SOS दबाया है। देखने के लिए टैप करें।"), Tone.Kiln, onClick = { vm.go(Route.Requests) })
            }
            if (load.data != null && (d.optInt("sites") == 0 || total == 0 || d.optInt("waged_workers") == 0)) {
                Card(Modifier.appear()) {
                    SectionLabel(L("Get started", "शुरू करें"))
                    Todo(1, L("Add a site where work happens", "काम की साइट जोड़ें"), d.optInt("sites") > 0) { vm.go(Route.NewSite) }
                    Todo(2, L("Add your workers", "कामगार जोड़ें"), total > 0) { vm.selectTab(Tab.Workers) }
                    Todo(3, L("Set their daily wage", "रोज़ की मज़दूरी तय करें"), d.optInt("waged_workers") > 0) { vm.selectTab(Tab.Workers) }
                }
            }
            if (approvals + clashes > 0) {
                Card(Modifier.appear(1), onClick = { vm.go(Route.Approvals) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBubble(Icn.CircleCheck, if (clashes > 0) c.kiln else c.ochre)
                        RowSpacer()
                        Column(Modifier.weight(1f)) {
                            Text(L("$approvals to approve", "$approvals मंज़ूरी बाकी") + if (clashes > 0) L(" · $clashes clash", " · $clashes फ़र्क़") else "", style = AppText.heading, color = c.ink)
                            Text(L("Workers marked their own attendance", "कामगारों ने खुद हाज़िरी बताई है"), style = AppText.small, color = c.muted)
                        }
                        Icon(Icn.ChevronRight, contentDescription = null, tint = c.muted)
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().appear(2).pressable { vm.selectTab(Tab.Today) }.clip(CardShape).background(brandBrush()).padding(20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(session.access?.orgName ?: "", style = AppText.small, color = Color.White.copy(alpha = 0.8f))
                    Text(L("${counted(present)} of $total present", "$total में से ${counted(present)} हाज़िर"), style = AppText.title, color = Color.White)
                    Text(L("Mark attendance ›", "हाज़िरी लगाएँ ›"), style = AppText.bodyStrong, color = Color.White)
                }
                Ring(if (total == 0) 0f else present.toFloat() / total, 96) {
                    Text("${counted(if (total == 0) 0 else present * 100 / total)}%", style = AppText.figure, color = Color.White)
                }
            }
            Card(Modifier.appear(3)) {
                Row {
                    Tile(Icn.IndianRupee, c.green, L("Pay", "भुगतान"), Modifier.weight(1f)) { vm.selectTab(Tab.Money) }
                    Tile(Icn.Users, c.accent, L("Workers", "कामगार"), Modifier.weight(1f)) { vm.selectTab(Tab.Workers) }
                    Tile(Icn.MapPin, c.ochre, L("Sites", "साइट"), Modifier.weight(1f)) { vm.go(Route.Sites) }
                    Tile(Icn.Map, c.kiln, L("Live map", "लाइव नक्शा"), Modifier.weight(1f)) { vm.go(Route.Live) }
                }
                Row {
                    Tile(Icn.Briefcase, c.accent, L("Tasks", "काम"), Modifier.weight(1f)) { vm.go(Route.Tasks) }
                    Tile(Icn.Wallet, c.ochre, L("Expenses", "खर्च"), Modifier.weight(1f)) { vm.go(Route.Expenses) }
                    Tile(Icn.Megaphone, c.kiln, L("Notices", "सूचना"), Modifier.weight(1f)) { vm.go(Route.Notices) }
                    Tile(Icn.FileText, c.green, L("Reports", "रिपोर्ट"), Modifier.weight(1f)) { vm.go(Route.Reports) }
                }
            }
            Row(Modifier.appear(4), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard(Icn.User, c.accent, L("Working now", "अभी काम पर"), counted(d.optInt("working_now")).toString(), Modifier.weight(1f)) { vm.go(Route.Live) }
                StatCard(Icn.AlarmClock, c.ochre, L("Extra hours", "अतिरिक्त घंटे"), L("${d.optInt("on_overtime")} people", "${d.optInt("on_overtime")} लोग"), Modifier.weight(1f)) { vm.selectTab(Tab.Today) }
            }
            Row(Modifier.appear(5), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard(Icn.IndianRupee, c.green, L("This month's labour", "इस महीने की मज़दूरी"), rupees(d.long("month_cost_paise")), Modifier.weight(1f)) { vm.go(Route.Reports) }
                StatCard(Icn.Wallet, c.kiln, L("To be paid", "देना बाकी"), rupees(d.long("pending_paise")), Modifier.weight(1f)) { vm.selectTab(Tab.Money) }
            }
            StatCard(Icn.Package, c.ochre, L("Other expenses this month", "इस महीने के अन्य खर्च"), rupees(d.long("expenses_month_paise")), Modifier.fillMaxWidth().appear(6)) { vm.go(Route.Expenses) }
            val week = d.list("week")
            if (week.isNotEmpty()) {
                Card(Modifier.appear(7)) {
                    SectionLabel(L("Present, last 7 days", "हाज़िर, पिछले 7 दिन"))
                    val top = week.maxOf { it.optInt("present") }.coerceAtLeast(1)
                    Row(Modifier.fillMaxWidth().height(130.dp), verticalAlignment = Alignment.Bottom) {
                        week.forEach { day ->
                            val n = day.optInt("present")
                            val tall by animateFloatAsState((6f + 80f * n / top), tween(900), label = "bar")
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(n.toString(), style = AppText.nav, color = c.muted)
                                Box(Modifier.width(18.dp).height(tall.dp).clip(RoundedCornerShape(8.dp)).background(brandBrush()))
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
                activity.take(8).forEach { a ->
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
            DockSpace()
        }
    }
}

@Composable
private fun Todo(number: Int, text: String, done: Boolean, onClick: () -> Unit) {
    val c = Site.colors
    Row(Modifier.fillMaxWidth().pressable(enabled = !done, onClick = onClick).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(30.dp).clip(CircleShape).background(if (done) c.green else c.soft), contentAlignment = Alignment.Center) {
            if (done) Icon(Icn.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(17.dp))
            else Text(number.toString(), style = AppText.bodyStrong, color = c.accent)
        }
        RowSpacer()
        Text(text, style = AppText.body, color = if (done) c.muted else c.ink, modifier = Modifier.weight(1f))
        if (!done) Icon(Icn.ChevronRight, contentDescription = null, tint = c.muted)
    }
}

@Composable
private fun actionWord(action: String, inside: Boolean): String = when (action) {
    "in" -> if (inside) L("Checked in", "आ गए") else L("Tried to check in away from site", "साइट से दूर हाज़िरी की कोशिश")
    "out" -> L("Checked out", "चले गए")
    else -> requestName(action)
}
