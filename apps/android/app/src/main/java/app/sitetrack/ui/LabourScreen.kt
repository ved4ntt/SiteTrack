package app.sitetrack.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.sitetrack.R
import app.sitetrack.ShiftService
import app.sitetrack.data.WorkDay
import app.sitetrack.data.WorkLink
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate

/** The labourer's side: Home, History, Earnings, Profile, with requests, tasks and photos on top. */
@Composable
fun LabourShell(vm: AppViewModel) {
    val work by vm.work.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var page by rememberSaveable { mutableStateOf("") }
    var slipPath by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(Unit) { vm.loadWork() }
    BackHandler(enabled = page.isNotEmpty() || tab != 0) { if (page.isNotEmpty()) page = "" else tab = 0 }

    val link = work.links.firstOrNull { it.orgId == work.orgId }
    if (link == null) {
        NotLinked(vm, work.loading, work.error)
        return
    }
    val today = link.history.firstOrNull()
    val working = today?.checkIn?.inside == true && today.checkOut == null
    // Location is shared only between Check in and Check out, with a notification showing the whole time.
    LaunchedEffect(link.orgId, working) {
        if (working) ShiftService.start(context, link.orgId) else ShiftService.stop(context)
    }

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            when (page) {
                "requests" -> MyRequests(vm, link) { page = "" }
                "tasks" -> MyTasks(vm, link) { page = "" }
                "photos" -> MyPhotos(vm, link) { page = "" }
                "slip" -> SlipScreen(vm, slipPath) { page = "" }
                else -> when (tab) {
                    0 -> LabourHome(vm, link) { page = it }
                    1 -> LabourHistory(vm, link)
                    2 -> LabourEarnings(vm, link) {
                        slipPath = it
                        page = "slip"
                    }
                    else -> LabourProfile(vm, link) { page = it }
                }
            }
        }
        if (page.isEmpty()) {
            val items = listOf(
                NavItem(Icn.House, L("Home", "होम")),
                NavItem(Icn.History, L("History", "इतिहास")),
                NavItem(Icn.IndianRupee, L("Earnings", "कमाई")),
                NavItem(Icn.User, L("Profile", "प्रोफ़ाइल")),
            )
            BottomNav(items, tab) { tab = it }
        }
    }
}

@Composable
private fun NotLinked(vm: AppViewModel, loading: Boolean, error: Msg?) {
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScreenHeader(L("Welcome", "स्वागत है"))
        if (error != null) Banner(msgText(error), Tone.Kiln, onClick = { vm.loadWork() })
        if (loading) {
            Hint(L("Loading…", "लोड हो रहा है…"))
        } else {
            Card {
                Text(L("You are not on a worker list yet", "आप अभी किसी कामगार सूची में नहीं हैं"), style = AppText.heading, color = Site.colors.ink)
                Text(L("Ask your contractor to add you under Workers with the number ${vm.phone}, then check again.", "अपने ठेकेदार से कहें कि कामगार में ${vm.phone} नंबर से आपको जोड़ें, फिर दोबारा देखें।"), style = AppText.body, color = Site.colors.muted)
                PrimaryButton(L("Check again", "दोबारा देखें"), { vm.loadWork() }, Modifier.fillMaxWidth())
            }
            GhostButton(L("Sign out", "साइन आउट"), { vm.signOut() }, Modifier.fillMaxWidth())
        }
    }
}

private fun millis(iso: String): Long = Instant.parse(iso).toEpochMilli()

private fun summaryPath(link: WorkLink, month: String) = "/v1/me/summary?org_id=${link.orgId}&month=$month"

