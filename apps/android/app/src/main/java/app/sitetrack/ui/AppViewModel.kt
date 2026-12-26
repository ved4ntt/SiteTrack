package app.sitetrack.ui

import android.app.Application
import android.os.Build
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.sitetrack.R
import app.sitetrack.ShiftService
import app.sitetrack.SiteTrackApp
import app.sitetrack.data.Api
import app.sitetrack.data.ApiException
import app.sitetrack.data.AttendanceRow
import app.sitetrack.data.DeviceRow
import app.sitetrack.data.Member
import app.sitetrack.data.Membership
import app.sitetrack.data.OrgAccess
import app.sitetrack.data.Prefs
import app.sitetrack.data.Project
import app.sitetrack.data.Site as SiteModel
import app.sitetrack.data.Worker
import app.sitetrack.data.WorkLink
import app.sitetrack.data.mapObjects
import app.sitetrack.data.nextMark
import app.sitetrack.data.parseWorkerLines
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

enum class Tab { Home, Today, Workers, Money, More }

sealed interface Route {
    data object Tabs : Route
    data class WorkerForm(val worker: Worker?) : Route
    data object WorkersPaste : Route
    data object Team : Route
    data object WebCode : Route
    data object Devices : Route
    data object NewSite : Route
    data class Profile(val workerId: String) : Route
    /** `path` is the summary to print, the contractor's or the worker's own. */
    data class Slip(val path: String) : Route
    data object Requests : Route
    data object Tasks : Route
    data object Live : Route
    data object Photos : Route
    data object Reports : Route
    data object Sites : Route
    data object Expenses : Route
    data object Notices : Route
    data object Approvals : Route
}

/** A message for the person: either one of our own (translated) strings, or plain text from the server. */
sealed interface Msg {
    data class Res(@StringRes val id: Int, val args: List<Any> = emptyList()) : Msg
    data class Plain(val text: String) : Msg
}

enum class Phase { Booting, SignedOut, SignedIn }
enum class SaveState { Saved, Saving, Failed }

data class SessionState(
    val phase: Phase = Phase.Booting,
    val userName: String = "",
    val language: String = "en",
    val access: OrgAccess? = null,
    val orgs: List<Membership> = emptyList(),
    val bootError: Msg? = null,
    val role: String = "contractor",
)

data class WorkState(
    val links: List<WorkLink> = emptyList(),
    val orgId: String? = null,
    val loading: Boolean = false,
    val checking: Boolean = false,
    val error: Msg? = null,
)

data class TodayState(
    val date: LocalDate,
    val siteId: String? = null,
    val rows: List<AttendanceRow> = emptyList(),
    val save: Map<String, SaveState> = emptyMap(),
    val loading: Boolean = false,
    val loadError: Msg? = null,
)

data class WorkersState(val workers: List<Worker> = emptyList(), val loading: Boolean = false, val error: Msg? = null)
data class SitesState(val projects: List<Project> = emptyList(), val sites: List<SiteModel> = emptyList(), val loading: Boolean = false, val error: Msg? = null)
data class TeamState(val members: List<Member> = emptyList(), val loading: Boolean = false, val newCode: String? = null)

