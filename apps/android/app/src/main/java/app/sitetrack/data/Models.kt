package app.sitetrack.data

import org.json.JSONArray
import org.json.JSONObject

// Small helpers: the server sends plain JSON, and JSON null must not turn into the text "null".
fun JSONObject.str(name: String): String? = if (!has(name) || isNull(name)) null else getString(name)
fun JSONObject.int(name: String, default: Int = 0): Int = if (!has(name) || isNull(name)) default else optInt(name, default)
fun JSONObject.dbl(name: String): Double = if (!has(name) || isNull(name)) 0.0 else optDouble(name, 0.0)
fun JSONObject.bool(name: String): Boolean = has(name) && !isNull(name) && optBoolean(name, false)

fun <T> JSONArray.mapObjects(f: (JSONObject) -> T): List<T> = (0 until length()).map { f(getJSONObject(it)) }

data class Membership(val orgId: String, val orgName: String, val role: String)

data class Worker(
    val id: String,
    val code: String,
    val name: String,
    val phone: String?,
    val skill: String?,
    val notes: String?,
    val active: Boolean,
    val siteId: String?,
    val siteName: String?,
    val hasApp: Boolean,
) {
    companion object {
        fun from(o: JSONObject) = Worker(
            id = o.getString("id"),
            code = o.getString("worker_code"),
            name = o.getString("full_name"),
            phone = o.str("phone"),
            skill = o.str("skill"),
            notes = o.str("notes"),
            active = o.str("status") == "active",
            siteId = o.str("current_site_id"),
            siteName = o.str("site_name"),
            hasApp = o.bool("has_app"),
        )
    }
}

data class Project(val id: String, val name: String, val client: String?, val status: String, val siteCount: Int) {
    companion object {
        fun from(o: JSONObject) = Project(o.getString("id"), o.getString("name"), o.str("client_name"), o.getString("status"), o.int("site_count"))
    }
}

data class Site(
    val id: String,
    val projectId: String,
    val projectName: String,
    val name: String,
    val address: String?,
    val latitude: Double,
    val longitude: Double,
    val radiusM: Int,
    val workerCount: Int,
) {
    companion object {
        fun from(o: JSONObject) = Site(
            o.getString("id"), o.getString("project_id"), o.getString("project_name"), o.getString("name"), o.str("address"),
            o.dbl("latitude"), o.dbl("longitude"), o.int("radius_m", 150), o.int("worker_count"),
        )
    }
}

/** One line of the register for one day. `mark` is present / half / absent, or null when not marked yet. */
data class AttendanceRow(
    val workerId: String,
    val code: String,
    val name: String,
    val skill: String?,
    val mark: String?,
    val locked: Boolean,
    val markedBy: String?,
    val selfInAt: String?,
    val selfInInside: Boolean,
    val selfInDistance: Int,
    val otMinutes: Int,
    val onLeave: Boolean,
    val reportId: String?,
    val reportStatus: String?,
    val reportResolution: String?,
    val siteId: String?,
    val siteName: String?,
) {
    companion object {
        fun from(o: JSONObject) = AttendanceRow(
            o.getString("id"), o.getString("worker_code"), o.getString("full_name"), o.str("skill"),
            o.str("mark"), o.str("locked_at") != null, o.str("marked_by"),
            o.str("self_in_at"), o.int("self_in_inside") == 1, o.int("self_in_distance"),
            o.int("ot_minutes"), o.int("on_leave") > 0,
            o.str("report_id"), o.str("report_status"), o.str("report_resolution"), o.str("site_id"), o.str("site_name"),
        )
    }
}

data class Member(val id: String, val name: String, val role: String, val status: String) {
    companion object {
        fun from(o: JSONObject) = Member(o.getString("id"), o.getString("display_name"), o.getString("role"), o.getString("status"))
    }
}

data class DeviceRow(val id: String, val label: String, val platform: String) {
    companion object {
        fun from(o: JSONObject) = DeviceRow(o.getString("id"), o.getString("label"), o.getString("platform"))
    }
}

data class Check(val at: String, val inside: Boolean, val distanceM: Int) {
    companion object {
        fun from(o: JSONObject) = Check(o.getString("at"), o.bool("inside"), o.int("distance_m"))
    }
}

data class WorkDay(val date: String, val mark: String?, val checkIn: Check?, val checkOut: Check?, val reportStatus: String?, val reportResolution: String?) {
    companion object {
        fun from(o: JSONObject) = WorkDay(
            o.getString("date"), o.str("mark"),
            o.optJSONObject("in")?.let { Check.from(it) }, o.optJSONObject("out")?.let { Check.from(it) },
            o.optJSONObject("report")?.str("status"), o.optJSONObject("report")?.str("resolution"),
        )
    }
}

data class WorkSite(val name: String, val latitude: Double, val longitude: Double, val radiusM: Int, val address: String, val shiftStart: String, val shiftEnd: String)

/** One contractor this worker works for. `history` is newest first and starts with today. */
data class WorkLink(val orgId: String, val orgName: String, val workerCode: String, val workerName: String, val bossPhone: String?, val site: WorkSite?, val history: List<WorkDay>) {
    companion object {
        fun from(o: JSONObject) = WorkLink(
            o.getString("org_id"), o.getString("org_name"), o.getString("worker_code"), o.str("worker_name") ?: "", o.str("boss_phone"),
            o.optJSONObject("site")?.let {
                WorkSite(it.getString("name"), it.dbl("latitude"), it.dbl("longitude"), it.int("radius_m", 150), it.str("address") ?: "", it.str("shift_start") ?: "09:00", it.str("shift_end") ?: "18:00")
            },
            o.getJSONArray("history").mapObjects { WorkDay.from(it) },
        )
    }
}

/** What the signed-in person may do in the chosen organisation. */
data class OrgAccess(val orgId: String, val orgName: String, val role: String, val permissions: Set<String>) {
    fun can(permission: String) = permissions.contains(permission)
}

/** Turns lines such as "Ramesh Kumar, 9876543210, Mason" into worker entries. Number and work are optional. */
fun parseWorkerLines(text: String): List<JSONObject> = text.lines().map { it.trim() }.filter { it.isNotEmpty() }.map { line ->
    val parts = line.split(',', '\t', ';').map { it.trim() }
    val name = parts.first()
    val rest = parts.drop(1).filter { it.isNotEmpty() }
    val phone = rest.firstOrNull { p -> p.count { it.isDigit() } >= 10 }
    val skill = rest.firstOrNull { it != phone }
    JSONObject().apply {
        put("full_name", name)
        if (phone != null) put("phone", phone)
        if (skill != null) put("skill", skill)
    }
}

/** Tap order on the register: not marked, present, half day, absent, back to not marked. */
fun nextMark(current: String?): String? = when (current) {
    null -> "present"
    "present" -> "half"
    "half" -> "absent"
    else -> null
}
