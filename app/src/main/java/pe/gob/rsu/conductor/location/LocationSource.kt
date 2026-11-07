package pe.gob.rsu.conductor.location

import android.annotation.SuppressLint
import android.content.Context
import android.os.Looper
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flow
import pe.gob.rsu.conductor.data.model.TrackPoint
import pe.gob.rsu.conductor.data.repo.DemoRoute
import java.time.Instant

/** Una posición del vehículo. */
data class GeoPoint(
    val latitude: Double,
    val longitude: Double,
    val accuracy: Float? = null,
    val speedMs: Float? = null,
    val timeMillis: Long = System.currentTimeMillis(),
) {
    fun toTrackPoint() = TrackPoint(latitude, longitude, accuracy, speedMs, Instant.ofEpochMilli(timeMillis).toString())
}

/** De dónde salen las posiciones: el GPS del teléfono o una trayectoria simulada (modo demostración). */
interface LocationSource {
    fun updates(intervalMs: Long): Flow<GeoPoint>
}

class FusedLocationSource(private val context: Context) : LocationSource {
    @SuppressLint("MissingPermission")
    override fun updates(intervalMs: Long): Flow<GeoPoint> = callbackFlow {
        val client = LocationServices.getFusedLocationProviderClient(context)
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, intervalMs)
            .setMinUpdateIntervalMillis(intervalMs)
            .setMinUpdateDistanceMeters(0f)
            .build()
        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                for (location in result.locations) {
                    trySend(
                        GeoPoint(
                            location.latitude, location.longitude,
                            if (location.hasAccuracy()) location.accuracy else null,
                            if (location.hasSpeed()) location.speed else null,
                            location.time,
                        ),
                    )
                }
            }
        }
        client.requestLocationUpdates(request, callback, Looper.getMainLooper())
        awaitClose { client.removeLocationUpdates(callback) }
    }
}

class SimulatedLocationSource : LocationSource {
    override fun updates(intervalMs: Long): Flow<GeoPoint> = flow {
        val route = DemoRoute.path(rows = 6)
        var i = 0
        while (true) {
            val (lat, lng) = route[i % route.size]
            emit(GeoPoint(lat, lng, 5f, 8f, System.currentTimeMillis()))
            i++
            delay(intervalMs)
        }
    }
}
