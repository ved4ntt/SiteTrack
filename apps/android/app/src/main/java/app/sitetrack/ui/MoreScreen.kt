package app.sitetrack.ui

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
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

@Composable
fun MoreScreen(vm: AppViewModel) {
    val session by vm.session.collectAsStateWithLifecycle()
    val access = session.access ?: return
    val isHindi = LocalConfiguration.current.locales[0].language == "hi"
    var confirmSignOut by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenHeader(stringResource(R.string.more_title))
        Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
            Text(stringResource(R.string.signed_in_as, session.userName), style = AppText.bodyStrong, color = Site.colors.ink)
            Text(
                stringResource(R.string.role_line, access.orgName, roleLabel(access.role)),
                style = AppText.body,
                color = Site.colors.muted,
            )
        }
        if (session.orgs.size > 1) {
            Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                session.orgs.forEach { o -> Choice(o.orgName, o.orgId == access.orgId, { vm.selectOrg(o.orgId) }) }
            }
        }
        Spacer(Modifier.height(12.dp))
        Rule()

        Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
            SectionLabel(stringResource(R.string.language_title))
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Choice(stringResource(R.string.lang_hindi), isHindi, { if (!isHindi) vm.setLanguage("hi") }, Modifier.weight(1f))
                Choice(stringResource(R.string.lang_english), !isHindi, { if (isHindi) vm.setLanguage("en") }, Modifier.weight(1f))
            }
        }
        Rule()
        if (access.can("members.read") || access.can("members.invite")) {
            NavRow(stringResource(R.string.team_title)) { vm.go(Route.Team) }
            Rule()
        }
        NavRow(stringResource(R.string.web_title)) { vm.go(Route.WebCode) }
        Rule()
        NavRow(stringResource(R.string.devices_title)) { vm.go(Route.Devices) }
        Rule()

        Column(Modifier.padding(20.dp)) {
            GhostButton(stringResource(R.string.sign_out), { confirmSignOut = true }, Modifier.fillMaxWidth())
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.version_line, BuildConfig.VERSION_NAME), style = AppText.small, color = Site.colors.muted)
        }
    }

    if (confirmSignOut) {
        AlertDialog(
            onDismissRequest = { confirmSignOut = false },
            containerColor = Site.colors.paper,
            text = { Text(stringResource(R.string.sign_out_confirm), style = AppText.body, color = Site.colors.ink) },
            confirmButton = { TextAction(stringResource(R.string.sign_out_device), { confirmSignOut = false; vm.signOut() }, tone = Tone.Kiln) },
            dismissButton = { TextAction(stringResource(R.string.cancel), { confirmSignOut = false }) },
        )
    }
}

@Composable
private fun NavRow(text: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = AppText.bodyStrong, color = Site.colors.ink, modifier = Modifier.weight(1f))
        Text("›", style = AppText.heading, color = Site.colors.muted)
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
