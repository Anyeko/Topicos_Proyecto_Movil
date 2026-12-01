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

/** Dónde está el vehículo respecto de su zona. */
enum class ZoneStatus {
    /** Todavía no se sabe: la zona no está dibujada o el vehículo aún no entró a ella (va camino a su zona). */
    UNKNOWN,

    /** Dentro de la zona (o a pocos metros de su borde). */
    INSIDE,

    /** Salió de la zona después de haber estado dentro. */
    OUTSIDE,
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
    /** Dónde está respecto de su zona y, si salió, a cuántos metros (redondeados a 10) está de su borde. */
    val zoneStatus: ZoneStatus = ZoneStatus.UNKNOWN,
    val zoneDistanceM: Int = 0,
    /** Cuántas veces salió de la zona: cada salida suma una y la pantalla avisa (vibra) una sola vez por salida. */
    val zoneAlerts: Int = 0,
    /** Recorrido en pausa (almuerzo, avería...): no se registra la ruta. */
    val paused: Boolean = false,
    val pauseReason: String? = null,
    val pausedAtMillis: Long = 0,
    /** Segundos de las pausas ya terminadas (la que está en curso se cuenta aparte, desde [pausedAtMillis]). */
    val pausedBeforeS: Long = 0,
    /** Incidencias reportadas en este recorrido. */
    val incidentsCount: Int = 0,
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

    /** Cuándo se le mandó algo al sistema por última vez (un lote de puntos o el «sigo aquí» de un vehículo detenido). */
    private var lastSentAtMillis = 0L

    /**
     * Empieza a seguir un recorrido. Si la app lo retoma (se cerró en medio del recorrido), trae lo que el servidor ya sabe:
     * si está en pausa ([pausedAtMillis]), cuánto lleva en pausa ([pausedBeforeS]) y cuántas incidencias se reportaron.
     */
    fun begin(
        tourId: Long, programmingId: Long, title: String, startedAtMillis: Long,
        zone: List<Pair<Double, Double>> = emptyList(), nowMillis: Long = System.currentTimeMillis(),
        pausedAtMillis: Long? = null, pauseReason: String? = null, pausedBeforeS: Long = 0, incidentsCount: Int = 0,
    ) {
        pending.clear()
        lastSentAtMillis = nowMillis
        jumps = 0
        insideStreak = 0
        outsideStreak = 0
        enteredZone = false
        _state.value = TrackSnapshot(
            true, tourId, programmingId, title, startedAtMillis, zone, beganAtMillis = nowMillis,
            paused = pausedAtMillis != null, pauseReason = pauseReason, pausedAtMillis = pausedAtMillis ?: 0,
            pausedBeforeS = pausedBeforeS, incidentsCount = incidentsCount,
        )
    }

    /** Saltos seguidos que se ignoraron: si se repiten al comienzo, la primera lectura era la equivocada. */
    private var jumps = 0

    /** Lecturas seguidas dentro y fuera de la zona (una sola lectura fuera no es una salida: el GPS tiembla). */
    private var insideStreak = 0
    private var outsideStreak = 0

    /** Ya estuvo dentro de la zona: solo entonces salir de ella es una salida y no «va camino a su zona». */
    private var enteredZone = false

    /** El conductor puso el recorrido en pausa (o la app lo retoma así): no se registra la ruta hasta reanudar. */
    fun pause(reason: String?, sinceMillis: Long = System.currentTimeMillis()) {
        _state.update { if (it.active) it.copy(paused = true, pauseReason = reason, pausedAtMillis = sinceMillis) else it }
    }

    /** Reanudó el recorrido: lo que duró la pausa se suma al total de pausas. */
    fun resume(addedSeconds: Long) {
        _state.update {
            if (it.active) it.copy(paused = false, pauseReason = null, pausedAtMillis = 0, pausedBeforeS = it.pausedBeforeS + addedSeconds.coerceAtLeast(0)) else it
        }
    }

    /** Se reportó una incidencia. */
    fun incidentReported() {
        _state.update { if (it.active) it.copy(incidentsCount = it.incidentsCount + 1) else it }
    }

