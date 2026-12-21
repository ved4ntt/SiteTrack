package app.sitetrack.data

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/** Applies the language the person chose on the first screen (Hindi or English). */
object LocaleHelper {
    fun wrap(base: Context): Context {
        val lang = Prefs(base).language ?: return base
        val locale = Locale(lang)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        return base.createConfigurationContext(config)
    }
}
