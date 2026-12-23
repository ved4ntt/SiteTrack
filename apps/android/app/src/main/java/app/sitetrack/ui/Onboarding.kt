package app.sitetrack.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.sitetrack.R

/** First run: language, then contractor or labour, then sign in with name and mobile number. */
@Composable
fun OnboardingScreen(vm: AppViewModel) {
    val busy by vm.busy.collectAsStateWithLifecycle()
    var step by rememberSaveable { mutableIntStateOf(0) }
    var role by rememberSaveable { mutableStateOf("contractor") }
    var name by rememberSaveable { mutableStateOf(vm.lastName) }
    var phone by rememberSaveable { mutableStateOf(vm.phone) }
    var business by rememberSaveable { mutableStateOf("") }
    val isHindi = LocalConfiguration.current.locales[0].language == "hi"
    BackHandler(enabled = step > 0) { step -= 1 }

    Column(Modifier.fillMaxSize().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState())) {
        val title = when (step) {
            0 -> R.string.welcome_title
            1 -> R.string.choose_role
            else -> R.string.login_title
        }
        ScreenHeader(
            title = stringResource(title),
            backText = if (step > 0) stringResource(R.string.back) else null,
            onBack = if (step > 0) ({ step -= 1 }) else null,
            subtitle = if (step == 0) "SiteTrack" else null,
        )
        Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            when (step) {
                0 -> {
                    Text(stringResource(R.string.welcome_body), style = AppText.body, color = Site.colors.muted)
                    SectionLabel(stringResource(R.string.choose_language))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Choice(stringResource(R.string.lang_hindi), isHindi, { vm.setLanguage("hi") }, Modifier.weight(1f))
                        Choice(stringResource(R.string.lang_english), !isHindi, { vm.setLanguage("en") }, Modifier.weight(1f))
                    }
                    PrimaryButton(stringResource(R.string.continue_button), { step = 1 }, Modifier.fillMaxWidth())
                }
                1 -> {
                    RoleCard(stringResource(R.string.role_contractor_title), stringResource(R.string.role_contractor_body)) { role = "contractor"; step = 2 }
                    RoleCard(stringResource(R.string.role_labour_title), stringResource(R.string.role_labour_body)) { role = "labour"; step = 2 }
                }
                else -> {
                    Text(stringResource(R.string.login_body), style = AppText.body, color = Site.colors.muted)
                    Field(stringResource(R.string.your_name), name, { name = it })
                    Field(stringResource(R.string.phone_label), phone, { phone = it.take(16) }, keyboardType = KeyboardType.Phone)
                    if (role == "contractor") {
                        Field(stringResource(R.string.business_name), business, { business = it }, supporting = stringResource(R.string.business_hint))
                    }
                    PrimaryButton(stringResource(R.string.sign_in_button), { vm.signIn(role, phone, name, business) }, Modifier.fillMaxWidth(), busy = busy)
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun RoleCard(title: String, body: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().cardSurface().clickable(onClick = onClick).padding(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(title)
        RowSpacer(16)
        Column(Modifier.weight(1f)) {
            Text(title, style = AppText.heading, color = Site.colors.ink)
            Text(body, style = AppText.small, color = Site.colors.muted)
        }
        Text("›", style = AppText.title, color = Site.colors.muted)
    }
}
