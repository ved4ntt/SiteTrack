package app.sitetrack

import android.app.Application
import app.sitetrack.data.Api
import app.sitetrack.data.Prefs

/** One [Api] for the whole app, so the screens and the shift service never renew the sign-in at the same time. */
class SiteTrackApp : Application() {
    val prefs by lazy { Prefs(this) }
    val api by lazy { Api(prefs) }
}
