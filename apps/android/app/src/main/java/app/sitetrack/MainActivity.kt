package app.sitetrack

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import app.sitetrack.data.LocaleHelper
import app.sitetrack.ui.AppRoot
import app.sitetrack.ui.AppViewModel
import app.sitetrack.ui.SiteTrackTheme

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge() // Icon colours then follow the app theme.
        vm.onLanguageChanged = { recreate() }
        setContent {
            val mode by vm.theme.collectAsStateWithLifecycle()
            SiteTrackTheme(mode) {
                AppRoot(vm)
            }
        }
    }

    override fun onDestroy() {
        vm.onLanguageChanged = null
        super.onDestroy()
    }
}
