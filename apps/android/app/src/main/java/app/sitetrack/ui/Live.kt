package app.sitetrack.ui

import android.location.Location
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.sitetrack.data.ApiException
import kotlinx.coroutines.delay
import org.json.JSONObject
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline

/** Where today's workers are on the map, with their sites, their route and who has not turned up. */
@Composable
fun LiveScreen(vm: AppViewModel) {
    val load = useLoad(vm, "${vm.orgPath}/live")
    val context = LocalContext.current
    var selected by remember { mutableStateOf("") }
    var trail by remember { mutableStateOf<List<GeoPoint>>(emptyList()) }
    var fitted by remember { mutableStateOf(false) }
    val workers = load.data?.list("workers") ?: emptyList()
    val sites = load.data?.list("sites") ?: emptyList()
    val missing = load.data?.list("missing") ?: emptyList()
    val pick = workers.firstOrNull { it.text("id") == selected }
    val map = remember { newMap(context) }
    val c = Site.colors

    // Keep it fresh while the screen is open.
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            load.retry()
        }
    }
    LaunchedEffect(selected, load.data) {
        trail = if (selected.isEmpty()) emptyList() else try {
            vm.get("${vm.orgPath}/live/$selected/trail").list("points").map { GeoPoint(it.optDouble("latitude"), it.optDouble("longitude")) }
        } catch (_: ApiException) {
            emptyList()
        }
    }
    LaunchedEffect(load.data, trail) {
        map.overlays.clear()
        sites.forEach { s -> map.overlays.add(circleOverlay(map, GeoPoint(s.optDouble("latitude"), s.optDouble("longitude")), s.optInt("radius_m"))) }
        if (trail.size > 1) {
            val line = Polyline(map)
            line.setPoints(trail)
            line.outlinePaint.color = 0xFF4A4DF0.toInt()
            line.outlinePaint.strokeWidth = 9f
            map.overlays.add(line)
        }
        workers.forEach { w ->
            val marker = Marker(map)
            marker.setPosition(GeoPoint(w.optDouble("latitude"), w.optDouble("longitude")))
            marker.setIcon(initialsMarker(context, initialsOf(w.text("full_name"))))
            marker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            marker.setOnMarkerClickListener { _, _ ->
                selected = w.text("id")
                true
            }
            map.overlays.add(marker)
        }
        map.invalidate()
        // Zoom once so that everyone and every site is in view.
        val points = workers.map { GeoPoint(it.optDouble("latitude"), it.optDouble("longitude")) } + sites.map { GeoPoint(it.optDouble("latitude"), it.optDouble("longitude")) }
        if (!fitted && points.isNotEmpty()) {
            map.post {
                // Very close points would zoom absurdly far in, so those are simply centred.
                val spread = maxOf(points.maxOf { it.latitude } - points.minOf { it.latitude }, points.maxOf { it.longitude } - points.minOf { it.longitude })
                if (spread < 0.003 || map.width < 300) {
                    map.controller.setZoom(16.5)
                    map.controller.setCenter(points[0])
                } else {
                    map.zoomToBoundingBox(BoundingBox.fromGeoPoints(points), false, 90)
                }
                fitted = map.width >= 300
            }
        }
    }
    LaunchedEffect(selected) {
        val w = workers.firstOrNull { it.text("id") == selected }
        if (w != null) {
            map.controller.setZoom(17.0)
            map.controller.setCenter(GeoPoint(w.optDouble("latitude"), w.optDouble("longitude")))
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(L("Live map", "लाइव नक्शा"), onBack = { vm.back() }) {
            IconBtn(Icn.RefreshCw, "Refresh", load.retry)
        }
        Box(Modifier.fillMaxWidth().weight(1f)) {
            AndroidView(factory = { map }, modifier = Modifier.fillMaxSize())
            Text("© OpenStreetMap", style = AppText.nav, color = Color(0xFF13142B), modifier = Modifier.align(Alignment.TopStart).background(Color.White.copy(alpha = 0.8f)).padding(horizontal = 6.dp))
            Row(Modifier.align(Alignment.TopEnd).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Stamp(L("Working ", "काम पर ") + workers.count { it.text("state") == "working" }, Tone.Green, filled = true)
                Stamp(L("Not in ", "नहीं आए ") + missing.size, Tone.Kiln, filled = true)
            }
        }
        Column(Modifier.fillMaxWidth().heightIn(max = 330.dp).animateContentSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LoadNote(load)
            if (pick != null) LiveCard(pick, sites.firstOrNull { it.text("name") == pick.text("site_name") }, trail.size) { selected = "" }
            workers.filter { it.text("id") != selected }.forEach { w ->
                PersonRow(w.text("full_name"), stateLine(w), if (w.text("state") == "working") Tone.Green else if (w.text("state") == "left") Tone.Muted else Tone.Ochre) { selected = w.text("id") }
            }
            if (missing.isNotEmpty()) SectionLabel(L("Not checked in yet", "अभी नहीं आए"))
            missing.forEach { w ->
                PersonRow(w.text("full_name"), w.text("site_name").ifEmpty { L("No site", "कोई साइट नहीं") }, Tone.Kiln) {
                    if (w.text("phone").isNotEmpty()) dial(context, w.text("phone"))
                }
            }
            if (load.data != null && workers.isEmpty()) {
                Text(L("Workers appear on the map after they check in on their phone. Tap a name above to call.", "कामगार अपने फ़ोन से हाज़िरी लगाने के बाद नक्शे पर दिखते हैं। कॉल करने के लिए नाम दबाएँ।"), style = AppText.small, color = c.muted)
            }
        }
    }
}