private val India: ZoneId = ZoneId.of("Asia/Kolkata")
fun istToday(): LocalDate = LocalDate.now(India)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = (app as SiteTrackApp).prefs
    private val api = (app as SiteTrackApp).api

    /** Set by the activity so that changing language restarts the screen in the new language. */
    var onLanguageChanged: (() -> Unit)? = null

    private val _session = MutableStateFlow(SessionState(language = prefs.language ?: "en"))
    val session: StateFlow<SessionState> = _session

    private val _route = MutableStateFlow<Route>(Route.Tabs)
    val route: StateFlow<Route> = _route

    private val _tab = MutableStateFlow(Tab.Home)
    val tab: StateFlow<Tab> = _tab

    private val _message = MutableStateFlow<Msg?>(null)
    val message: StateFlow<Msg?> = _message

    private val _today = MutableStateFlow(TodayState(istToday()))
    val today: StateFlow<TodayState> = _today

    private val _workers = MutableStateFlow(WorkersState())
    val workers: StateFlow<WorkersState> = _workers

    private val _sites = MutableStateFlow(SitesState())
    val sites: StateFlow<SitesState> = _sites

    private val _work = MutableStateFlow(WorkState())
    val work: StateFlow<WorkState> = _work

    val phone: String get() = prefs.phone ?: ""
    val lastName: String get() = prefs.userName ?: ""

    private val _team = MutableStateFlow(TeamState())
    val team: StateFlow<TeamState> = _team

    private val _devices = MutableStateFlow<List<DeviceRow>>(emptyList())
    val devices: StateFlow<List<DeviceRow>> = _devices
    private var currentDeviceId: String? = null
    val thisDeviceId: String? get() = currentDeviceId ?: prefs.deviceId

    private val _webCode = MutableStateFlow<String?>(null)
    val webCode: StateFlow<String?> = _webCode

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy

    private val pendingMarks = HashMap<String, Job>()
    private val history = ArrayList<Route>()
    private val _theme = MutableStateFlow(prefs.theme)
    val theme: StateFlow<String> = _theme
    private val _success = MutableStateFlow<String?>(null)
    val success: StateFlow<String?> = _success
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version

    init {
        viewModelScope.launch {
            api.signedIn.collect { signed ->
                if (!signed) {
                    _session.update { it.copy(phase = Phase.SignedOut, access = null, orgs = emptyList(), bootError = null) }
                    _today.value = TodayState(istToday())
                    _workers.value = WorkersState()
                    _sites.value = SitesState()
                    _work.value = WorkState()
                    history.clear()
                    _route.value = Route.Tabs
                    _tab.value = Tab.Home
                    ShiftService.stop(getApplication<Application>())
                }
            }
        }
        if (api.signedIn.value) loadMe() else _session.update { it.copy(phase = Phase.SignedOut) }
    }

    // ------------------------------------------------------------------ helpers

    private fun ApiException.toMsg(): Msg = when {
        status == 0 -> Msg.Res(R.string.err_network)
        code == "session_expired" -> Msg.Res(R.string.err_session)
        code == "business_name_needed" -> Msg.Res(R.string.err_business_needed)
        code == "not_linked" -> Msg.Res(R.string.not_linked_title)
        code == "no_site" -> Msg.Res(R.string.no_site_yet)
        code == "already_checked_in" -> Msg.Res(R.string.err_already_in)
        code == "already_checked_out" -> Msg.Res(R.string.err_already_out)
        code == "not_checked_in" -> Msg.Res(R.string.err_check_in_first)
        code == "forbidden" -> Msg.Res(R.string.err_no_permission)
        else -> Msg.Plain(message)
    }

    private fun report(e: ApiException) {
        if (e.code != "session_expired") _message.value = e.toMsg()
    }

    fun showMessage(msg: Msg) { _message.value = msg }
    fun clearMessage() { _message.value = null }

    private val orgId: String? get() = _session.value.access?.orgId
    fun can(permission: String): Boolean = _session.value.access?.can(permission) == true
    private fun base(): String = "/v1/orgs/${orgId}"

    // ------------------------------------------------------------------ navigation

    fun go(route: Route) {
        history.add(_route.value)
        _route.value = route
    }
    fun back() { _route.value = if (history.isEmpty()) Route.Tabs else history.removeAt(history.lastIndex) }
    fun selectTab(tab: Tab) {
        history.clear()
        _tab.value = tab
        _route.value = Route.Tabs
    }

    // ------------------------------------------------------------------ simple load and save used by the newer screens

    val orgPath: String get() = base()
    suspend fun get(path: String): JSONObject = api.call("GET", path)
    fun errorMsg(e: ApiException): Msg = e.toMsg()

    /** Sends a change, then makes every open screen reload. */
    fun act(method: String, path: String, body: JSONObject? = null, success: String? = null, done: () -> Unit = {}) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            try {
                api.call(method, path, body, idempotencyKey = if (method == "POST") UUID.randomUUID().toString() else null)
                _version.update { it + 1 }
                if (success != null) _success.value = success
                done()
            } catch (e: ApiException) {
                report(e)
            } finally {
                _busy.value = false
            }
        }
    }

    // ------------------------------------------------------------------ sign in

    fun loadMe() {
        viewModelScope.launch {
            _session.update { it.copy(bootError = null) }
            try {
                val me = api.call("GET", "/v1/auth/me")
                val user = me.getJSONObject("user")
                val orgs = me.getJSONArray("memberships").mapObjects { Membership(it.getString("org_id"), it.getString("org_name"), it.getString("role")) }
                currentDeviceId = me.optString("device_id", prefs.deviceId ?: "")
                val role = prefs.role ?: "contractor"
                if (role == "labour") {
                    _session.value = SessionState(Phase.SignedIn, user.getString("display_name"), user.optString("language", "en"), null, orgs, role = role)
                    return@launch
                }
                val chosen = orgs.firstOrNull { it.orgId == prefs.orgId } ?: orgs.firstOrNull()
                var access: OrgAccess? = null
                if (chosen != null) {
                    val org = api.call("GET", "/v1/orgs/${chosen.orgId}")
                    val permsJson = org.getJSONArray("my_permissions")
                    val perms = (0 until permsJson.length()).map { permsJson.getString(it) }.toSet()
                    access = OrgAccess(chosen.orgId, chosen.orgName, org.getString("my_role"), perms)
                    prefs.orgId = chosen.orgId
                }
                _session.value = SessionState(Phase.SignedIn, user.getString("display_name"), user.optString("language", "en"), access, orgs)
            } catch (e: ApiException) {
                if (e.code == "session_expired") return@launch
                _session.update { it.copy(phase = Phase.SignedIn, bootError = e.toMsg()) }
            }
        }
    }

    fun signIn(role: String, phone: String, name: String, business: String) {
        if (name.isBlank()) { showMessage(Msg.Res(R.string.err_name_missing)); return }
        if (phone.count { it.isDigit() } < 10) { showMessage(Msg.Res(R.string.err_phone)); return }
        viewModelScope.launch {
            _busy.value = true
            try {
                val label = (Build.MANUFACTURER + " " + Build.MODEL).trim().take(60)
                prefs.role = role
                prefs.phone = phone.trim()
                prefs.userName = name.trim()
                prefs.orgId = null
                api.openSignIn(role, phone.trim(), name.trim(), business.trim(), prefs.language ?: "en", label)
                loadMe()
            } catch (e: ApiException) {
                report(e)
            } finally {
                _busy.value = false
            }
        }
    }

    // ------------------------------------------------------------------ labour: own work and check in / out

    fun loadWork() {
        viewModelScope.launch {
            _work.update { it.copy(loading = true, error = null) }
            try {
                val links = api.call("GET", "/v1/me/work").getJSONArray("links").mapObjects { WorkLink.from(it) }
                _work.update { cur ->
                    val chosen = links.firstOrNull { it.orgId == cur.orgId } ?: links.firstOrNull()
                    cur.copy(links = links, orgId = chosen?.orgId, loading = false)
                }
            } catch (e: ApiException) {
                _work.update { it.copy(loading = false, error = e.toMsg()) }
            }
        }
    }

    fun selectWork(orgId: String) { _work.update { it.copy(orgId = orgId) } }

    fun setChecking(on: Boolean) { _work.update { it.copy(checking = on) } }

    fun check(kind: String, latitude: Double, longitude: Double, accuracy: Int, done: (Boolean) -> Unit = {}) {
        val org = _work.value.orgId ?: return
        viewModelScope.launch {
            _work.update { it.copy(checking = true) }
            try {
                val body = JSONObject().put("org_id", org).put("kind", kind)
                    .put("latitude", latitude).put("longitude", longitude).put("accuracy_m", accuracy)
                val res = api.call("POST", "/v1/me/checks", body)
                if (!res.optBoolean("inside")) showMessage(Msg.Res(R.string.outside_saved, listOf(res.optInt("distance_m"))))
                done(res.optBoolean("inside"))
                _version.update { it + 1 }
                loadWork()
            } catch (e: ApiException) {
                report(e)
            } finally {
                _work.update { it.copy(checking = false) }
            }
        }
    }

    fun setLanguage(lang: String) {
        prefs.language = lang
        _session.update { it.copy(language = lang) }
        if (api.signedIn.value) {
            viewModelScope.launch {
                try { api.call("PATCH", "/v1/auth/me", JSONObject().put("language", lang)) } catch (_: ApiException) { }
            }
        }
        onLanguageChanged?.invoke()
    }

    fun signOut() {
        viewModelScope.launch { api.signOut() }
    }

    fun selectOrg(id: String) {
        prefs.orgId = id
        _today.value = TodayState(istToday())
        _workers.value = WorkersState()
        _sites.value = SitesState()
        loadMe()
    }

    // ------------------------------------------------------------------ today: the attendance register

    fun loadToday() {
        if (orgId == null) return
        viewModelScope.launch {
            val s = _today.value
            _today.update { it.copy(loading = true, loadError = null) }
            try {
                val path = "${base()}/attendance?date=${s.date}" + (s.siteId?.let { "&site_id=$it" } ?: "")
                val rows = api.call("GET", path).getJSONArray("workers").mapObjects { AttendanceRow.from(it) }
                _today.update { cur ->
                    if (cur.date != s.date || cur.siteId != s.siteId) cur else {
                        // Keep marks that are still being saved (or failed to save) instead of flipping them back.
                        val local = cur.rows.associateBy { it.workerId }
                        val merged = rows.map { r ->
                            val st = cur.save[r.workerId]
                            if (st == SaveState.Saving || st == SaveState.Failed) r.copy(mark = local[r.workerId]?.mark) else r
                        }
                        cur.copy(rows = merged, loading = false)
                    }
                }
            } catch (e: ApiException) {
                _today.update { it.copy(loading = false, loadError = e.toMsg()) }
            }
        }
    }

    fun changeDate(deltaDays: Long) {
        val next = _today.value.date.plusDays(deltaDays)
        if (next.isAfter(istToday())) return
        _today.update { it.copy(date = next, rows = emptyList(), save = emptyMap()) }
        loadToday()
    }

    fun setDate(date: LocalDate) {
        if (date == _today.value.date) return
        changeDate(java.time.temporal.ChronoUnit.DAYS.between(_today.value.date, date))
    }

    fun filterSite(siteId: String?) {
        _today.update { it.copy(siteId = siteId, rows = emptyList(), save = emptyMap()) }
        loadToday()
    }

    private fun setLocal(ids: Collection<String>, mark: String?, state: SaveState) {
        _today.update { cur ->
            cur.copy(
                rows = cur.rows.map { if (it.workerId in ids) it.copy(mark = mark) else it },
                save = cur.save + ids.associateWith { state },
            )
        }
    }

    private fun setSave(ids: Collection<String>, state: SaveState) {
        _today.update { cur -> cur.copy(save = cur.save + ids.associateWith { state }) }
    }

    /** One tap on a worker's line: not marked, present, half day, absent. Saved a moment after the last tap. */
    fun tapRow(workerId: String) {
        if (!can("attendance.mark")) { showMessage(Msg.Res(R.string.err_no_permission)); return }
        val s = _today.value
        val row = s.rows.firstOrNull { it.workerId == workerId } ?: return
        if (row.locked) return
        val next = if (s.save[workerId] == SaveState.Failed) row.mark else nextMark(row.mark)
        _today.update { cur ->
            cur.copy(rows = cur.rows.map { if (it.workerId == workerId) it.copy(mark = next) else it }, save = cur.save + (workerId to SaveState.Saving))
        }
        val key = "${s.date}|$workerId"
        pendingMarks[key]?.cancel()
        pendingMarks[key] = viewModelScope.launch {
            delay(500)
            flush(s.date, listOf(workerId to next))
        }
    }

    /** Sends the worker's position once, while on shift. Quietly does nothing if it fails. */
    fun ping(body: JSONObject) {
        viewModelScope.launch {
            try {
                api.call("POST", "/v1/me/pings", body)
            } catch (_: ApiException) {
                // The shift service will try again.
            }
        }
    }

    /** Adds a worker, then sets the wage if one was typed. */
    fun addWorker(name: String, phone: String, siteId: String, dailyPaise: Long, success: String, done: () -> Unit) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            try {
                val body = JSONObject().put("full_name", name)
                if (phone.isNotBlank()) body.put("phone", phone)
                if (siteId.isNotEmpty()) body.put("site_id", siteId)
                val id = api.call("POST", "${base()}/workers", body, idempotencyKey = UUID.randomUUID().toString()).getJSONObject("worker").getString("id")
                if (dailyPaise > 0) {
                    api.call("PUT", "${base()}/workers/$id/wage", JSONObject().put("daily_paise", dailyPaise).put("ot_hour_paise", dailyPaise / 8).put("upi_id", JSONObject.NULL))
                }
                _success.value = success
                done()
            } catch (e: ApiException) {
                report(e)
            } finally {
                _version.update { it + 1 }
                loadWorkers()
                _busy.value = false
            }
        }
    }

    fun setTheme(mode: String) {
        prefs.theme = mode
        _theme.value = mode
    }

    fun clearSuccess() { _success.value = null }

    /** Sets one worker's mark; null clears it. Saved a moment after the last tap. */
    fun mark(workerId: String, status: String?) {
        if (!can("attendance.mark")) { showMessage(Msg.Res(R.string.err_no_permission)); return }
        val s = _today.value
        val row = s.rows.firstOrNull { it.workerId == workerId } ?: return
        if (row.locked) return
        setLocal(listOf(workerId), status, SaveState.Saving)
        val key = "${s.date}|$workerId"
        pendingMarks[key]?.cancel()
        pendingMarks[key] = viewModelScope.launch {
            delay(350)
            flush(s.date, listOf(workerId to status))
        }
    }

    /** Marks everyone shown, or only those not marked yet. */
    fun markEveryone(status: String?, onlyUnmarked: Boolean) {
        if (!can("attendance.mark")) { showMessage(Msg.Res(R.string.err_no_permission)); return }
        val s = _today.value
        val targets = s.rows.filter { !it.locked && (!onlyUnmarked || it.mark == null) && it.mark != status }.map { it.workerId }
        applyMarks(s.date, targets.map { it to status })
    }

    /** Gives everyone not yet marked the same mark as the day before. */
    fun copyYesterday(done: (Int) -> Unit) {
        val s = _today.value
        viewModelScope.launch {
            try {
                val rows = api.call("GET", "${base()}/attendance?date=${s.date.minusDays(1)}").getJSONArray("workers").mapObjects { AttendanceRow.from(it) }
                val before = rows.associate { it.workerId to it.mark }
                val marks = _today.value.rows.filter { !it.locked && it.mark == null && before[it.workerId] != null }.map { it.workerId to before[it.workerId] }
                if (_today.value.date == s.date) applyMarks(s.date, marks)
                done(marks.size)
            } catch (e: ApiException) {
                report(e)
            }
        }
    }

    private fun applyMarks(date: LocalDate, marks: List<Pair<String, String?>>) {
        if (marks.isEmpty()) return
        marks.groupBy { it.second }.forEach { (status, group) -> setLocal(group.map { it.first }, status, SaveState.Saving) }
        viewModelScope.launch {
            marks.chunked(100).forEach { chunk -> flush(date, chunk) }
        }
    }

    fun markAllPresent() {
        if (!can("attendance.mark")) { showMessage(Msg.Res(R.string.err_no_permission)); return }
        val s = _today.value
        val targets = s.rows.filter { it.mark == null && !it.locked }.map { it.workerId }
        if (targets.isEmpty()) return
        setLocal(targets, "present", SaveState.Saving)
        viewModelScope.launch {
            targets.chunked(100).forEach { chunk -> flush(s.date, chunk.map { it to "present" }) }
        }
    }

    /** Tries again for every mark that could not be saved (for example when the phone had no internet). */
    fun retryFailed() {
        val s = _today.value
        val failed = s.rows.filter { s.save[it.workerId] == SaveState.Failed }
        if (failed.isEmpty()) return
        setSave(failed.map { it.workerId }, SaveState.Saving)
        viewModelScope.launch {
            failed.chunked(100).forEach { chunk -> flush(s.date, chunk.map { it.workerId to it.mark }) }
        }
    }

    private suspend fun flush(date: LocalDate, marks: List<Pair<String, String?>>) {
        val ids = marks.map { it.first }
        try {
            val arr = JSONArray()
            marks.forEach { (id, m) -> arr.put(JSONObject().put("worker_id", id).put("status", m ?: "none")) }
            api.call("PUT", "${base()}/attendance/$date", JSONObject().put("marks", arr))
            if (_today.value.date == date) setSave(ids, SaveState.Saved)
        } catch (e: ApiException) {
            if (_today.value.date == date) setSave(ids, SaveState.Failed)
            report(e)
        }
    }

    // ------------------------------------------------------------------ workers

    fun loadWorkers() {
        if (orgId == null) return
        viewModelScope.launch {
            _workers.update { it.copy(loading = true, error = null) }
            try {
                val list = api.call("GET", "${base()}/workers?status=all&limit=500").getJSONArray("workers").mapObjects { Worker.from(it) }
                _workers.value = WorkersState(workers = list)
            } catch (e: ApiException) {
                _workers.update { it.copy(loading = false, error = e.toMsg()) }
            }
        }
    }

    fun saveWorker(existing: Worker?, name: String, phone: String, skill: String, notes: String, siteId: String?, active: Boolean) {
        if (name.isBlank()) { showMessage(Msg.Res(R.string.err_need_name)); return }
        viewModelScope.launch {
            _busy.value = true
            try {
                val body = JSONObject().put("full_name", name.trim())
                if (existing == null) {
                    if (phone.isNotBlank()) body.put("phone", phone.trim())
                    if (skill.isNotBlank()) body.put("skill", skill.trim())
                    if (notes.isNotBlank()) body.put("notes", notes.trim())
                    if (siteId != null) body.put("site_id", siteId)
                    api.call("POST", "${base()}/workers", body, idempotencyKey = UUID.randomUUID().toString())
                } else {
                    body.put("phone", if (phone.isBlank()) JSONObject.NULL else phone.trim())
                    body.put("skill", if (skill.isBlank()) JSONObject.NULL else skill.trim())
                    body.put("notes", if (notes.isBlank()) JSONObject.NULL else notes.trim())
                    body.put("site_id", siteId ?: JSONObject.NULL)
                    body.put("status", if (active) "active" else "inactive")
                    api.call("PATCH", "${base()}/workers/${existing.id}", body)
                }
                loadWorkers()
                loadToday()
                back()
            } catch (e: ApiException) {
                report(e)
            } finally {
                _busy.value = false
            }
        }
    }

    fun pasteWorkers(text: String, siteId: String?) {
        val entries = parseWorkerLines(text)
        if (entries.isEmpty()) return
        viewModelScope.launch {
            _busy.value = true
            try {
                var added = 0
                for (chunk in entries.chunked(100)) {
                    val arr = JSONArray()
                    chunk.forEach { arr.put(it) }
                    val body = JSONObject().put("workers", arr)
                    if (siteId != null) body.put("site_id", siteId)
                    val res = api.call("POST", "${base()}/workers/bulk", body, idempotencyKey = UUID.randomUUID().toString())
                    added += res.optInt("created", 0)
                }
                showMessage(Msg.Res(R.string.paste_added, listOf(added)))
                loadWorkers()
                loadToday()
                back()
            } catch (e: ApiException) {
                report(e)
            } finally {
                _busy.value = false
            }
        }
    }

    // ------------------------------------------------------------------ projects and sites

    fun loadSites() {
        if (orgId == null) return
        viewModelScope.launch {
            _sites.update { it.copy(loading = true, error = null) }
            try {
                val projects = api.call("GET", "${base()}/projects").getJSONArray("projects").mapObjects { Project.from(it) }
                val sites = api.call("GET", "${base()}/sites").getJSONArray("sites").mapObjects { SiteModel.from(it) }
                _sites.value = SitesState(projects, sites)
            } catch (e: ApiException) {
                _sites.update { it.copy(loading = false, error = e.toMsg()) }
            }
        }
    }

    fun saveProject(name: String, client: String, address: String) {
        if (name.isBlank()) { showMessage(Msg.Res(R.string.err_need_name)); return }
        viewModelScope.launch {
            _busy.value = true
            try {
                val body = JSONObject().put("name", name.trim())
                if (client.isNotBlank()) body.put("client_name", client.trim())
                if (address.isNotBlank()) body.put("address", address.trim())
                api.call("POST", "${base()}/projects", body, idempotencyKey = UUID.randomUUID().toString())
                loadSites()
                back()
            } catch (e: ApiException) {
                report(e)
            } finally {
                _busy.value = false
            }
        }
    }

    fun saveSite(projectId: String?, name: String, address: String, latitude: Double?, longitude: Double?, radius: Int) {
        if (projectId == null) { showMessage(Msg.Res(R.string.make_project_first)); return }
        if (name.isBlank()) { showMessage(Msg.Res(R.string.err_need_name)); return }
        if (latitude == null || longitude == null) { showMessage(Msg.Res(R.string.location_hint)); return }
        viewModelScope.launch {
            _busy.value = true
            try {
                val body = JSONObject().put("project_id", projectId).put("name", name.trim())
                    .put("latitude", latitude).put("longitude", longitude).put("radius_m", radius)
                if (address.isNotBlank()) body.put("address", address.trim())
                api.call("POST", "${base()}/sites", body, idempotencyKey = UUID.randomUUID().toString())
                loadSites()
                back()
            } catch (e: ApiException) {
                report(e)
            } finally {
                _busy.value = false
            }
        }
    }

    // ------------------------------------------------------------------ team, computer sign-in, devices

    fun loadTeam() {
        if (orgId == null || !can("members.read")) return
        viewModelScope.launch {
            _team.update { it.copy(loading = true) }
            try {
                val list = api.call("GET", "${base()}/members").getJSONArray("members").mapObjects { Member.from(it) }
                _team.update { it.copy(members = list, loading = false) }
            } catch (e: ApiException) {
                _team.update { it.copy(loading = false) }
                report(e)
            }
        }
    }

    fun createInvite(role: String) {
        viewModelScope.launch {
            _busy.value = true
            try {
                val res = api.call("POST", "${base()}/invites", JSONObject().put("role", role), idempotencyKey = UUID.randomUUID().toString())
                _team.update { it.copy(newCode = res.optString("code", null)) }
            } catch (e: ApiException) {
                report(e)
            } finally {
                _busy.value = false
            }
        }
    }

    fun clearInvite() { _team.update { it.copy(newCode = null) } }

    fun createWebCode() {
        viewModelScope.launch {
            _busy.value = true
            try {
                _webCode.value = api.call("POST", "/v1/auth/web-codes").getString("code")
            } catch (e: ApiException) {
                report(e)
            } finally {
                _busy.value = false
            }
        }
    }

    fun clearWebCode() { _webCode.value = null }

    fun loadDevices() {
        viewModelScope.launch {
            try {
                val res = api.call("GET", "/v1/auth/devices")
                currentDeviceId = res.optString("current_device_id", currentDeviceId ?: "")
                _devices.value = res.getJSONArray("devices").mapObjects { DeviceRow.from(it) }
            } catch (e: ApiException) {
                report(e)
            }
        }
    }

    fun revokeDevice(id: String) {
        viewModelScope.launch {
            try {
                api.call("DELETE", "/v1/auth/devices/$id")
                loadDevices()
            } catch (e: ApiException) {
                report(e)
            }
        }
    }
}
