package app.sitetrack

import android.content.Context
import android.graphics.Color
import androidx.activity.SystemBarStyle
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
        // Every screen is white at the top and bottom, so the system bars use dark icons.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        vm.onLanguageChanged = { recreate() }
        setContent {
            SiteTrackTheme {
                AppRoot(vm)
            }
        }
    }

    override fun onDestroy() {
        vm.onLanguageChanged = null
        super.onDestroy()
    }
}
