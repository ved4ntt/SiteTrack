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
) {
    companion object {
        fun from(o: JSONObject) = AttendanceRow(
            o.getString("id"), o.getString("worker_code"), o.getString("full_name"), o.str("skill"),
            o.str("mark"), o.str("locked_at") != null, o.str("marked_by"),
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
