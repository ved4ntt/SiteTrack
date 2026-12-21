package app.sitetrack.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
                    }
                    session.access == null -> Column(Modifier.systemBarsPadding()) {
                        Hint(stringResource(R.string.err_no_permission))
                        GhostButton(stringResource(R.string.sign_out), { vm.signOut() }, Modifier.padding(20.dp))
                    }
                    else -> MainShell(vm)
                }
            }
        }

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
    Box(Modifier.fillMaxSize().systemBarsPadding()) { content() }
}

@Composable
private fun BottomTabs(selected: Tab, onSelect: (Tab) -> Unit) {
    val c = Site.colors
    Column(Modifier.fillMaxWidth().background(c.paper).navigationBarsPadding()) {
        Rule()
        Row(Modifier.fillMaxWidth()) {
            TabItem(stringResource(R.string.tab_today), selected == Tab.Today, { onSelect(Tab.Today) }, Modifier.weight(1f))
            TabItem(stringResource(R.string.tab_workers), selected == Tab.Workers, { onSelect(Tab.Workers) }, Modifier.weight(1f))
            TabItem(stringResource(R.string.tab_sites), selected == Tab.Sites, { onSelect(Tab.Sites) }, Modifier.weight(1f))
            TabItem(stringResource(R.string.tab_more), selected == Tab.More, { onSelect(Tab.More) }, Modifier.weight(1f))
        }
    }
}

@Composable
private fun TabItem(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val c = Site.colors
    Column(modifier.clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(3.dp).background(if (selected) c.kiln else androidx.compose.ui.graphics.Color.Transparent))
        Text(
            label,
            style = if (selected) AppText.bodyStrong else AppText.body,
            color = if (selected) c.ink else c.muted,
            modifier = Modifier.padding(vertical = 14.dp),
        )
    }
}
