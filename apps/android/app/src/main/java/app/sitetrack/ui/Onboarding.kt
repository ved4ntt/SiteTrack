package app.sitetrack.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.sitetrack.R

/** First run: pick a language, then join with the code the owner gave you. */
@Composable
fun OnboardingScreen(vm: AppViewModel) {
    val busy by vm.busy.collectAsStateWithLifecycle()
    var step by rememberSaveable { mutableIntStateOf(0) }
    var code by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    val isHindi = LocalConfiguration.current.locales[0].language == "hi"

    Column(
        Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 32.dp),
    ) {
        if (step == 0) {
            Text(stringResource(R.string.welcome_title), style = AppText.title, color = Site.colors.ink)
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.welcome_body), style = AppText.body, color = Site.colors.muted)
            Spacer(Modifier.height(40.dp))
            Rule()
            Spacer(Modifier.height(20.dp))
            SectionLabel(stringResource(R.string.choose_language))
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Choice(stringResource(R.string.lang_hindi), isHindi, { vm.setLanguage("hi") }, Modifier.weight(1f))
                Choice(stringResource(R.string.lang_english), !isHindi, { vm.setLanguage("en") }, Modifier.weight(1f))
            }
            Spacer(Modifier.height(32.dp))
            PrimaryButton(stringResource(R.string.continue_button), { step = 1 }, Modifier.fillMaxWidth())
        } else {
            TextAction("‹ " + stringResource(R.string.back), { step = 0 })
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.join_title), style = AppText.title, color = Site.colors.ink)
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.join_body), style = AppText.body, color = Site.colors.muted)
            Spacer(Modifier.height(28.dp))
            Field(
                label = stringResource(R.string.code_label),
                value = code,
                onValueChange = { code = it.uppercase().take(14) },
                capitalization = KeyboardCapitalization.Characters,
                keyboardType = KeyboardType.Ascii,
                placeholder = "K7QM4-TXR9B",
            )
            Spacer(Modifier.height(16.dp))
            Field(stringResource(R.string.your_name), name, { name = it })
            Spacer(Modifier.height(28.dp))
            PrimaryButton(stringResource(R.string.join_button), { vm.join(code, name) }, Modifier.fillMaxWidth(), busy = busy)
        }
    }
}
