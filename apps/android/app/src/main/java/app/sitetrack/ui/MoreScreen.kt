package app.sitetrack.ui

import android.content.Intent
import androidx.compose.foundation.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.sitetrack.BuildConfig
import app.sitetrack.R
import org.json.JSONObject

@Composable
fun MoreScreen(vm: AppViewModel) {
    val session by vm.session.collectAsStateWithLifecycle()
    val access = session.access ?: return
    val isHindi = LocalConfiguration.current.locales[0].language == "hi"
    var confirmSignOut by remember { mutableStateOf(false) }
    val c = Site.colors

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenHeader(L("More", "और"))
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(session.userName, 54)
                    RowSpacer()
                    Column {
                        Text(session.userName, style = AppText.heading, color = c.ink)
                        Text(access.orgName + " · " + roleLabel(access.role), style = AppText.small, color = c.muted)
                    }
                }
            }
            if (session.orgs.size > 1) {
                Chips { session.orgs.forEach { o -> Choice(o.orgName, o.orgId == access.orgId, { vm.selectOrg(o.orgId) }) } }
            }
            Card(Modifier.appear(1)) {
                SectionLabel(L("Features", "सुविधाएँ"))
                Row {
                    Tile(Icn.MapPin, c.ochre, L("Sites", "साइट"), Modifier.weight(1f)) { vm.go(Route.Sites) }
                    Tile(Icn.Map, c.green, L("Live map", "लाइव नक्शा"), Modifier.weight(1f)) { vm.go(Route.Live) }
                    Tile(Icn.CircleCheck, c.accent, L("Approvals", "मंज़ूरी"), Modifier.weight(1f)) { vm.go(Route.Approvals) }
                    Tile(Icn.HandCoins, c.accent, L("Requests", "अनुरोध"), Modifier.weight(1f)) { vm.go(Route.Requests) }
                }
                Row {
                    Tile(Icn.Briefcase, c.ochre, L("Tasks", "काम"), Modifier.weight(1f)) { vm.go(Route.Tasks) }
                    Tile(Icn.Wallet, c.green, L("Expenses", "खर्च"), Modifier.weight(1f)) { vm.go(Route.Expenses) }
                    Tile(Icn.Megaphone, c.kiln, L("Notices", "सूचना"), Modifier.weight(1f)) { vm.go(Route.Notices) }
                    Tile(Icn.ImagePlus, c.ochre, L("Work photos", "काम की फ़ोटो"), Modifier.weight(1f)) { vm.go(Route.Photos) }
                }
                Row {
                    Tile(Icn.FileText, c.kiln, L("Reports", "रिपोर्ट"), Modifier.weight(1f)) { vm.go(Route.Reports) }
                    Tile(Icn.Smartphone, c.muted, L("Devices", "फ़ोन"), Modifier.weight(1f)) { vm.go(Route.Devices) }
                    Spacer(Modifier.weight(2f))
                }
            }
            ThemeCard(vm)
            Card {
                SectionLabel(L("Language", "भाषा"))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Choice("हिन्दी", isHindi, { if (!isHindi) vm.setLanguage("hi") }, Modifier.weight(1f))
                    Choice("English", !isHindi, { if (isHindi) vm.setLanguage("en") }, Modifier.weight(1f))
                }
            }
            GhostButton(L("Sign out", "साइन आउट"), { confirmSignOut = true }, Modifier.fillMaxWidth())
            Text(stringResource(R.string.version_line, BuildConfig.VERSION_NAME) + " · © OpenStreetMap", style = AppText.small, color = c.muted)
            DockSpace()
        }
    }

    if (confirmSignOut) {
        Dialog(L("Sign out?", "साइन आउट करें?"), L("Sign out", "साइन आउट"), { confirmSignOut = false; vm.signOut() }, { confirmSignOut = false }) {}
    }
}

@Composable
private fun BigCode(code: String) {
    Text(code, style = AppText.title.copy(fontSize = 34.sp, letterSpacing = 3.sp), color = Site.colors.ink)
}

