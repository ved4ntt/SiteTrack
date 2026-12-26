package app.sitetrack.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.view.MotionEvent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import org.json.JSONArray
import org.json.JSONObject
import org.osmdroid.util.GeoPoint

/** Sites and who is on each today. Moving people between sites is one tap. */
@Composable
fun SitesScreen(vm: AppViewModel) {
    val load = useLoad(vm, "${vm.orgPath}/sites")
    val roster = useLoad(vm, "${vm.orgPath}/roster")
    val context = LocalContext.current
    val canWrite = vm.can("projects.write")
    val canMove = vm.can("workers.write")
    val sites = load.data?.list("sites") ?: emptyList()
    val people = roster.data?.list("workers") ?: emptyList()
    var adding by remember { mutableStateOf<JSONObject?>(null) }
    val c = Site.colors

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenHeader(L("Sites", "साइट"), onBack = { vm.back() }) {
            if (canWrite) IconBtn(Icn.Plus, "Add site", { vm.go(Route.NewSite) }, filled = true)
        }
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            LoadNote(load)
            if (sites.isEmpty() && load.data != null) Hint(L("No sites yet. Tap + to add one.", "अभी कोई साइट नहीं। जोड़ने के लिए + दबाएँ।"))
            sites.forEachIndexed { i, s ->
                val here = people.filter { it.text("site_id") == s.text("id") }
                Card(Modifier.appear(i)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBubble(Icn.MapPin, c.accent)
                        RowSpacer()
                        Column(Modifier.weight(1f)) {
                            Text(s.text("name"), style = AppText.heading, color = c.ink)
                            val line = listOf(s.text("client_name"), s.text("address")).filter { it.isNotEmpty() }.joinToString(" · ")
                            if (line.isNotEmpty()) Text(line, style = AppText.small, color = c.muted)
                        }
                        Stamp(here.size.toString() + L(" people", " लोग"), Tone.Accent)
                    }
                    Text(L("Shift ", "शिफ़्ट ") + s.text("shift_start") + " – " + s.text("shift_end") + " · " + s.optInt("radius_m") + " m", style = AppText.small, color = c.muted)
                    if (here.isNotEmpty()) {
                        Chips { here.forEach { w -> Choice(w.text("full_name"), false, { vm.go(Route.Profile(w.text("id"))) }) } }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (canMove) PrimaryButton(L("Add people", "लोग जोड़ें"), { adding = s }, Modifier.weight(1f), icon = Icn.Users)
                        GhostButton(L("Map", "नक्शा"), { openMap(context, s.optDouble("latitude"), s.optDouble("longitude"), s.text("name")) }, Modifier.weight(1f), icon = Icn.Navigation)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    val target = adding
    if (target != null) MoveHere(vm, target, people) { adding = null }
}

/** Tick the people who are working at this site today. */
@Composable
private fun MoveHere(vm: AppViewModel, site: JSONObject, people: List<JSONObject>, close: () -> Unit) {
    val siteId = site.text("id")
    var picked by remember { mutableStateOf(setOf<String>()) }
    val others = people.filter { it.text("site_id") != siteId }
    val c = Site.colors
    val moved = L("Moved to ", "भेज दिया: ") + site.text("name")
    Sheet(close) {
        Text(L("Who is working at ", "कौन काम करेगा: ") + site.text("name") + "?", style = AppText.title, color = c.ink)
        if (others.isEmpty()) Text(L("Everyone is already here.", "सब पहले से यहीं हैं।"), style = AppText.body, color = c.muted)
        if (others.size > 1) TextAction(L("Select all", "सब चुनें"), { picked = others.map { it.text("id") }.toSet() })
        others.forEach { w ->
            val id = w.text("id")
            val on = id in picked
            Row(Modifier.fillMaxWidth().pressable { picked = if (on) picked - id else picked + id }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(w.text("full_name"), 40)
                RowSpacer()
                Column(Modifier.weight(1f)) {
                    Text(w.text("full_name"), style = AppText.bodyStrong, color = c.ink)
                    Text(w.text("site_name").ifEmpty { L("No site", "कोई साइट नहीं") }, style = AppText.small, color = c.muted)
                }
                Stamp(if (on) "✓" else "+", if (on) Tone.Green else Tone.Muted, filled = on)
            }
        }
        PrimaryButton(L("Move ", "भेजें ") + picked.size + L(" here", " लोग"), {
            val body = JSONObject().put("worker_ids", JSONArray().apply { picked.forEach { put(it) } }).put("site_id", siteId)
            vm.act("PUT", "${vm.orgPath}/assign", body, moved) { close() }
        }, Modifier.fillMaxWidth(), enabled = picked.isNotEmpty())
    }
}

/** Choose the site for one or more workers, for today onwards. */
@Composable
fun SitePicker(vm: AppViewModel, workerIds: List<String>, current: String, close: () -> Unit) {
    val state by vm.sites.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.loadSites() }
    val saved = L("Site changed", "साइट बदल दी")
    fun pick(siteId: String?) {
        val body = JSONObject().put("worker_ids", JSONArray().apply { workerIds.forEach { put(it) } }).put("site_id", siteId ?: JSONObject.NULL)
        vm.act("PUT", "${vm.orgPath}/assign", body, saved) { close() }
    }
    Sheet(close) {
        Text(L("Today's site", "आज की साइट"), style = AppText.title, color = Site.colors.ink)
        state.sites.forEach { site ->
            val on = site.id == current
            if (on) PrimaryButton(site.name, close, Modifier.fillMaxWidth(), icon = Icn.Check) else GhostButton(site.name, { pick(site.id) }, Modifier.fillMaxWidth(), icon = Icn.MapPin)
        }
        if (state.sites.isEmpty()) Text(L("Add a site first.", "पहले साइट जोड़ें।"), style = AppText.body, color = Site.colors.muted)
        TextAction(L("No site", "कोई साइट नहीं"), { pick(null) }, tone = Tone.Muted)
    }
}

/** Name the site, then drag the map until the pin sits on it. */
@SuppressLint("MissingPermission", "ClickableViewAccessibility")
@Composable
fun NewSiteScreen(vm: AppViewModel) {
    val context = LocalContext.current
    val busy by vm.busy.collectAsStateWithLifecycle()
    var name by rememberSaveable { mutableStateOf("") }
    var client by rememberSaveable { mutableStateOf("") }
    var address by rememberSaveable { mutableStateOf("") }
    var radius by rememberSaveable { mutableIntStateOf(150) }
    var start by rememberSaveable { mutableStateOf("09:00") }
    var end by rememberSaveable { mutableStateOf("18:00") }
    var lat by rememberSaveable { mutableDoubleStateOf(28.6139) }
    var lng by rememberSaveable { mutableDoubleStateOf(77.2090) }
    var placed by rememberSaveable { mutableStateOf(false) }
    var problem by remember { mutableStateOf("") }
    val c = Site.colors
    val map = remember { newMap(context) }

    val noName = L("Type the site name.", "साइट का नाम लिखें।")
    val noPlace = L("Drag the map to the site, or use your location.", "नक्शे को साइट पर खिसकाएँ, या अपनी लोकेशन लें।")
    val noLocation = L("Could not get your location.", "लोकेशन नहीं मिली।")

    fun redraw() {
        val centre = map.mapCenter
        lat = centre.latitude
        lng = centre.longitude
        map.overlays.clear()
        map.overlays.add(circleOverlay(map, GeoPoint(lat, lng), radius))
        map.invalidate()
    }

    val locate = {
        LocationServices.getFusedLocationProviderClient(context)
            .getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, CancellationTokenSource().token)
            .addOnSuccessListener { l ->
                if (l != null) {
                    map.controller.setZoom(17.5)
                    map.controller.setCenter(GeoPoint(l.latitude, l.longitude))
                    placed = true
                    redraw()
                } else {
                    problem = noLocation
                }
            }
            .addOnFailureListener { problem = noLocation }
        Unit
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted.values.any { it }) {
            locate()
        } else {
            problem = noLocation
        }
    }

    LaunchedEffect(Unit) {
        map.controller.setCenter(GeoPoint(lat, lng))
        map.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_UP) {
                placed = true
                map.post { redraw() }
            }
            false
        }
    }
    LaunchedEffect(radius) { redraw() }

    Column(Modifier.fillMaxSize().imePadding()) {
        ScreenHeader(L("Add new site", "नई साइट जोड़ें"), onBack = { vm.back() })
        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(250.dp).clip(CardShape)) {
            AndroidView(factory = { map }, modifier = Modifier.fillMaxSize())
            Icon(Icn.MapPin, contentDescription = null, tint = c.kiln, modifier = Modifier.align(Alignment.Center).padding(bottom = 34.dp).size(38.dp))
            Text("© OpenStreetMap", style = AppText.nav, color = c.ink, modifier = Modifier.align(Alignment.BottomStart).background(Color.White.copy(alpha = 0.8f)).padding(horizontal = 6.dp))
            Box(Modifier.align(Alignment.BottomEnd).padding(10.dp)) {
                GhostButton(L("Use my location", "मेरी लोकेशन लें"), {
                    problem = ""
                    val allowed = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                    if (allowed) locate() else permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                })
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (problem.isNotEmpty()) Text(problem, style = AppText.body, color = c.kiln)
            Field(L("Site name", "साइट का नाम"), name, { name = it.take(80) })
            Field(L("Client name", "ग्राहक का नाम"), client, { client = it.take(80) })
            Field(L("Site address", "साइट का पता"), address, { address = it.take(200) }, capitalization = KeyboardCapitalization.Sentences)
            Text(L("Radius", "त्रिज्या"), style = AppText.small, color = c.muted)
            Chips { listOf(50, 100, 150, 250, 500).forEach { r -> Choice("$r m", radius == r, { radius = r }) } }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Field(L("Shift starts", "शिफ़्ट शुरू"), start, { start = it.take(5) }, Modifier.weight(1f), keyboardType = KeyboardType.Ascii, placeholder = "09:00")
                Field(L("Shift ends", "शिफ़्ट ख़त्म"), end, { end = it.take(5) }, Modifier.weight(1f), keyboardType = KeyboardType.Ascii, placeholder = "18:00")
            }
            PrimaryButton(L("Save site", "साइट सेव करें"), {
                problem = if (name.isBlank()) noName else if (!placed) noPlace else ""
                if (problem.isEmpty()) {
                    val body = JSONObject().put("name", name.trim()).put("latitude", lat).put("longitude", lng).put("radius_m", radius)
                        .put("shift_start", start.trim()).put("shift_end", end.trim())
                    if (client.isNotBlank()) body.put("client_name", client.trim())
                    if (address.isNotBlank()) body.put("address", address.trim())
                    vm.act("POST", "${vm.orgPath}/sites", body) { vm.loadSites(); vm.back() }
                }
            }, Modifier.fillMaxWidth(), busy = busy)
        }
    }
}
