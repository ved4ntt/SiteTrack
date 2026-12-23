package app.sitetrack.data

import app.sitetrack.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.time.Instant
import java.util.concurrent.TimeUnit

/** An error from the server (status > 0) or from the network (status 0). `code` is the server's stable error code. */
class ApiException(val status: Int, val code: String, override val message: String) : Exception(message)

class Api(private val prefs: Prefs) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .build()
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val refreshLock = Mutex()

    private val _signedIn = MutableStateFlow(prefs.refreshToken != null && prefs.deviceId != null)
    val signedIn: StateFlow<Boolean> = _signedIn

    private class Raw(val code: Int, val body: String)

    /** Calls the server. Adds the access token, renews it when needed, and throws [ApiException] on failure. */
    suspend fun call(
        method: String,
        path: String,
        body: JSONObject? = null,
        authed: Boolean = true,
        idempotencyKey: String? = null,
    ): JSONObject {
        var token = if (authed) accessToken(force = false) else null
        var raw = send(method, path, body, token, idempotencyKey)
        if (raw.code == 401 && authed) {
            token = accessToken(force = true)
            raw = send(method, path, body, token, idempotencyKey)
        }
        if (raw.code in 200..299) return if (raw.body.isBlank()) JSONObject() else JSONObject(raw.body)
        throw toException(raw)
    }

    /** Testing sign-in: name and phone number, no code. On success the session is stored. */
    suspend fun openSignIn(role: String, phone: String, displayName: String, businessName: String, language: String, deviceLabel: String) {
        val body = JSONObject()
            .put("as", role)
            .put("phone", phone)
            .put("display_name", displayName)
            .put("language", language)
            .put("device", JSONObject().put("label", deviceLabel).put("platform", "android").put("app_version", BuildConfig.VERSION_NAME))
        if (businessName.isNotBlank()) body.put("business_name", businessName)
        val res = call("POST", "/v1/auth/open-signin", body, authed = false)
        saveTokens(res)
        prefs.deviceId = res.getString("device_id")
        _signedIn.value = true
    }

    suspend fun signOut() {
        try {
            call("POST", "/v1/auth/logout")
        } catch (_: Exception) {
            // Signing out must always work on the phone, even with no internet.
        }
        endSession()
    }

    fun endSession() {
        prefs.clearSession()
        _signedIn.value = false
    }

    private suspend fun accessToken(force: Boolean): String {
        fun fresh(): String? {
            val t = prefs.accessToken
            return if (t != null && prefs.accessExpiresAtMs - System.currentTimeMillis() > 60_000) t else null
        }
        if (!force) fresh()?.let { return it }
        return refreshLock.withLock {
            if (!force) fresh()?.let { return@withLock it }
            refresh()
        }
    }

    private suspend fun refresh(): String {
        val refreshToken = prefs.refreshToken
        val deviceId = prefs.deviceId
        if (refreshToken == null || deviceId == null) {
            endSession()
            throw ApiException(401, "session_expired", "Signed out")
        }
        val raw = send("POST", "/v1/auth/refresh", JSONObject().put("device_id", deviceId).put("refresh_token", refreshToken), null, null)
        if (raw.code == 401) {
            endSession()
            throw ApiException(401, "session_expired", "Signed out")
        }
        if (raw.code !in 200..299) throw toException(raw)
        val res = JSONObject(raw.body)
        saveTokens(res)
        return res.getString("access_token")
    }

    private fun saveTokens(res: JSONObject) {
        prefs.accessToken = res.getString("access_token")
        prefs.accessExpiresAtMs = Instant.parse(res.getString("access_expires_at")).toEpochMilli()
        res.str("refresh_token")?.let { prefs.refreshToken = it }
    }

    private suspend fun send(method: String, path: String, body: JSONObject?, token: String?, idempotencyKey: String?): Raw =
        withContext(Dispatchers.IO) {
            val payload = if (method == "GET" || method == "DELETE") null else (body ?: JSONObject()).toString().toRequestBody(jsonType)
            val builder = Request.Builder().url(BuildConfig.API_BASE_URL + path).method(method, payload)
            if (token != null) builder.header("Authorization", "Bearer $token")
            if (idempotencyKey != null) builder.header("Idempotency-Key", idempotencyKey)
            try {
                client.newCall(builder.build()).execute().use { r -> Raw(r.code, r.body?.string() ?: "") }
            } catch (e: IOException) {
                throw ApiException(0, "network", "No connection")
            }
        }

    private fun toException(raw: Raw): ApiException {
        return try {
            val e = JSONObject(raw.body).getJSONObject("error")
            ApiException(raw.code, e.optString("code", "error"), e.optString("message", "Error"))
        } catch (_: Exception) {
            ApiException(raw.code, "error", "Error ${raw.code}")
        }
    }
}
