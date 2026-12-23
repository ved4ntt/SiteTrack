package app.sitetrack.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.sitetrack.R
import app.sitetrack.data.Check
import app.sitetrack.data.WorkDay
import app.sitetrack.data.WorkLink
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** The labourer's home: today's check in and check out, the site, and recent days. */
@SuppressLint("MissingPermission")
@Composable
fun LabourScreen(vm: AppViewModel) {
    val session by vm.session.collectAsStateWithLifecycle()
    val work by vm.work.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var pending by rememberSaveable { mutableStateOf("in") }
    val isHindi = LocalConfiguration.current.locales[0].language == "hi"
    LaunchedEffect(Unit) { vm.loadWork() }

    // Location is read once, only when the button is pressed.
    val locate = {
        vm.setChecking(true)
        val failed = {
            vm.setChecking(false)
            vm.showMessage(Msg.Res(R.string.location_failed))
        }
        LocationServices.getFusedLocationProviderClient(context)
            .getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, CancellationTokenSource().token)
            .addOnSuccessListener { l ->
                if (l != null) vm.check(pending, l.latitude, l.longitude, l.accuracy.toInt()) else failed()
            }
            .addOnFailureListener { failed() }
        Unit
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted.values.any { it }) locate() else vm.showMessage(Msg.Res(R.string.location_failed))
    }
    fun press(kind: String) {
        pending = kind
        val allowed = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            .any { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
        if (allowed) locate()
        else permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }

    val link = work.links.firstOrNull { it.orgId == work.orgId }

    Column(Modifier.fillMaxSize().navigationBarsPadding().verticalScroll(rememberScrollState())) {
        ScreenHeader(
            title = stringResource(R.string.hello_name, session.userName),
            subtitle = stringResource(R.string.labour_subtitle),
        ) {
            TextAction(stringResource(R.string.refresh), { vm.loadWork() })
        }
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            work.error?.let { Banner(msgText(it), Tone.Kiln, onClick = { vm.loadWork() }) }
            when {
                link == null && work.loading -> Hint(stringResource(R.string.loading))
                link == null && work.error == null -> Column(
                    Modifier.fillMaxWidth().cardSurface().padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(stringResource(R.string.not_linked_title), style = AppText.heading, color = Site.colors.ink)
                    Text(stringResource(R.string.not_linked_body, vm.phone), style = AppText.body, color = Site.colors.muted)
                    PrimaryButton(stringResource(R.string.check_again), { vm.loadWork() }, Modifier.fillMaxWidth())
                }
                link != null -> {
                    if (work.links.size > 1) {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            work.links.forEach { l -> Choice(l.orgName, l.orgId == link.orgId, { vm.selectWork(l.orgId) }) }
                        }
                    }
                    Today(link, work.checking, ::press)
                    History(link.history)
                }
            }
            SectionLabel(stringResource(R.string.language_title))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Choice(stringResource(R.string.lang_hindi), isHindi, { if (!isHindi) vm.setLanguage("hi") }, Modifier.weight(1f))
                Choice(stringResource(R.string.lang_english), !isHindi, { if (isHindi) vm.setLanguage("en") }, Modifier.weight(1f))
            }
            GhostButton(stringResource(R.string.sign_out), { vm.signOut() }, Modifier.fillMaxWidth())
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun Today(link: WorkLink, checking: Boolean, press: (String) -> Unit) {
    val today = link.history.firstOrNull()
    val cameIn = today?.checkIn?.inside == true
    val left = today?.checkOut != null

    Text("${link.orgName} · ${link.workerCode}", style = AppText.small, color = Site.colors.muted)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        TimeCard(stringResource(R.string.check_in), today?.checkIn, Modifier.weight(1f))
        TimeCard(stringResource(R.string.check_out), today?.checkOut, Modifier.weight(1f))
    }
    val site = link.site
    Column(
        Modifier.fillMaxWidth().cardSurface().padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (site == null) {
            Text(stringResource(R.string.no_site_yet), style = AppText.body, color = Site.colors.muted)
        } else {
            val last = today?.checkOut ?: today?.checkIn
            val color = when (last?.inside) {
                true -> Site.colors.green
                false -> Site.colors.ochre
                else -> Site.colors.accent
            }
            Text(site.name, style = AppText.heading, color = Site.colors.ink)
            Rings(color)
            Text(
                if (last == null) stringResource(R.string.ring_hint, site.radiusM) else stringResource(R.string.distance_from, last.distanceM),
                style = AppText.body,
                color = Site.colors.muted,
            )
            val label = when {
                !cameIn -> R.string.check_in
                !left -> R.string.check_out
                else -> R.string.done_today
            }
            PrimaryButton(
                stringResource(label),
                { press(if (cameIn) "out" else "in") },
                Modifier.fillMaxWidth(),
                enabled = !(cameIn && left),
                busy = checking,
            )
            Text(stringResource(R.string.privacy_note), style = AppText.small, color = Site.colors.muted)
        }
    }
}

/** The allowed area drawn as rings around the person. The colour says inside or outside. */
@Composable
private fun Rings(color: Color) {
    Box(Modifier.size(180.dp).clip(CircleShape).background(color.copy(alpha = 0.08f)).border(1.dp, color.copy(alpha = 0.5f), CircleShape), contentAlignment = Alignment.Center) {
        Box(Modifier.size(112.dp).clip(CircleShape).background(color.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
            Box(Modifier.size(52.dp).clip(CircleShape).background(Site.colors.card), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Person, contentDescription = null, tint = color)
            }
        }
    }
}

@Composable
private fun TimeCard(label: String, check: Check?, modifier: Modifier) {
    val locale = LocalConfiguration.current.locales[0]
    Column(modifier.cardSurface().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = AppText.small, color = Site.colors.muted)
        Text(check?.let { istTime(it.at, locale) } ?: "--:--", style = AppText.figure, color = Site.colors.ink)
        if (check != null) {
            Stamp(stringResource(if (check.inside) R.string.on_site else R.string.outside_site), if (check.inside) Tone.Green else Tone.Ochre, filled = true)
        }
    }
}

@Composable
private fun History(days: List<WorkDay>) {
    val locale = LocalConfiguration.current.locales[0]
    val recorded = days.filter { it.mark != null || it.checkIn != null }
    SectionLabel(stringResource(R.string.history_title))
    Column(Modifier.fillMaxWidth().cardSurface().padding(horizontal = 16.dp)) {
        if (recorded.isEmpty()) {
            Text(stringResource(R.string.no_history), style = AppText.body, color = Site.colors.muted, modifier = Modifier.padding(vertical = 16.dp))
        }
        recorded.forEachIndexed { i, day ->
            if (i > 0) Rule()
            Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(LocalDate.parse(day.date).format(DateTimeFormatter.ofPattern("EEE, d MMM", locale)), style = AppText.bodyStrong, color = Site.colors.ink)
                    val times = listOfNotNull(day.checkIn?.let { istTime(it.at, locale) }, day.checkOut?.let { istTime(it.at, locale) }).joinToString(" – ")
                    if (times.isNotEmpty()) Text(times, style = AppText.small, color = Site.colors.muted)
                }
                when (day.mark) {
                    "present" -> Stamp(stringResource(R.string.status_present), Tone.Green)
                    "half" -> Stamp(stringResource(R.string.status_half), Tone.Ochre)
                    "absent" -> Stamp(stringResource(R.string.status_absent), Tone.Kiln)
                    else -> Stamp("—", Tone.Muted)
                }
            }
        }
    }
}
