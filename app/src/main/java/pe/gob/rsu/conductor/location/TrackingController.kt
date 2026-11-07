package pe.gob.rsu.conductor.location

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import pe.gob.rsu.conductor.data.model.TrackPoint
import pe.gob.rsu.conductor.data.repo.DriverRepository
import pe.gob.rsu.conductor.util.Geo

/** Cómo va el GPS durante el recorrido. */
enum class GpsStatus {
    /** Todavía no llegó ninguna lectura. */
    SEARCHING,

    /** Llegan lecturas precisas: se guardan en la ruta. */
    OK,

    /** Llegan lecturas, pero demasiado imprecisas para trazar la ruta (se marcan en el mapa y no se guardan). */
    WEAK,

    /** La ubicación del teléfono está apagada. */
    OFF,

    /** La app no puede leer la ubicación (por ejemplo, le quitaron el permiso). */
    ERROR,
}

/** Lo que muestra la pantalla del recorrido en curso. */
data class TrackSnapshot(
    val active: Boolean = false,
    val tourId: Long = 0,
    val programmingId: Long = 0,
    val title: String = "",
    val startedAtMillis: Long = 0,
    /** Perímetro de la zona (latitud, longitud) para marcarla en el mapa; vacío si la zona no está dibujada. */
    val zone: List<Pair<Double, Double>> = emptyList(),
    /** Cuándo empezó la app a seguir este recorrido (para saber cuánto lleva buscando el GPS). */
    val beganAtMillis: Long = 0,
    val trail: List<GeoPoint> = emptyList(),
    val pointsCount: Int = 0,
    val distanceM: Double = 0.0,
    val speedKmh: Double = 0.0,
    /** Último punto que entró a la ruta (lectura precisa). */
    val last: GeoPoint? = null,
    /** Última lectura del GPS, precisa o no: es la que se marca en el mapa como «mi ubicación». */
    val fix: GeoPoint? = null,
    /** Cuándo llegó esa lectura (reloj del teléfono), para avisar si se pierde la señal. */
    val fixReceivedAtMillis: Long = 0,
    val gps: GpsStatus = GpsStatus.SEARCHING,
    val uploadFailed: Boolean = false,
)

/**
 * Guarda el avance del recorrido (trayectoria, distancia, velocidad) y envía los puntos al sistema por lotes. Lo alimenta
 * el servicio de ubicación y lo observan las pantallas.
 */
class TrackingController(private val repository: DriverRepository) {
    private val _state = MutableStateFlow(TrackSnapshot())
    val state: StateFlow<TrackSnapshot> = _state.asStateFlow()

    private val pending = ArrayDeque<TrackPoint>()
    private val lock = Mutex()

    fun begin(
        tourId: Long, programmingId: Long, title: String, startedAtMillis: Long,
        zone: List<Pair<Double, Double>> = emptyList(), nowMillis: Long = System.currentTimeMillis(),
    ) {
        pending.clear()
        jumps = 0
        _state.value = TrackSnapshot(true, tourId, programmingId, title, startedAtMillis, zone, beganAtMillis = nowMillis)
    }

    /** Saltos seguidos que se ignoraron: si se repiten al comienzo, la primera lectura era la equivocada. */
    private var jumps = 0

