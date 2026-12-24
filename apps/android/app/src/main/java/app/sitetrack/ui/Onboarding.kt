package app.sitetrack.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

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

    Column(
        Modifier.fillMaxSize().background(Color.White).statusBarsPadding().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Spacer(Modifier.height(if (step == 2) 8.dp else 36.dp))
        Box(Modifier.size(if (step == 2) 72.dp else 104.dp).clip(CircleShape).background(brandBrush()), contentAlignment = Alignment.Center) {
            Icon(Icn.Zap, contentDescription = null, tint = Color.White, modifier = Modifier.size(if (step == 2) 36.dp else 52.dp))
        }
        Text("SiteTrack", style = AppText.hero, color = Site.colors.accent)
        Text(L("Smart work, stronger teams", "समझदार काम, मज़बूत टीम"), style = AppText.body, color = Site.colors.muted)
        Spacer(Modifier.height(16.dp))
        when (step) {
            0 -> {
                Text(L("Choose your language", "अपनी भाषा चुनें"), style = AppText.heading, color = Site.colors.ink)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Choice("हिन्दी", isHindi, { vm.setLanguage("hi") }, Modifier.weight(1f).height(52.dp))
                    Choice("English", !isHindi, { vm.setLanguage("en") }, Modifier.weight(1f).height(52.dp))
                }
                PrimaryButton(L("Continue", "आगे बढ़ें"), { step = 1 }, Modifier.fillMaxWidth())
            }
            1 -> {
                Text(L("Login as", "किस रूप में लॉगिन करें"), style = AppText.title, color = Site.colors.ink)
                Text(L("Choose your role to continue", "आगे बढ़ने के लिए अपनी भूमिका चुनें"), style = AppText.body, color = Site.colors.muted)
                RoleCard(Icn.Briefcase, Site.colors.accent, L("Contractor", "ठेकेदार"), L("Manage sites, workers, attendance and pay", "साइट, कामगार, हाज़िरी और भुगतान सँभालें")) {
                    role = "contractor"
                    step = 2
                }
                RoleCard(Icn.User, Site.colors.green, L("Labour", "मज़दूर"), L("Mark attendance, see work and earnings", "हाज़िरी लगाएँ, काम और कमाई देखें")) {
                    role = "labour"
                    step = 2
                }
            }
            else -> {
                Text(if (role == "labour") L("Labour login", "मज़दूर लॉगिन") else L("Contractor login", "ठेकेदार लॉगिन"), style = AppText.title, color = Site.colors.ink)
                Text(L("No code is needed during testing.", "टेस्टिंग में कोड नहीं चाहिए।"), style = AppText.small, color = Site.colors.muted, textAlign = TextAlign.Center)
                Field(L("Your name", "आपका नाम"), name, { name = it })
                Field(L("Mobile number", "मोबाइल नंबर"), phone, { phone = it.take(16) }, keyboardType = KeyboardType.Phone)
                if (role == "contractor") {
                    Field(L("Business name", "कारोबार का नाम"), business, { business = it }, supporting = L("Only needed the first time", "सिर्फ़ पहली बार चाहिए"))
                }
                PrimaryButton(L("Sign in", "साइन इन करें"), { vm.signIn(role, phone, name, business) }, Modifier.fillMaxWidth(), busy = busy)
                TextAction(L("Back", "वापस"), { step = 1 })
            }
        }
    }
}

@Composable
private fun RoleCard(icon: ImageVector, color: Color, title: String, body: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(color.copy(alpha = 0.05f)).border(1.dp, color.copy(alpha = 0.18f), shape).clickable(onClick = onClick).padding(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(64.dp).clip(RoundedCornerShape(18.dp)).background(color.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(32.dp))
        }
        RowSpacer(16)
        Column(Modifier.weight(1f)) {
            Text(title, style = AppText.heading, color = Site.colors.ink)
            Text(body, style = AppText.small, color = Site.colors.muted)
        }
        Icon(Icn.ChevronRight, contentDescription = null, tint = Site.colors.muted)
    }
}