@Composable
private fun stateLine(w: JSONObject): String = when (w.text("state")) {
    "working" -> L("Working since ", "काम पर: ") + clock(w.text("since"))
    "left" -> L("Left at ", "गए: ") + clock(w.text("left_at"))
    else -> L("Tried to check in away from site", "साइट से दूर हाज़िरी की कोशिश")
}

@Composable
private fun PersonRow(name: String, detail: String, tone: Tone, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().pressable(onClick = onClick).cardSurface().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Avatar(name, 38)
        RowSpacer(10)
        Column(Modifier.weight(1f)) {
            Text(name, style = AppText.bodyStrong, color = Site.colors.ink)
            Text(detail, style = AppText.small, color = Site.colors.muted)
        }
        Box(Modifier.size(10.dp).clip(RoundedCornerShape(50)).background(toneColor(tone)))
    }
}

@Composable
private fun LiveCard(w: JSONObject, site: JSONObject?, points: Int, close: () -> Unit) {
    val context = LocalContext.current
    val c = Site.colors
    val inside = site?.let {
        val out = FloatArray(1)
        Location.distanceBetween(w.optDouble("latitude"), w.optDouble("longitude"), it.optDouble("latitude"), it.optDouble("longitude"), out)
        out[0] <= it.optInt("radius_m") + 50
    } ?: true
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(w.text("full_name"), 52)
            RowSpacer()
            Column(Modifier.weight(1f)) {
                Text(w.text("full_name"), style = AppText.heading, color = c.ink)
                Text(stateLine(w), style = AppText.small, color = c.muted)
                Text(w.text("site_name"), style = AppText.small, color = c.green)
            }
            IconBtn(Icn.X, "Close", close)
        }
        Stamp(if (inside) L("Inside site", "साइट में") else L("Away from site", "साइट से दूर"), if (inside) Tone.Green else Tone.Ochre)
        Rule()
        Row {
            Fact(L("Accuracy", "सटीकता"), w.optInt("accuracy_m").toString() + " m", Modifier.weight(1f))
            Fact(L("Battery", "बैटरी"), if (w.isNull("battery")) "—" else w.optInt("battery").toString() + "%", Modifier.weight(1f))
            Fact(L("Last seen", "आख़िरी बार"), clock(w.text("seen_at")), Modifier.weight(1f))
            Fact(L("Route points", "रास्ता"), points.toString(), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GhostButton(L("Navigate", "रास्ता देखें"), { openMap(context, w.optDouble("latitude"), w.optDouble("longitude"), w.text("full_name")) }, Modifier.weight(1f), icon = Icn.Navigation)
            if (w.text("phone").isNotEmpty()) GhostButton(L("Call", "कॉल करें"), { dial(context, w.text("phone")) }, Modifier.weight(1f), icon = Icn.Phone)
        }
    }
}

@Composable
private fun Fact(label: String, value: String, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = AppText.nav, color = Site.colors.muted)
        Text(value, style = AppText.bodyStrong, color = Site.colors.ink)
    }
}