    /** Segundos en pausa hasta [nowMillis]: las pausas ya terminadas y, si hay una en curso, lo que lleva. */
    fun pausedSeconds(s: TrackSnapshot, nowMillis: Long = System.currentTimeMillis()): Long =
        s.pausedBeforeS + if (s.paused) ((nowMillis - s.pausedAtMillis) / 1000).coerceAtLeast(0) else 0

    /**
     * Compara la posición con la zona: tras [OUTSIDE_AFTER] lecturas seguidas fuera (y habiendo estado dentro antes) el vehículo
     * «salió de la zona»; tras [INSIDE_AFTER] seguidas dentro, «volvió». Con la holgura de [Geo.ZONE_TOLERANCE_M].
     */
    private fun trackZone(point: GeoPoint) {
        val zone = _state.value.zone
        if (zone.size < 3) return

        val inside = Geo.isWithinZone(zone, point.latitude, point.longitude)
        if (inside) { insideStreak++; outsideStreak = 0 } else { outsideStreak++; insideStreak = 0 }
        if (inside && insideStreak >= INSIDE_AFTER) enteredZone = true
        val distance = if (inside) 0 else (Math.round(Geo.distanceToEdge(zone, point.latitude, point.longitude) / 10.0) * 10).toInt()

        _state.update { s ->
            when {
                inside && insideStreak >= INSIDE_AFTER && s.zoneStatus != ZoneStatus.INSIDE -> s.copy(zoneStatus = ZoneStatus.INSIDE, zoneDistanceM = 0)
                !inside && enteredZone && outsideStreak >= OUTSIDE_AFTER && s.zoneStatus != ZoneStatus.OUTSIDE ->
                    s.copy(zoneStatus = ZoneStatus.OUTSIDE, zoneDistanceM = distance, zoneAlerts = s.zoneAlerts + 1)
                !inside && s.zoneStatus == ZoneStatus.OUTSIDE -> s.copy(zoneDistanceM = distance)
                else -> s
            }
        }
    }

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

        // En pausa se sigue mostrando dónde está el vehículo, pero la ruta no avanza ni se envía nada.
        if (s.paused) {
            _state.update { it.copy(fix = point, fixReceivedAtMillis = nowMillis, gps = GpsStatus.OK) }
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
            trackZone(point)
            return true
        }
        jumps = 0

        val distance = if (previous == null) 0.0 else Geo.distance(previous.latitude, previous.longitude, point.latitude, point.longitude)

        // Vehículo detenido: el GPS «tiembla» unos metros aunque no se mueva. Se sigue marcando dónde está, pero esa lectura no se
        // suma a la ruta ni a la distancia ni se envía (ensuciaría el mapa con un garabato y la distancia con metros que no se
        // recorrieron). Se compara con el último punto de la ruta, así que un avance lento acaba registrándose al sumar el umbral.
        if (previous != null && !Geo.hasMoved(distance, point.accuracy, point.speedMs)) {
            _state.update { it.copy(fix = point, fixReceivedAtMillis = nowMillis, gps = GpsStatus.OK, speedKmh = point.speedMs?.let { v -> v * 3.6 } ?: 0.0) }
            trackZone(point)
            return false
        }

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
        trackZone(point)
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

    private fun pendingCount(): Int = synchronized(pending) { pending.size }

    /**
     * ¿Toca enviar algo al sistema? Sí cuando se juntó un lote ([BATCH]) o, si hay puntos pendientes, cuando pasaron [FLUSH_EVERY_MS]
     * desde el último envío (si no, un vehículo detenido con 2 o 3 puntos nunca llegaría al lote y el panel no lo vería). Y si no hay
     * nada nuevo (el vehículo está detenido) cada [HEARTBEAT_EVERY_MS], para decir «sigo aquí»: ver [sendDue].
     */
    fun shouldFlush(nowMillis: Long = System.currentTimeMillis()): Boolean {
        if (!_state.value.active) return false
        val queued = pendingCount()
        val sinceLastSent = nowMillis - lastSentAtMillis
        return when {
            queued >= BATCH -> true
            queued > 0 -> sinceLastSent >= FLUSH_EVERY_MS
            else -> sinceLastSent >= HEARTBEAT_EVERY_MS && canPing()
        }
    }

