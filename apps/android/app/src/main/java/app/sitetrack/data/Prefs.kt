package app.sitetrack.data

import android.content.Context

/** Small settings and the sign-in session, kept in the app's private storage. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("sitetrack", Context.MODE_PRIVATE)

    var language: String?
        get() = sp.getString("lang", null)
        set(v) { sp.edit().putString("lang", v).apply() }

    var accessToken: String?
        get() = sp.getString("access", null)
        set(v) { sp.edit().putString("access", v).apply() }

    var accessExpiresAtMs: Long
        get() = sp.getLong("access_exp", 0L)
        set(v) { sp.edit().putLong("access_exp", v).apply() }

    var refreshToken: String?
        get() = sp.getString("refresh", null)
        set(v) { sp.edit().putString("refresh", v).apply() }

    var deviceId: String?
        get() = sp.getString("device", null)
        set(v) { sp.edit().putString("device", v).apply() }

    var orgId: String?
        get() = sp.getString("org", null)
        set(v) { sp.edit().putString("org", v).apply() }

    /** "contractor" or "labour": which side of the app this person chose when signing in. */
    var role: String?
        get() = sp.getString("role", null)
        set(v) { sp.edit().putString("role", v).apply() }

    var phone: String?
        get() = sp.getString("phone", null)
        set(v) { sp.edit().putString("phone", v).apply() }

    var userName: String?
        get() = sp.getString("name", null)
        set(v) { sp.edit().putString("name", v).apply() }

    /** "system", "light" or "dark". */
    var theme: String
        get() = sp.getString("theme", "system") ?: "system"
        set(v) { sp.edit().putString("theme", v).apply() }

    fun clearSession() {
        sp.edit().remove("access").remove("access_exp").remove("refresh").remove("device").remove("org").apply()
    }
}
