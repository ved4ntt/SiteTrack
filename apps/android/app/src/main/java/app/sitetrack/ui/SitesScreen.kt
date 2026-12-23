package app.sitetrack.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.sitetrack.R
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import java.util.Locale

@Composable
fun SitesScreen(vm: AppViewModel) {
    val st by vm.sites.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.loadSites() }
    val canWrite = vm.can("projects.write")

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenHeader(stringResource(R.string.sites_title)) {
            if (canWrite) TextAction(stringResource(R.string.new_project), { vm.go(Route.ProjectForm) }, tone = Tone.Kiln)
        }
        st.error?.let { Banner(msgText(it), Tone.Kiln, onClick = { vm.loadSites() }) }
        if (st.projects.isEmpty()) {
            Hint(stringResource(if (st.loading) R.string.loading else R.string.no_projects))
        }
        st.projects.forEach { p ->
            Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().cardSurface().padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(p.name, style = AppText.heading, color = Site.colors.ink)
                        if (p.client != null) Text(p.client, style = AppText.small, color = Site.colors.muted)
                    }
                    if (p.status != "active") Stamp(p.status.replace('_', ' '), Tone.Muted)
                }
                Spacer(Modifier.height(8.dp))
                val own = st.sites.filter { it.projectId == p.id }
                if (own.isEmpty()) Text(stringResource(R.string.no_sites_in_project), style = AppText.small, color = Site.colors.muted)
                own.forEach { s ->
                    Rule()
                    Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(s.name, style = AppText.bodyStrong, color = Site.colors.ink)
                            Text(
                                String.format(Locale.US, "%.5f, %.5f · %d m", s.latitude, s.longitude, s.radiusM),
                                style = AppText.small,
                                color = Site.colors.muted,
                            )
                        }
                        Text(stringResource(R.string.workers_count, s.workerCount), style = AppText.small, color = Site.colors.muted)
                    }
                }
                if (canWrite) {
                    Row { TextAction(stringResource(R.string.new_site), { vm.go(Route.SiteForm) }) }
                }
            }
        }
    }
}

@Composable
fun ProjectFormScreen(vm: AppViewModel) {
    val busy by vm.busy.collectAsStateWithLifecycle()
    var name by rememberSaveable { mutableStateOf("") }
    var client by rememberSaveable { mutableStateOf("") }
    var address by rememberSaveable { mutableStateOf("") }
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState())) {
        ScreenHeader(stringResource(R.string.new_project), backText = stringResource(R.string.back), onBack = { vm.back() })
        Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Field(stringResource(R.string.project_name), name, { name = it })
            Field(stringResource(R.string.client_optional), client, { client = it })
            Field(stringResource(R.string.address_optional), address, { address = it })
            PrimaryButton(stringResource(R.string.save), { vm.saveProject(name, client, address) }, Modifier.fillMaxWidth(), busy = busy)
        }
    }
}

private enum class LocState { Idle, Locating, Failed }

@SuppressLint("MissingPermission")
@Composable
fun SiteFormScreen(vm: AppViewModel) {
    val busy by vm.busy.collectAsStateWithLifecycle()
    val st by vm.sites.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var projectId by rememberSaveable { mutableStateOf<String?>(null) }
    var name by rememberSaveable { mutableStateOf("") }
    var address by rememberSaveable { mutableStateOf("") }
    var radius by rememberSaveable { mutableIntStateOf(150) }
    var lat by rememberSaveable { mutableStateOf<Double?>(null) }
    var lng by rememberSaveable { mutableStateOf<Double?>(null) }
    var accuracy by rememberSaveable { mutableIntStateOf(0) }
    var loc by rememberSaveable { mutableStateOf(LocState.Idle) }

    val chosenProject = projectId ?: st.projects.firstOrNull()?.id

    val fetchLocation = {
        loc = LocState.Locating
        LocationServices.getFusedLocationProviderClient(context)
            .getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, CancellationTokenSource().token)
            .addOnSuccessListener { l ->
                if (l != null) {
                    lat = l.latitude
                    lng = l.longitude
                    accuracy = l.accuracy.toInt()
                    loc = LocState.Idle
                } else {
                    loc = LocState.Failed
                }
            }
            .addOnFailureListener { loc = LocState.Failed }
        Unit
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted.values.any { it }) {
            fetchLocation()
        } else {
            loc = LocState.Failed
        }
    }
    val askLocation = {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (fine || coarse) fetchLocation()
        else permissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }

    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState())) {
        ScreenHeader(stringResource(R.string.new_site), backText = stringResource(R.string.back), onBack = { vm.back() })
        Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (st.projects.isEmpty()) {
                Banner(stringResource(R.string.make_project_first), Tone.Ochre)
            } else {
                SectionLabel(stringResource(R.string.project_label))
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    st.projects.forEach { p -> Choice(p.name, chosenProject == p.id, { projectId = p.id }) }
                }
            }
            Field(stringResource(R.string.site_name), name, { name = it })
            Field(stringResource(R.string.address_optional), address, { address = it })

            Text(stringResource(R.string.location_hint), style = AppText.body, color = Site.colors.muted)
            GhostButton(stringResource(R.string.use_location), { askLocation() }, Modifier.fillMaxWidth(), enabled = loc != LocState.Locating)
            when {
                loc == LocState.Locating -> Text(stringResource(R.string.locating), style = AppText.small, color = Site.colors.ochre)
                loc == LocState.Failed -> Text(stringResource(R.string.location_failed), style = AppText.small, color = Site.colors.kiln)
                lat != null && lng != null -> Column {
                    Text(String.format(Locale.US, "%.5f, %.5f", lat, lng), style = AppText.bodyStrong, color = Site.colors.ink)
                    Text(stringResource(R.string.location_set, accuracy), style = AppText.small, color = Site.colors.green)
                }
            }

            SectionLabel(stringResource(R.string.radius_label))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(100, 150, 200, 300).forEach { r -> Choice("$r m", radius == r, { radius = r }) }
            }
            PrimaryButton(
                stringResource(R.string.save),
                { vm.saveSite(chosenProject, name, address, lat, lng, radius) },
                Modifier.fillMaxWidth(),
                enabled = st.projects.isNotEmpty(),
                busy = busy,
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}