    /**
     * Recibe una posición del GPS. Devuelve true si entró a la ruta. Toda lectura se marca en el mapa como «mi ubicación» (así el
     * conductor ve dónde cree el teléfono que está), pero a la ruta solo entran las precisas: se ignoran las que tienen mucho
     * error y los saltos imposibles (a más de [Geo.MAX_SPEED_MS] respecto del punto anterior), porque el GPS a veces entrega
     * primero una posición guardada de otro lugar. Si al comienzo del recorrido el salto se repite, se descarta esa primera
     * lectura y se sigue desde la nueva.
     */
    fun onPoint(point: GeoPoint, nowMillis: Long = System.currentTimeMillis()): Boolean {
        val s = _state.value
        if (!s.active) return false

        if ((point.accuracy ?: 0f) > MAX_ACCURACY_M) {
            _state.update { it.copy(fix = point, fixReceivedAtMillis = nowMillis, gps = GpsStatus.WEAK) }
            return false
        }

        val previous = s.last
        if (previous != null && Geo.isJump(previous.latitude, previous.longitude, previous.timeMillis, point.latitude, point.longitude, point.timeMillis)) {
            jumps++
            if (s.pointsCount > REBASE_WINDOW || jumps < REBASE_AFTER) return false

            // Es la primera lectura la que estaba mal: se empieza de nuevo desde aquí y no se envía lo anterior.
            jumps = 0
            synchronized(pending) { pending.clear() }
            _state.update {
                it.copy(
                    trail = listOf(point), pointsCount = 1, distanceM = 0.0, speedKmh = point.speedMs?.let { v -> v * 3.6 } ?: 0.0,
                    last = point, fix = point, fixReceivedAtMillis = nowMillis, gps = GpsStatus.OK,
                )
            }
            enqueue(point)
            return true
        }
        jumps = 0

        val distance = if (previous == null) 0.0 else Geo.distance(previous.latitude, previous.longitude, point.latitude, point.longitude)
        val speedKmh = point.speedMs?.let { it * 3.6 } ?: if (previous == null) 0.0 else {
            val seconds = (point.timeMillis - previous.timeMillis) / 1000.0
            if (seconds > 0) distance / seconds * 3.6 else 0.0
        }
        _state.update {
            it.copy(
                trail = s.trail + point, pointsCount = s.pointsCount + 1, distanceM = s.distanceM + distance, speedKmh = speedKmh,
                last = point, fix = point, fixReceivedAtMillis = nowMillis, gps = GpsStatus.OK,
            )
        }
        enqueue(point)
        return true
    }

    /** El servicio avisa si la ubicación del teléfono se apagó o volvió a encenderse. */
    fun setLocationEnabled(enabled: Boolean) {
        _state.update { s ->
            when {
                !enabled -> if (s.gps == GpsStatus.OFF) s else s.copy(gps = GpsStatus.OFF)
                s.gps != GpsStatus.OFF -> s
                // Volvió a encenderse: el estado depende de la última lectura que se tenga.
                s.fix == null -> s.copy(gps = GpsStatus.SEARCHING)
                (s.fix.accuracy ?: 0f) > MAX_ACCURACY_M -> s.copy(gps = GpsStatus.WEAK)
                else -> s.copy(gps = GpsStatus.OK)
            }
        }
    }

    /** El servicio avisa si la app no pudo leer la ubicación (falta el permiso o falló el sistema). */
    fun reportSourceFailure() {
        _state.update { if (it.active) it.copy(gps = GpsStatus.ERROR) else it }
    }

    private fun enqueue(point: GeoPoint) {
        synchronized(pending) {
            pending.addLast(point.toTrackPoint())
            while (pending.size > MAX_PENDING) pending.removeFirst()
        }
    }

    fun shouldFlush(): Boolean = synchronized(pending) { pending.size >= BATCH }

    /** Envía los puntos acumulados. Si falla, quedan guardados para el siguiente intento. */
    suspend fun flush(): Boolean = lock.withLock {
        val batch = synchronized(pending) { pending.toList() }
        if (batch.isEmpty()) return@withLock true
        val tourId = _state.value.tourId
        try {
            repository.sendPoints(tourId, batch)
            synchronized(pending) { repeat(batch.size.coerceAtMost(pending.size)) { pending.removeFirst() } }
            _state.update { it.copy(uploadFailed = false) }
            true
        } catch (e: Exception) {
            _state.update { it.copy(uploadFailed = true) }
            false
        }
    }

    fun end() {
        synchronized(pending) { pending.clear() }
        _state.value = TrackSnapshot()
    }

    companion object {
        const val BATCH = 6
        const val MAX_PENDING = 5_000

        /** Una lectura con más de estos metros de error no sirve para trazar la ruta. */
        const val MAX_ACCURACY_M = 100f

        /** Cuántos saltos seguidos hacen falta, al comienzo, para dar por mala la primera lectura. */
        const val REBASE_AFTER = 2

        /** «Al comienzo» = mientras el recorrido lleva este número de puntos o menos. */
        const val REBASE_WINDOW = 3
    }
}
