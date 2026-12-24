package app.sitetrack.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay

@Composable
fun AppRoot(vm: AppViewModel) {
    val session by vm.session.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()

    Box(Modifier.fillMaxSize().background(Site.colors.paper)) {
        when (session.phase) {
            Phase.Booting -> Hint(L("Loading…", "लोड हो रहा है…"), Modifier.systemBarsPadding())
            Phase.SignedOut -> OnboardingScreen(vm)
            Phase.SignedIn -> {
                val err = session.bootError
                when {
                    err != null -> Column(Modifier.systemBarsPadding().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Banner(msgText(err), Tone.Kiln)
                        PrimaryButton(L("Try again", "फिर कोशिश करें"), { vm.loadMe() }, Modifier.fillMaxWidth())
                        GhostButton(L("Sign out", "साइन आउट"), { vm.signOut() }, Modifier.fillMaxWidth())
                    }
                    session.role == "labour" -> LabourShell(vm)
                    session.access == null -> Column(Modifier.systemBarsPadding().padding(20.dp)) {
                        Hint(L("You do not have access to a business.", "आपके पास किसी कारोबार की पहुँच नहीं है।"))
                        GhostButton(L("Sign out", "साइन आउट"), { vm.signOut() }, Modifier.fillMaxWidth())
                    }
                    else -> ContractorShell(vm)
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
private fun ContractorShell(vm: AppViewModel) {
    val route by vm.route.collectAsStateWithLifecycle()
    val tab by vm.tab.collectAsStateWithLifecycle()
    val r = route
    BackHandler(enabled = r != Route.Tabs || tab != Tab.Home) { if (r != Route.Tabs) vm.back() else vm.selectTab(Tab.Home) }

    if (r == Route.Tabs) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) {
                when (tab) {
                    Tab.Home -> DashboardScreen(vm)
                    Tab.Today -> TodayScreen(vm)
                    Tab.Workers -> WorkersScreen(vm)
                    Tab.Sites -> SitesScreen(vm)
                    Tab.More -> MoreScreen(vm)
                }
            }
            val items = listOf(
                NavItem(Icn.House, L("Home", "होम")),
                NavItem(Icn.ListChecks, L("Attendance", "हाज़िरी")),
                NavItem(Icn.Users, L("Workers", "कामगार")),
                NavItem(Icn.MapPin, L("Sites", "साइट")),
                NavItem(Icn.Ellipsis, L("More", "और")),
            )
            BottomNav(items, tab.ordinal) { vm.selectTab(Tab.entries[it]) }
        }
        return
    }
    Box(Modifier.fillMaxSize().navigationBarsPadding()) {
        when (r) {
            Route.Tabs -> Unit
            is Route.WorkerForm -> WorkerFormScreen(vm, r.worker)
            Route.WorkersPaste -> WorkersPasteScreen(vm)
            Route.Team -> TeamScreen(vm)
            Route.WebCode -> WebCodeScreen(vm)
            Route.Devices -> DevicesScreen(vm)
            Route.NewSite -> NewSiteScreen(vm)
            is Route.Profile -> WorkerProfileScreen(vm, r.workerId)
            is Route.Slip -> SlipScreen(vm, r.path) { vm.back() }
            Route.Requests -> RequestsScreen(vm)
            Route.Tasks -> TasksScreen(vm)
            Route.Live -> LiveScreen(vm)
            Route.Photos -> PhotosScreen(vm)
            Route.Reports -> ReportsScreen(vm)
        }
    }
}
