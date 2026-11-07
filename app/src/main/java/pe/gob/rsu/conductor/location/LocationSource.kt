package pe.gob.rsu.conductor.location

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.util.Log
import androidx.core.location.LocationManagerCompat
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import pe.gob.rsu.conductor.data.model.TrackPoint
import pe.gob.rsu.conductor.data.repo.DemoRoute
import java.time.Instant
import java.util.concurrent.atomic.AtomicBoolean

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

    /** ¿Está encendida la ubicación del teléfono? La fuente simulada siempre lo está. */
    fun enabled(): Boolean = true
}

/**
 * La ubicación real del teléfono. Pide las posiciones a Google Play Services (la mejor combinación de GPS, Wi-Fi y antenas); si
 * este falla o no entrega nada en [FALLBACK_AFTER_MS] —pasa en teléfonos sin los servicios de Google o con ellos mal
 * configurados—, pide también al sistema el GPS y la red directamente, así el recorrido no se queda «buscando GPS» para siempre.
 */
class DeviceLocationSource(private val context: Context) : LocationSource {
    private val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    override fun enabled(): Boolean = LocationManagerCompat.isLocationEnabled(manager)

    @SuppressLint("MissingPermission")
    override fun updates(intervalMs: Long): Flow<GeoPoint> = callbackFlow {
        val fused = LocationServices.getFusedLocationProviderClient(context)
        val fusedDelivered = AtomicBoolean(false)
        val platformOn = AtomicBoolean(false)

        val platformListener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                trySend(location.toGeoPoint())
            }

            // Las tres siguientes solo hacen falta en Android 10 o anterior, donde no tienen implementación por defecto.
            @Deprecated("Ya no se usa desde Android 10.")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
            override fun onProviderEnabled(provider: String) = Unit
            override fun onProviderDisabled(provider: String) = Unit
        }

        fun startPlatform() {
            if (!platformOn.compareAndSet(false, true)) return
            Log.i(TAG, "Se piden también el GPS y la red directamente al sistema")
            for (provider in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
                try {
                    if (manager.isProviderEnabled(provider)) {
                        manager.requestLocationUpdates(provider, intervalMs, 0f, platformListener, Looper.getMainLooper())
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "No se pudo pedir la ubicación de «$provider»: ${e.message}")
                }
            }
        }

        fun stopPlatform() {
            if (platformOn.compareAndSet(true, false)) manager.removeUpdates(platformListener)
        }

        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                // Google Play Services funciona: ya no hace falta pedirle nada al sistema.
                if (fusedDelivered.compareAndSet(false, true)) {
                    Log.i(TAG, "Google Play Services entrega posiciones (±${result.lastLocation?.accuracy ?: -1f} m)")
                    stopPlatform()
                }
                for (location in result.locations) trySend(location.toGeoPoint())
            }
        }

        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, intervalMs)
            .setMinUpdateIntervalMillis(intervalMs)
            .setMinUpdateDistanceMeters(0f)
            .build()

        try {
            fused.requestLocationUpdates(request, callback, Looper.getMainLooper())
                .addOnFailureListener { e ->
                    Log.w(TAG, "Google Play Services rechazó la solicitud de ubicación: ${e.message}")
                    startPlatform()
                }
        } catch (e: SecurityException) {
            // Sin permiso de ubicación no hay nada que hacer: lo sabe quien recoge el flujo.
            close(e)
        }

        launch(Dispatchers.Main) {
            delay(FALLBACK_AFTER_MS)
            if (!fusedDelivered.get()) startPlatform()
        }

        awaitClose {
            fused.removeLocationUpdates(callback)
            stopPlatform()
        }
    }

    private fun Location.toGeoPoint() = GeoPoint(
        latitude, longitude,
        if (hasAccuracy()) accuracy else null,
        if (hasSpeed()) speed else null,
        time,
    )

    private companion object {
        const val TAG = "RsuGps"

        /** Si Google Play Services no entrega nada en este tiempo, se usan también el GPS y la red del sistema. */
        const val FALLBACK_AFTER_MS = 10_000L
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
