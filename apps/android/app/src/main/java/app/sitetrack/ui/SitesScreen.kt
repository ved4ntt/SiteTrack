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
import org.json.JSONObject
import org.osmdroid.util.GeoPoint

@Composable
fun SitesScreen(vm: AppViewModel) {
    val load = useLoad(vm, "${vm.orgPath}/sites")
    val context = LocalContext.current
    val canWrite = vm.can("projects.write")
    val sites = load.data?.list("sites") ?: emptyList()
    val c = Site.colors

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenHeader(L("Sites", "साइट")) {
            if (canWrite) IconBtn(Icn.Plus, "Add site", { vm.go(Route.NewSite) }, filled = true)
        }
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            LoadNote(load)
            if (sites.isEmpty() && load.data != null) Hint(L("No sites yet. Tap + to add one.", "अभी कोई साइट नहीं। जोड़ने के लिए + दबाएँ।"))
            sites.forEach { s ->
                Card {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBubble(Icn.MapPin, c.accent)
                        RowSpacer()
                        Column(Modifier.weight(1f)) {
                            Text(s.text("name"), style = AppText.heading, color = c.ink)
                            val line = listOf(s.text("client_name"), s.text("address")).filter { it.isNotEmpty() }.joinToString(" · ")
                            if (line.isNotEmpty()) Text(line, style = AppText.small, color = c.muted)
                        }
                    }
                    InfoRow(L("Workers", "कामगार"), s.optInt("worker_count").toString())
                    InfoRow(L("Shift", "शिफ़्ट"), s.text("shift_start") + " – " + s.text("shift_end"))
                    InfoRow(L("Area radius", "इलाके की त्रिज्या"), s.optInt("radius_m").toString() + " m")
                    TextAction(L("View on map ›", "नक्शे पर देखें ›"), { openMap(context, s.optDouble("latitude"), s.optDouble("longitude"), s.text("name")) })
                }
            }
            Spacer(Modifier.height(16.dp))
        }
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