    /** Se puede avisar «sigo aquí»: hay una lectura confiable y el recorrido no está en pausa (la pausa ya le dice al sistema por qué no hay posiciones). */
    private fun canPing(): Boolean {
        val s = _state.value
        val fix = s.fix
        return s.active && !s.paused && fix != null && (fix.accuracy ?: 0f) <= MAX_ACCURACY_M
    }

    /**
     * Manda lo que toque: el lote pendiente o, si no hay puntos nuevos (vehículo detenido), su última lectura. El sistema no guarda esa
     * lectura si el vehículo no se movió, pero la anota como señal de la app: así el panel no da por perdido a un camión que sigue
     * reportando desde el mismo lugar (y, si es la primera, ya muestra dónde está).
     */
    suspend fun sendDue(nowMillis: Long = System.currentTimeMillis()): Boolean {
        if (!shouldFlush(nowMillis)) return true
        return if (pendingCount() > 0) flush(nowMillis) else ping(nowMillis)
    }

    private suspend fun ping(nowMillis: Long): Boolean = lock.withLock {
        val fix = _state.value.fix?.takeIf { canPing() } ?: return@withLock true
        send(_state.value.tourId, listOf(fix.toTrackPoint()), nowMillis) { }
    }

    /** Envía los puntos acumulados. Si falla, quedan guardados para el siguiente intento. */
    suspend fun flush(nowMillis: Long = System.currentTimeMillis()): Boolean = lock.withLock {
        val batch = synchronized(pending) { pending.toList() }
        if (batch.isEmpty()) return@withLock true
        send(_state.value.tourId, batch, nowMillis) {
            synchronized(pending) { repeat(batch.size.coerceAtMost(pending.size)) { pending.removeFirst() } }
        }
    }

    /** Un envío al sistema: si sale bien anota cuándo y corre [onSent]; si falla avisa y deja todo para reintentar. */
    private suspend fun send(tourId: Long, points: List<TrackPoint>, nowMillis: Long, onSent: () -> Unit): Boolean = try {
        repository.sendPoints(tourId, points)
        onSent()
        lastSentAtMillis = nowMillis
        _state.update { it.copy(uploadFailed = false) }
        true
    } catch (e: Exception) {
        _state.update { it.copy(uploadFailed = true) }
        false
    }

    fun end() {
        synchronized(pending) { pending.clear() }
        _state.value = TrackSnapshot()
    }

    companion object {
        /**
         * Segundos de las pausas ya terminadas. El sistema informa el total de pausas incluyendo la que sigue abierta (hasta ahora):
         * al retomar un recorrido en pausa hay que quitarle lo que lleva la abierta, que la app cuenta aparte desde que empezó.
         */
        fun closedPausedSeconds(reportedPausedS: Long, openPauseSinceMillis: Long?, nowMillis: Long): Long {
            val open = if (openPauseSinceMillis != null) ((nowMillis - openPauseSinceMillis) / 1000).coerceAtLeast(0) else 0
            return (reportedPausedS - open).coerceAtLeast(0)
        }

        const val BATCH = 6
        const val MAX_PENDING = 5_000

        /** Cada cuánto se envía lo pendiente aunque no llegue a un lote (el panel y los vecinos ven al camión con este retraso como máximo). */
        const val FLUSH_EVERY_MS = 10_000L

        /** Cada cuánto un vehículo detenido, sin puntos nuevos, le dice al sistema que la app sigue reportando. */
        const val HEARTBEAT_EVERY_MS = 30_000L

        /** Una lectura con más de estos metros de error no sirve para trazar la ruta. */
        const val MAX_ACCURACY_M = 100f

        /** Cuántos saltos seguidos hacen falta, al comienzo, para dar por mala la primera lectura. */
        const val REBASE_AFTER = 2

        /** «Al comienzo» = mientras el recorrido lleva este número de puntos o menos. */
        const val REBASE_WINDOW = 3

        /** Lecturas seguidas fuera de la zona (unos 15 s) para avisar que salió, y dentro (unos 10 s) para darlo por vuelto. */
        const val OUTSIDE_AFTER = 3
        const val INSIDE_AFTER = 2
    }
}
