package app.sitetrack

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.BatteryManager
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Runs only between Check in and Check out, with a notification the whole time, so nobody is tracked without
 * knowing. Sends the position about every 30 minutes at a site, and every few minutes while travelling, so the
 * contractor's map can draw the route.
 */
class ShiftService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var callback: LocationCallback? = null
    private var moving = false

    override fun onBind(intent: Intent?): IBinder? = null

    @SuppressLint("MissingPermission")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val orgId = intent?.getStringExtra("org")
        if (orgId == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("shift", "Work shift", NotificationManager.IMPORTANCE_LOW))
        val note = NotificationCompat.Builder(this, "shift")
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle("SiteTrack: you are checked in")
            .setContentText("Your location is shared with your contractor until you check out.")
            .setOngoing(true)
            .build()
        try {
            ServiceCompat.startForeground(this, 1, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            listen(orgId, travelling = false)
        } catch (_: Exception) {
            // Without location permission there is nothing to do.
            stopSelf()
        }
        return START_REDELIVER_INTENT
    }

    @SuppressLint("MissingPermission")
    private fun listen(orgId: String, travelling: Boolean) {
        val client = LocationServices.getFusedLocationProviderClient(this)
        callback?.let { client.removeLocationUpdates(it) }
        moving = travelling
        val listener = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val l = result.lastLocation ?: return
                send(orgId, l.latitude, l.longitude, l.accuracy.toInt())
                // Faster than about 11 km/h means they are on the road.
                val onRoad = l.hasSpeed() && l.speed > 3f
                if (onRoad != moving) listen(orgId, onRoad)
            }
        }
        callback = listener
        val every = if (travelling) 3 * 60_000L else 30 * 60_000L
        val priority = if (travelling) Priority.PRIORITY_HIGH_ACCURACY else Priority.PRIORITY_BALANCED_POWER_ACCURACY
        val request = LocationRequest.Builder(priority, every).setMinUpdateIntervalMillis(if (travelling) 2 * 60_000L else 5 * 60_000L).build()
        client.requestLocationUpdates(request, listener, Looper.getMainLooper())
    }

    private fun send(orgId: String, lat: Double, lng: Double, accuracy: Int) {
        val battery = (getSystemService(Context.BATTERY_SERVICE) as BatteryManager).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val body = JSONObject().put("org_id", orgId).put("latitude", lat).put("longitude", lng).put("accuracy_m", accuracy).put("battery", battery)
        scope.launch {
            try {
                val res = (application as SiteTrackApp).api.call("POST", "/v1/me/pings", body)
                if (!res.optBoolean("tracking", true)) stopSelf()
            } catch (_: Exception) {
                // No signal: the next update will try again.
            }
        }
    }

    override fun onDestroy() {
        callback?.let { LocationServices.getFusedLocationProviderClient(this).removeLocationUpdates(it) }
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        fun start(context: Context, orgId: String) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, ShiftService::class.java).putExtra("org", orgId))
            } catch (_: Exception) {
                // Android may refuse when the app is not on screen; the next time it is opened this runs again.
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, ShiftService::class.java))
        }
    }
}