@SuppressLint("MissingPermission")
@Composable
private fun LabourHome(vm: AppViewModel, link: WorkLink, goTo: (String) -> Unit) {
    val work by vm.work.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val summary = useLoad(vm, summaryPath(link, thisMonth()))
    var pending by rememberSaveable { mutableStateOf("in") }
    var asking by remember { mutableStateOf("") }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            now = System.currentTimeMillis()
        }
    }
    val c = Site.colors
    val site = link.site
    val today = link.history.firstOrNull()
    val checkIn = today?.checkIn
    val checkOut = today?.checkOut
    val cameIn = checkIn?.inside == true
    val left = checkOut != null
    val workedMs = if (checkIn != null && cameIn) ((checkOut?.let { millis(it.at) } ?: now) - millis(checkIn.at)).coerceAtLeast(0L) else 0L
    val seconds = workedMs / 1000
    val timer = "%02d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60)
    val dayRow = summary.data?.list("days")?.firstOrNull { it.text("date") == today?.date }
    val totals = summary.data?.optJSONObject("totals")

    // Location is read once when the button is pressed.
    val locate = {
        vm.setChecking(true)
        val failed = {
            vm.setChecking(false)
            vm.showMessage(Msg.Res(R.string.location_failed))
        }
        LocationServices.getFusedLocationProviderClient(context)
            .getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, CancellationTokenSource().token)
            .addOnSuccessListener { l ->
                if (l != null) {
                    val kind = pending
                    vm.check(kind, l.latitude, l.longitude, l.accuracy.toInt()) { inside ->
                        if (kind == "in" && inside) ShiftService.start(context, link.orgId)
                        if (kind == "out") ShiftService.stop(context)
                    }
                } else {
                    failed()
                }
            }
            .addOnFailureListener { failed() }
        Unit
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        val ok = granted[Manifest.permission.ACCESS_FINE_LOCATION] == true || granted[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (ok) {
            locate()
        } else {
            vm.showMessage(Msg.Res(R.string.location_failed))
        }
    }
    fun press(kind: String) {
        pending = kind
        val allowed = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            .any { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
        if (allowed) {
            locate()
        } else {
            val wanted = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= 33) wanted.add(Manifest.permission.POST_NOTIFICATIONS)
            permission.launch(wanted.toTypedArray())
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenHeader(link.workerName, subtitle = greeting()) {
            IconBtn(Icn.Bell, "My requests", { goTo("requests") })
        }
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("ID: ${link.workerCode} · ${link.orgName}", style = AppText.small, color = c.muted)
            Row(Modifier.fillMaxWidth().clip(CardShape).background(brandBrush()).padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(L("Today's status", "आज की स्थिति"), style = AppText.body, color = Color.White.copy(alpha = 0.85f))
                    Text(if (cameIn && !left) L("Working", "काम जारी") else if (cameIn) L("Finished", "काम पूरा") else L("Not started", "शुरू नहीं"), style = AppText.title, color = Color.White)
                    if (checkIn != null && cameIn) Text(L("Since ", "शुरू: ") + clock(checkIn.at), style = AppText.body, color = Color.White.copy(alpha = 0.9f))
                }
                Ring(workedMs / (9f * 3_600_000f), 112) {
                    Text(timer, style = AppText.bodyStrong, color = Color.White)
                    Text(L("Work time", "काम का समय"), style = AppText.nav, color = Color.White.copy(alpha = 0.85f))
                }
            }
            Card {
                Row {
                    IconBubble(Icn.MapPin, c.accent)
                    RowSpacer(14)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(L("Current site", "आपकी साइट"), style = AppText.small, color = c.muted)
                        if (site == null) {
                            Text(L("Your contractor has not given you a site yet.", "ठेकेदार ने आपको अभी साइट नहीं दी है।"), style = AppText.body, color = c.ink)
                        } else {
                            Text(site.name, style = AppText.heading, color = c.ink)
                            if (site.address.isNotEmpty()) Text(site.address, style = AppText.body, color = c.muted)
                            Text(L("Shift ", "शिफ़्ट ") + site.shiftStart + " – " + site.shiftEnd, style = AppText.small, color = c.muted)
                            val last = checkOut ?: checkIn
                            if (last != null && !last.inside) Text(L("You were ${last.distanceM} m away", "आप ${last.distanceM} मी दूर थे"), style = AppText.small, color = c.ochre)
                            TextAction(L("View on map ›", "नक्शे पर देखें ›"), { openMap(context, site.latitude, site.longitude, site.name) })
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard(Icn.Clock, c.accent, L("Worked today (h)", "आज काम (घंटे)"), hours((seconds / 60).toInt()), Modifier.weight(1f))
                StatCard(Icn.AlarmClock, c.ochre, L("Overtime (h)", "ओवरटाइम (घंटे)"), hours(dayRow?.optInt("ot_minutes") ?: 0), Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard(Icn.IndianRupee, c.green, L("Today's earnings", "आज की कमाई"), rupees(dayRow?.long("earned_paise") ?: 0L), Modifier.weight(1f))
                StatCard(Icn.Wallet, c.accent, L("This month", "इस महीने"), rupees(totals?.long("earned_paise") ?: 0L), Modifier.weight(1f))
            }
            if (site != null) {
                val label = if (!cameIn) L("Start work (check in)", "काम शुरू करें") else if (!left) L("End work (check out)", "काम ख़त्म करें") else L("Done for today", "आज का काम पूरा")
                PrimaryButton(label, { press(if (cameIn) "out" else "in") }, Modifier.fillMaxWidth(), enabled = !(cameIn && left), busy = work.checking, icon = if (cameIn) Icn.Square else Icn.Play)
                Text(
                    L("While you are checked in, your location is sent to your contractor about every 30 minutes. It stops when you check out.", "काम के दौरान आपकी लोकेशन लगभग हर 30 मिनट में ठेकेदार को भेजी जाती है। काम ख़त्म करते ही बंद हो जाती है।"),
                    style = AppText.small, color = c.muted,
                )
            }
            Card {
                Row {
                    Tile(Icn.Briefcase, c.accent, L("My tasks", "मेरे काम"), Modifier.weight(1f)) { goTo("tasks") }
                    Tile(Icn.CalendarOff, c.ochre, L("Leave", "छुट्टी"), Modifier.weight(1f)) { asking = "leave" }
                    Tile(Icn.HandCoins, c.green, L("Advance", "एडवांस"), Modifier.weight(1f)) { asking = "advance" }
                    Tile(Icn.Package, c.accent, L("Material", "सामान"), Modifier.weight(1f)) { asking = "material" }
                }
                Row {
                    Tile(Icn.Wallet, c.ochre, L("Expense", "खर्च"), Modifier.weight(1f)) { asking = "expense" }
                    Tile(Icn.ImagePlus, c.green, L("Work photo", "काम की फ़ोटो"), Modifier.weight(1f)) { goTo("photos") }
                    Tile(Icn.Siren, c.kiln, "SOS", Modifier.weight(1f)) { asking = "sos" }
                    Spacer(Modifier.weight(1f))
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    if (asking == "sos") {
        SosDialog(vm, link) { sent ->
            asking = ""
            if (sent) goTo("requests")
        }
    } else if (asking.isNotEmpty()) {
        AskDialog(vm, link, asking) { sent ->
            asking = ""
            if (sent) goTo("requests")
        }
    }
}

@Composable
private fun AskDialog(vm: AppViewModel, link: WorkLink, kind: String, close: (Boolean) -> Unit) {
    var note by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var from by remember { mutableIntStateOf(1) }
    var length by remember { mutableIntStateOf(1) }
    val money = kind == "advance" || kind == "expense"
    Dialog(
        requestName(kind),
        L("Send", "भेजें"),
        {
            val body = JSONObject().put("org_id", link.orgId).put("kind", kind)
            if (note.isNotBlank()) body.put("note", note.trim())
            if (money) body.put("amount_paise", toPaise(amount))
            if (kind == "leave") {
                val first = istToday().plusDays(from.toLong())
                body.put("from_date", first.toString()).put("to_date", first.plusDays(length - 1L).toString())
            }
            if ((!money || toPaise(amount) > 0) && (kind != "material" || note.isNotBlank())) {
                vm.act("POST", "/v1/me/requests", body) { close(true) }
            }
        },
        { close(false) },
    ) {
        if (kind == "leave") {
            Text(L("From", "कब से"), style = AppText.small, color = Site.colors.muted)
            Chips {
                (0..10).forEach { d -> Choice(dayTitle(istToday().plusDays(d.toLong()).toString()), from == d, { from = d }) }
            }
            Text(L("How many days", "कितने दिन"), style = AppText.small, color = Site.colors.muted)
            Chips { listOf(1, 2, 3, 5, 7, 15).forEach { n -> Choice("$n", length == n, { length = n }) } }
        }
        if (money) Field(L("Amount (₹)", "रकम (₹)"), amount, { amount = it.take(7) }, keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal)
        Field(
            if (kind == "material") L("What is needed", "क्या चाहिए") else L("Reason or note", "कारण या नोट"),
            note,
            { note = it.take(300) },
        )
    }
}

/** SOS tells the truth: calling is the fast way; the app message is only seen when the contractor opens the app. */
@SuppressLint("MissingPermission")
@Composable
private fun SosDialog(vm: AppViewModel, link: WorkLink, close: (Boolean) -> Unit) {
    val context = LocalContext.current
    fun post(lat: Double?, lng: Double?) {
        val body = JSONObject().put("org_id", link.orgId).put("kind", "sos")
        if (lat != null && lng != null) body.put("latitude", lat).put("longitude", lng)
        vm.act("POST", "/v1/me/requests", body) { close(true) }
    }
    Dialog(
        L("SOS emergency", "SOS आपातकाल"),
        L("Send SOS in app", "ऐप में SOS भेजें"),
        {
            val allowed = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
            if (allowed) {
                LocationServices.getFusedLocationProviderClient(context).lastLocation
                    .addOnSuccessListener { l -> post(l?.latitude, l?.longitude) }
                    .addOnFailureListener { post(null, null) }
            } else {
                post(null, null)
            }
        },
        { close(false) },
    ) {
        Text(L("In danger? Call first.", "ख़तरे में हैं? पहले कॉल करें।"), style = AppText.heading, color = Site.colors.kiln)
        PrimaryButton(L("Call 112", "112 पर कॉल करें"), { dial(context, "112") }, Modifier.fillMaxWidth(), icon = Icn.Phone)
        val boss = link.bossPhone
        if (boss != null) GhostButton(L("Call contractor", "ठेकेदार को कॉल करें"), { dial(context, boss) }, Modifier.fillMaxWidth())
        Text(L("The app message does not ring their phone. They see it when they open the app.", "ऐप का संदेश उनका फ़ोन नहीं बजाता। ऐप खोलने पर ही दिखता है।"), style = AppText.small, color = Site.colors.muted)
    }
}

@Composable
private fun LabourHistory(vm: AppViewModel, link: WorkLink) {
    var picked by rememberSaveable { mutableStateOf(istToday().toString()) }
    val date = LocalDate.parse(picked)
    val load = useLoad(vm, summaryPath(link, picked.take(7)))
    val days = load.data?.list("days") ?: emptyList()
    val day = days.firstOrNull { it.text("date") == picked }
    val inAt = day?.text("in_at") ?: ""
    val outAt = day?.text("out_at") ?: ""
    val c = Site.colors

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenHeader(L("Attendance", "हाज़िरी"))
        WeekStrip(date, { picked = it.toString() }, {
            val next = date.plusDays(it)
            if (!next.isAfter(istToday())) picked = next.toString()
        })
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            LoadNote(load)
            Card {
                SectionLabel(dayTitle(picked))
                val green = c.green
                Step(Icn.Check, if (inAt.isEmpty()) c.muted else green, L("Checked in", "आए"), clock(inAt), link.site?.name ?: "")
                Step(Icn.Play, if (inAt.isEmpty()) c.muted else c.accent, L("Working", "काम"), if (inAt.isEmpty()) "--:--" else hours((((if (outAt.isEmpty()) System.currentTimeMillis() else millis(outAt)) - millis(inAt)) / 60000).toInt()), "")
                Step(Icn.Square, if (outAt.isEmpty()) c.muted else green, L("Checked out", "गए"), clock(outAt), if (outAt.isEmpty()) L("Not yet", "अभी नहीं") else "")
                when (day?.text("mark")) {
                    "present" -> Stamp(L("Marked present", "हाज़िर दर्ज"), Tone.Green)
                    "half" -> Stamp(L("Marked half day", "आधा दिन दर्ज"), Tone.Ochre)
                    "absent" -> Stamp(L("Marked absent", "गैरहाज़िर दर्ज"), Tone.Kiln)
                    else -> Stamp(L("Not marked", "दर्ज नहीं"), Tone.Muted)
                }
            }
            DaysCard(days)
        }
    }
}

@Composable
private fun Step(icon: ImageVector, color: Color, title: String, value: String, detail: String) {
    Row {
        Box(Modifier.size(32.dp).clip(CircleShape).background(color.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
        }
        RowSpacer(14)
        Column {
            Text(title, style = AppText.bodyStrong, color = color)
            Text(value, style = AppText.heading, color = Site.colors.ink)
            if (detail.isNotEmpty()) Text(detail, style = AppText.small, color = Site.colors.muted)
        }
    }
}

@Composable
private fun LabourEarnings(vm: AppViewModel, link: WorkLink, openSlip: (String) -> Unit) {
    var month by rememberSaveable { mutableStateOf(thisMonth()) }
    val path = summaryPath(link, month)
    val load = useLoad(vm, path)
    val t = load.data?.optJSONObject("totals")
    val w = load.data?.optJSONObject("worker")
    val c = Site.colors

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenHeader(L("Earnings", "कमाई"))
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            MonthPicker(month) { month = it }
            LoadNote(load)
            if (t != null && w != null) {
                val earned = t.long("earned_paise")
                val overtime = t.long("ot_paise")
                Card {
                    Text(L("Total earnings", "कुल कमाई"), style = AppText.body, color = c.muted)
                    Text(rupees(earned + t.long("bonus_paise")), style = AppText.hero, color = c.ink)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Split(L("Normal", "सामान्य"), rupees(earned - overtime), Modifier.weight(1f))
                        Split(L("Overtime", "ओवरटाइम"), rupees(overtime), Modifier.weight(1f))
                    }
                    InfoRow(L("Working days", "काम के दिन"), (t.optInt("present") + t.optInt("half")).toString())
                    InfoRow(L("Normal hours", "सामान्य घंटे"), hours(t.optInt("normal_minutes")))
                    InfoRow(L("Overtime hours", "ओवरटाइम घंटे"), hours(t.optInt("ot_minutes")))
                    InfoRow(L("Advances", "एडवांस"), rupees(t.long("advance_paise")))
                    InfoRow(L("Deductions", "कटौती"), rupees(t.long("deduction_paise")))
                    InfoRow(L("Paid to you", "आपको मिला"), rupees(t.long("paid_paise")))
                    Rule()
                    InfoRow(L("Still to get (all time)", "कुल बाकी"), rupees(w.long("balance_paise")), c.green, strong = true)
                }
                PrimaryButton(L("View salary slip", "वेतन पर्ची देखें"), { openSlip(path) }, Modifier.fillMaxWidth(), icon = Icn.FileText)
                val entries = load.data?.list("entries")?.filter { it.text("voided_at").isEmpty() } ?: emptyList()
                if (entries.isNotEmpty()) {
                    Card {
                        SectionLabel(L("Money this month", "इस महीने का हिसाब"))
                        entries.forEach { e -> InfoRow(entryName(e.text("kind")) + " · " + dayTitle(e.text("entry_date")), rupees(e.long("amount_paise"))) }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun Split(label: String, value: String, modifier: Modifier) {
    Column(modifier.clip(CardShape).background(Site.colors.soft).padding(12.dp)) {
        Text(label, style = AppText.small, color = Site.colors.muted)
        Text(value, style = AppText.heading, color = Site.colors.ink)
    }
}

@Composable
private fun LabourProfile(vm: AppViewModel, link: WorkLink, goTo: (String) -> Unit) {
    val work by vm.work.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val isHindi = LocalConfiguration.current.locales[0].language == "hi"
    val c = Site.colors
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenHeader(L("Profile", "प्रोफ़ाइल"))
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(link.workerName, 64)
                    RowSpacer(14)
                    Column {
                        Text(link.workerName, style = AppText.title, color = c.ink)
                        Text("${link.workerCode} · ${vm.phone}", style = AppText.small, color = c.muted)
                    }
                }
            }
            Card {
                SectionLabel(L("Contractor", "ठेकेदार"))
                if (work.links.size > 1) {
                    Chips { work.links.forEach { l -> Choice(l.orgName, l.orgId == link.orgId, { vm.selectWork(l.orgId) }) } }
                } else {
                    Text(link.orgName, style = AppText.body, color = c.ink)
                }
                val boss = link.bossPhone
                if (boss != null) GhostButton(L("Call contractor", "ठेकेदार को कॉल करें"), { dial(context, boss) }, Modifier.fillMaxWidth())
            }
            GhostButton(L("My requests", "मेरे अनुरोध"), { goTo("requests") }, Modifier.fillMaxWidth())
            GhostButton(L("My tasks", "मेरे काम"), { goTo("tasks") }, Modifier.fillMaxWidth())
            Card {
                SectionLabel(L("Language", "भाषा"))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Choice("हिन्दी", isHindi, { if (!isHindi) vm.setLanguage("hi") }, Modifier.weight(1f))
                    Choice("English", !isHindi, { if (isHindi) vm.setLanguage("en") }, Modifier.weight(1f))
                }
            }
            GhostButton(L("Sign out", "साइन आउट"), {
                ShiftService.stop(context)
                vm.signOut()
            }, Modifier.fillMaxWidth())
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun MyRequests(vm: AppViewModel, link: WorkLink, back: () -> Unit) {
    val load = useLoad(vm, "/v1/me/requests?org_id=${link.orgId}")
    val items = load.data?.list("requests") ?: emptyList()
    Column(Modifier.fillMaxSize().navigationBarsPadding().verticalScroll(rememberScrollState())) {
        ScreenHeader(L("My requests", "मेरे अनुरोध"), onBack = back) { IconBtn(Icn.RefreshCw, "Refresh", load.retry) }
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            LoadNote(load)
            if (items.isEmpty() && load.data != null) Hint(L("No requests yet.", "अभी कोई अनुरोध नहीं।"))
            items.forEach { r -> RequestCard(r) }
        }
    }
}

@Composable
private fun MyTasks(vm: AppViewModel, link: WorkLink, back: () -> Unit) {
    val load = useLoad(vm, "/v1/me/tasks?org_id=${link.orgId}")
    var editing by remember { mutableStateOf<JSONObject?>(null) }
    val today = load.data?.text("today") ?: ""
    val tasks = load.data?.list("tasks") ?: emptyList()
    Column(Modifier.fillMaxSize().navigationBarsPadding().verticalScroll(rememberScrollState())) {
        ScreenHeader(L("My tasks", "मेरे काम"), onBack = back)
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            LoadNote(load)
            if (tasks.isEmpty() && load.data != null) Hint(L("No tasks given to you yet.", "आपको अभी कोई काम नहीं दिया गया।"))
            tasks.forEach { t -> TaskCard(t, today) { editing = t } }
        }
    }
    val t = editing
    if (t != null) {
        var progress by remember(t.text("id")) { mutableIntStateOf(t.optInt("progress")) }
        Dialog(t.text("title"), L("Save", "सेव करें"), {
            val body = JSONObject().put("org_id", link.orgId).put("progress", progress)
            vm.act("PATCH", "/v1/me/tasks/${t.text("id")}", body) { editing = null }
        }, { editing = null }) {
            Text(L("How much is done?", "कितना काम हुआ?"), style = AppText.body, color = Site.colors.muted)
            ProgressChips(progress) { progress = it }
        }
    }
}
