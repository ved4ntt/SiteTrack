package app.sitetrack.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.sitetrack.R
import kotlinx.coroutines.delay

@Composable
fun AppRoot(vm: AppViewModel) {
    val session by vm.session.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()

    Box(Modifier.fillMaxSize().background(Site.colors.paper)) {
        when (session.phase) {
            Phase.Booting -> Hint(stringResource(R.string.loading), Modifier.systemBarsPadding())
            Phase.SignedOut -> OnboardingScreen(vm)
            Phase.SignedIn -> {
                val err = session.bootError
                when {
                    err != null -> Column(Modifier.systemBarsPadding()) {
                        Banner(msgText(err), Tone.Kiln)
                        PrimaryButton(stringResource(R.string.retry), { vm.loadMe() }, Modifier.padding(20.dp))
                        GhostButton(stringResource(R.string.sign_out), { vm.signOut() }, Modifier.padding(horizontal = 20.dp))
                    }
                    session.role == "labour" -> LabourScreen(vm)
                    session.access == null -> Column(Modifier.systemBarsPadding()) {
                        Hint(stringResource(R.string.err_no_permission))
                        GhostButton(stringResource(R.string.sign_out), { vm.signOut() }, Modifier.padding(20.dp))
                    }
                    else -> MainShell(vm)
                }
            }
        }

        // Keeps the status bar dark when a screen scrolls.
        Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(Site.colors.night))

        val m = message
        if (m != null) {
            LaunchedEffect(m) {
                delay(4000)
                vm.clearMessage()
            }
            Box(Modifier.align(Alignment.TopCenter).statusBarsPadding()) {
                Banner(msgText(m), Tone.Kiln, onClick = { vm.clearMessage() })
            }
        }
    }
}

@Composable
private fun MainShell(vm: AppViewModel) {
    val route by vm.route.collectAsStateWithLifecycle()
    val tab by vm.tab.collectAsStateWithLifecycle()
    val r = route
    BackHandler(enabled = r != Route.Tabs) { vm.back() }

    when (r) {
        Route.Tabs -> Scaffold(
            containerColor = Site.colors.paper,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = { BottomTabs(tab) { vm.selectTab(it) } },
        ) { padding ->
            Box(Modifier.padding(padding)) {
                when (tab) {
                    Tab.Today -> TodayScreen(vm)
                    Tab.Workers -> WorkersScreen(vm)
                    Tab.Sites -> SitesScreen(vm)
                    Tab.More -> MoreScreen(vm)
                }
            }
        }
        is Route.WorkerForm -> FormFrame { WorkerFormScreen(vm, r.worker) }
        Route.WorkersPaste -> FormFrame { WorkersPasteScreen(vm) }
        Route.ProjectForm -> FormFrame { ProjectFormScreen(vm) }
        Route.SiteForm -> FormFrame { SiteFormScreen(vm) }
        Route.Team -> FormFrame { TeamScreen(vm) }
        Route.WebCode -> FormFrame { WebCodeScreen(vm) }
        Route.Devices -> FormFrame { DevicesScreen(vm) }
    }
}

@Composable
private fun FormFrame(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().navigationBarsPadding()) { content() }
}

/** A floating rounded bar. Every item has a picture and a word. */
@Composable
private fun BottomTabs(selected: Tab, onSelect: (Tab) -> Unit) {
    val shape = RoundedCornerShape(40.dp)
    Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth().shadow(10.dp, shape).clip(shape).background(Site.colors.card).padding(6.dp)) {
            TabItem(Icons.Filled.DateRange, stringResource(R.string.tab_today), selected == Tab.Today, { onSelect(Tab.Today) }, Modifier.weight(1f))
            TabItem(Icons.Filled.Person, stringResource(R.string.tab_workers), selected == Tab.Workers, { onSelect(Tab.Workers) }, Modifier.weight(1f))
            TabItem(Icons.Filled.LocationOn, stringResource(R.string.tab_sites), selected == Tab.Sites, { onSelect(Tab.Sites) }, Modifier.weight(1f))
            TabItem(Icons.Filled.Menu, stringResource(R.string.tab_more), selected == Tab.More, { onSelect(Tab.More) }, Modifier.weight(1f))
        }
    }
}

@Composable
private fun TabItem(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val c = Site.colors
    val tint: Color = if (selected) c.card else c.muted
    Column(
        modifier.clip(RoundedCornerShape(34.dp)).background(if (selected) c.ink else Color.Transparent).clickable(onClick = onClick).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, tint = tint)
        Text(label, style = AppText.small, color = tint)
    }
}
