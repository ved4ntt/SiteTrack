package app.sitetrack.ui

import android.location.Location
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import org.json.JSONObject
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.overlay.Marker

/** Where checked-in workers were last seen, with their sites drawn as circles. */
@Composable
fun LiveScreen(vm: AppViewModel) {
    val load = useLoad(vm, "${vm.orgPath}/live")
    val context = LocalContext.current
    var selected by remember { mutableStateOf("") }
    val workers = load.data?.list("workers") ?: emptyList()
    val sites = load.data?.list("sites") ?: emptyList()
    val pick = workers.firstOrNull { it.text("id") == selected } ?: workers.firstOrNull()
    val map = remember { newMap(context) }
    val c = Site.colors

    LaunchedEffect(load.data) {
        map.overlays.clear()
        sites.forEach { s -> map.overlays.add(circleOverlay(map, GeoPoint(s.optDouble("latitude"), s.optDouble("longitude")), s.optInt("radius_m"))) }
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
    }
    LaunchedEffect(pick?.text("id"), sites.size) {
        val at = pick ?: sites.firstOrNull()
        if (at != null) map.controller.setCenter(GeoPoint(at.optDouble("latitude"), at.optDouble("longitude")))
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(L("Live location", "लाइव लोकेशन"), onBack = { vm.back() }) {
            IconBtn(Icn.RefreshCw, "Refresh", load.retry)
        }
        Box(Modifier.fillMaxWidth().weight(1f)) {
            AndroidView(factory = { map }, modifier = Modifier.fillMaxSize())
            Text("© OpenStreetMap", style = AppText.nav, color = c.ink, modifier = Modifier.align(Alignment.TopStart).background(Color.White.copy(alpha = 0.8f)).padding(horizontal = 6.dp))
        }
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LoadNote(load)
            if (load.data != null && workers.isEmpty()) {
                Card { Text(L("No one is checked in right now. Workers appear here between Check in and Check out.", "अभी कोई काम पर नहीं है। कामगार हाज़िरी से छुट्टी तक यहाँ दिखते हैं।"), style = AppText.body, color = c.muted) }
            }
            if (workers.size > 1) {
                Chips { workers.forEach { w -> Choice(w.text("full_name"), w.text("id") == pick?.text("id"), { selected = w.text("id") }) } }
            }
            if (pick != null) LiveCard(pick, sites.firstOrNull { it.text("name") == pick.text("site_name") })
        }
    }
}

@Composable
private fun LiveCard(w: JSONObject, site: JSONObject?) {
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
                Text(L("Working since ", "काम पर: ") + clock(w.text("since")), style = AppText.small, color = c.muted)
                Text(w.text("site_name"), style = AppText.small, color = c.green)
            }
            Stamp(if (inside) L("Inside site", "साइट में") else L("Away", "साइट से दूर"), if (inside) Tone.Green else Tone.Ochre)
        }
        Rule()
        Row {
            Fact(L("Accuracy", "सटीकता"), w.optInt("accuracy_m").toString() + " m", Modifier.weight(1f))
            Fact(L("Battery", "बैटरी"), if (w.isNull("battery")) "—" else w.optInt("battery").toString() + "%", Modifier.weight(1f))
            Fact(L("Last update", "आख़िरी अपडेट"), clock(w.text("seen_at")), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GhostButton(L("Navigate", "रास्ता देखें"), { openMap(context, w.optDouble("latitude"), w.optDouble("longitude"), w.text("full_name")) }, Modifier.weight(1f))
            if (w.text("phone").isNotEmpty()) GhostButton(L("Call", "कॉल करें"), { dial(context, w.text("phone")) }, Modifier.weight(1f))
        }
    }
}

@Composable
private fun Fact(label: String, value: String, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = AppText.small, color = Site.colors.muted)
        Text(value, style = AppText.bodyStrong, color = Site.colors.ink)
    }
}