@Composable
fun TeamScreen(vm: AppViewModel) {
    val session by vm.session.collectAsStateWithLifecycle()
    val team by vm.team.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(Unit) { vm.loadTeam() }
    DisposableEffect(Unit) { onDispose { vm.clearInvite() } }
    val access = session.access ?: return
    var role by rememberSaveable { mutableStateOf("supervisor") }
    val roles = if (access.role == "owner") listOf("admin", "manager", "supervisor", "accountant") else listOf("manager", "supervisor", "accountant")
    val shareMessage = team.newCode?.let { stringResource(R.string.invite_message, access.orgName, it) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenHeader(stringResource(R.string.team_title), backText = stringResource(R.string.back), onBack = { vm.back() })
        if (access.can("members.invite")) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionLabel(stringResource(R.string.invite_role))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    roles.forEach { r -> Choice(roleLabel(r), role == r, { role = r; vm.clearInvite() }) }
                }
                if (team.newCode == null) {
                    PrimaryButton(stringResource(R.string.invite_create), { vm.createInvite(role) }, Modifier.fillMaxWidth(), busy = busy)
                } else {
                    BigCode(team.newCode!!)
                    Text(stringResource(R.string.invite_code_ready), style = AppText.small, color = Site.colors.muted)
                    PrimaryButton(
                        stringResource(R.string.invite_share),
                        {
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, shareMessage ?: team.newCode)
                            }
                            context.startActivity(Intent.createChooser(send, null))
                        },
                        Modifier.fillMaxWidth(),
                    )
                }
            }
            Rule()
        }
        if (team.members.isEmpty() && !team.loading) Hint(stringResource(R.string.members_none))
        team.members.forEach { m ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(m.name, style = AppText.bodyStrong, color = Site.colors.ink)
                    Text(roleLabel(m.role), style = AppText.small, color = Site.colors.muted)
                }
                if (m.status != "active") Stamp(stringResource(R.string.member_suspended), Tone.Ochre)
            }
            Rule(Modifier.padding(horizontal = 20.dp))
        }
    }
}

@Composable
fun WebCodeScreen(vm: AppViewModel) {
    val code by vm.webCode.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    DisposableEffect(Unit) { onDispose { vm.clearWebCode() } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenHeader(stringResource(R.string.web_title), backText = stringResource(R.string.back), onBack = { vm.back() })
        Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(stringResource(R.string.web_body), style = AppText.body, color = Site.colors.muted)
            val c = code
            if (c == null) {
                PrimaryButton(stringResource(R.string.web_make), { vm.createWebCode() }, Modifier.fillMaxWidth(), busy = busy)
            } else {
                BigCode(c)
                Text(stringResource(R.string.web_expires), style = AppText.small, color = Site.colors.muted)
            }
        }
    }
}

@Composable
fun DevicesScreen(vm: AppViewModel) {
    val devices by vm.devices.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.loadDevices() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenHeader(stringResource(R.string.devices_title), backText = stringResource(R.string.back), onBack = { vm.back() })
        Rule()
        devices.forEach { d ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(d.label, style = AppText.bodyStrong, color = Site.colors.ink)
                    Text(d.platform, style = AppText.small, color = Site.colors.muted)
                }
                if (d.id == vm.thisDeviceId) {
                    Stamp(stringResource(R.string.this_device), Tone.Green)
                } else {
                    TextAction(stringResource(R.string.sign_out_device), { vm.revokeDevice(d.id) }, tone = Tone.Kiln)
                }
            }
            Rule(Modifier.padding(horizontal = 20.dp))
        }
    }
}

/** Light, dark, or follow the phone. */
@Composable
fun ThemeCard(vm: AppViewModel) {
    val mode by vm.theme.collectAsStateWithLifecycle()
    Card {
        SectionLabel(L("Look", "रंग-रूप"))
        Segments(listOf("light" to L("☀ Light", "☀ उजला"), "dark" to L("☾ Dark", "☾ गहरा"), "system" to L("Phone", "फ़ोन जैसा")), mode) { vm.setTheme(it) }
    }
}
