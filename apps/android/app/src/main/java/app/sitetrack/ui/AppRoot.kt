package app.sitetrack.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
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
    val success by vm.success.collectAsStateWithLifecycle()
    var lastMessage by remember { mutableStateOf<Msg?>(null) }

    Box(Modifier.fillMaxSize().background(Site.colors.paper)) {
        AnimatedContent(targetState = session.phase, transitionSpec = { fadeIn(tween(350)) togetherWith fadeOut(tween(220)) }, label = "phase") { phase ->
            when (phase) {
                Phase.Booting -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LogoLoader() }
                Phase.SignedOut -> OnboardingScreen(vm)
                Phase.SignedIn -> {
                    val err = session.bootError
                    when {
                        err != null -> Column(Modifier.fillMaxSize().systemBarsPadding().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Banner(msgText(err), Tone.Kiln)
                            PrimaryButton(L("Try again", "फिर कोशिश करें"), { vm.loadMe() }, Modifier.fillMaxWidth())
                            GhostButton(L("Sign out", "साइन आउट"), { vm.signOut() }, Modifier.fillMaxWidth())
                        }
                        session.role == "labour" -> LabourShell(vm)
                        session.access == null -> Column(Modifier.fillMaxSize().systemBarsPadding().padding(20.dp)) {
                            Hint(L("You do not have access to a business.", "आपके पास किसी कारोबार की पहुँच नहीं है।"))
                            GhostButton(L("Sign out", "साइन आउट"), { vm.signOut() }, Modifier.fillMaxWidth())
                        }
                        else -> ContractorShell(vm)
                    }
                }
            }
        }

        val m = message
        LaunchedEffect(m) {
            if (m != null) {
                lastMessage = m
                delay(4000)
                vm.clearMessage()
            }
        }
        AnimatedVisibility(
            visible = m != null,
            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding(),
            enter = slideInVertically { -it } + fadeIn(),
            exit = slideOutVertically { -it } + fadeOut(),
        ) {
            val shown = m ?: lastMessage
            if (shown != null) Banner(msgText(shown), Tone.Kiln, onClick = { vm.clearMessage() })
        }

        val done = success
        if (done != null) SuccessBurst(done) { vm.clearSuccess() }
    }
}

@Composable
private fun ContractorShell(vm: AppViewModel) {
    val route by vm.route.collectAsStateWithLifecycle()
    val tab by vm.tab.collectAsStateWithLifecycle()
    BackHandler(enabled = route != Route.Tabs || tab != Tab.Home) { if (route != Route.Tabs) vm.back() else vm.selectTab(Tab.Home) }

    AnimatedContent(
        targetState = route,
        transitionSpec = {
            val forward = if (targetState != Route.Tabs) 1 else -1
            (slideInHorizontally(tween(300)) { forward * it / 3 } + fadeIn(tween(260))) togetherWith
                (slideOutHorizontally(tween(300)) { -forward * it / 4 } + fadeOut(tween(160)))
        },
        label = "route",
    ) { r ->
        if (r == Route.Tabs) {
            Tabs(vm, tab)
        } else {
            Box(Modifier.fillMaxSize().background(Site.colors.paper).navigationBarsPadding()) {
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
                    Route.Sites -> SitesScreen(vm)
                    Route.Expenses -> ExpensesScreen(vm)
                    Route.Notices -> NoticesScreen(vm)
                    Route.Approvals -> ApprovalsScreen(vm)
                }
            }
        }
    }
}

@Composable
private fun Tabs(vm: AppViewModel, tab: Tab) {
    val items = listOf(
        DockItem(Icn.House, L("Home", "होम")),
        DockItem(Icn.ListChecks, L("Attendance", "हाज़िरी")),
        DockItem(Icn.Users, L("Workers", "कामगार")),
        DockItem(Icn.IndianRupee, L("Payments", "भुगतान")),
        DockItem(Icn.Ellipsis, L("More", "और")),
    )
    DockedPage(items, tab.ordinal, { vm.selectTab(Tab.entries[it]) }) {
        AnimatedContent(
            targetState = tab,
            transitionSpec = {
                val dir = if (targetState.ordinal > initialState.ordinal) 1 else -1
                (slideInHorizontally(tween(280)) { dir * it / 6 } + fadeIn(tween(220))) togetherWith
                    (slideOutHorizontally(tween(280)) { -dir * it / 6 } + fadeOut(tween(120)))
            },
            label = "tab",
        ) { t ->
            Box(Modifier.fillMaxSize()) {
                when (t) {
                    Tab.Home -> DashboardScreen(vm)
                    Tab.Today -> TodayScreen(vm)
                    Tab.Workers -> WorkersScreen(vm)
                    Tab.Money -> MoneyScreen(vm)
                    Tab.More -> MoreScreen(vm)
                }
            }
        }
    }
}
