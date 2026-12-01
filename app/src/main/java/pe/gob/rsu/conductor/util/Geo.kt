package pe.gob.rsu.conductor.util

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

object Geo {
    private const val EARTH_RADIUS_M = 6_371_000.0

    /** Distancia en metros entre dos coordenadas (fórmula de haversine). */
    fun distance(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val a = sin(dLat / 2).pow(2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLng / 2).pow(2)
        return 2 * EARTH_RADIUS_M * asin(sqrt(a))
    }

    /** Velocidad que un camión recolector no puede superar: 45 m/s (162 km/h). Es la misma regla que aplica el sistema. */
    const val MAX_SPEED_MS = 45.0

    /** Hasta esta distancia un tramo nunca es un salto (el GPS «tiembla» unos metros aun parado). */
    const val JITTER_M = 100.0

    /** ¿Es imposible ir de un punto al otro en el tiempo que pasó entre los dos? Sirve para descartar lecturas erróneas del GPS. */
    fun isJump(lat1: Double, lng1: Double, millis1: Long, lat2: Double, lng2: Double, millis2: Long): Boolean {
        val meters = distance(lat1, lng1, lat2, lng2)
        val seconds = maxOf((millis2 - millis1) / 1000.0, 0.001)
        return meters > JITTER_M && meters / seconds > MAX_SPEED_MS
    }

    /** Lo mínimo que debe alejarse el vehículo del último punto de la ruta para registrar otro (sin dato de precisión). */
    const val MIN_MOVE_M = 3.0

    /**
     * Un teléfono parado «camina» varios metros alrededor de su posición real (5 a 15 m en la calle) y cada lectura cae a una distancia
     * distinta de la anterior, así que con un umbral fijo casi todas parecían movimiento. El umbral crece con el error que declara la
     * propia lectura: dos lecturas con error «a» se separan más de 2,5·a en menos del 5 % de los casos. Es la misma regla del servidor
     * (`RouteMetrics`): lo que la app no registra, el servidor tampoco lo habría guardado.
     */
    const val ACCURACY_FACTOR = 2.5

    /** Tope de ese umbral: con un error enorme igual hay que registrar que el camión avanza. */
    const val MAX_THRESHOLD_M = 30.0

    /**
     * Velocidad (m/s, unos 1,8 km/h) bajo la cual la lectura dice que el vehículo está detenido: el teléfono la mide con el efecto
     * Doppler del GPS, mucho más fiable que la posición, y parado marca casi 0 aunque la posición «tiemble»...
     */
    const val STOP_SPEED_MS = 0.5

    /** ...salvo que la posición esté a más de esta distancia del último punto (un salto tan grande no es ruido). */
    const val STOP_MAX_JUMP_M = 50.0

    /** Cuánto debe alejarse una lectura del último punto de la ruta para contar como movimiento, según el error que declara. */
    fun moveThreshold(accuracyM: Float?): Double =
        maxOf(MIN_MOVE_M, minOf((accuracyM ?: 0f) * ACCURACY_FACTOR, MAX_THRESHOLD_M))

    /** ¿Esa distancia desde el último punto de la ruta es movimiento real y no el «temblor» del GPS con el vehículo detenido? */
    fun hasMoved(meters: Double, accuracyM: Float?, speedMs: Float?): Boolean {
        if (meters <= moveThreshold(accuracyM)) return false
        return !(speedMs != null && speedMs < STOP_SPEED_MS && meters < STOP_MAX_JUMP_M)
    }

    /**
     * Holgura en metros alrededor del borde de la zona: el perímetro se dibuja a mano y el GPS tiene su error. Es la misma que usa
     * el servidor (`ZoneCoverage::TOLERANCE_M`) para calcular cuánto del recorrido se hizo dentro de la zona.
     */
    const val ZONE_TOLERANCE_M = 50.0

    /** ¿El punto (lat, lng) está dentro del polígono (lista de pares latitud-longitud)? Trazado de rayos. */
    fun contains(polygon: List<Pair<Double, Double>>, lat: Double, lng: Double): Boolean {
        var inside = false
        var j = polygon.size - 1
        for (i in polygon.indices) {
            val (yi, xi) = polygon[i]
            val (yj, xj) = polygon[j]
            val dy = yj - yi
            if (((yi > lat) != (yj > lat)) && (lng < (xj - xi) * (lat - yi) / (if (dy != 0.0) dy else 1e-12) + xi)) inside = !inside
            j = i
        }
        return inside
    }

    /** Distancia en metros del punto al borde más cercano del polígono (dentro o fuera); infinita si no hay un borde. */
    fun distanceToEdge(polygon: List<Pair<Double, Double>>, lat: Double, lng: Double): Double {
        if (polygon.size < 2) return Double.POSITIVE_INFINITY
        val lat0 = Math.toRadians(polygon.sumOf { it.first } / polygon.size)
        fun x(longitude: Double) = Math.toRadians(longitude) * EARTH_RADIUS_M * cos(lat0)
        fun y(latitude: Double) = Math.toRadians(latitude) * EARTH_RADIUS_M

        val px = x(lng)
        val py = y(lat)
        var best = Double.POSITIVE_INFINITY
        for (i in polygon.indices) {
            val a = polygon[i]
            val b = polygon[(i + 1) % polygon.size]
            val ax = x(a.second)
            val ay = y(a.first)
            val dx = x(b.second) - ax
            val dy = y(b.first) - ay
            val length2 = dx * dx + dy * dy
            val t = if (length2 > 0) (((px - ax) * dx + (py - ay) * dy) / length2).coerceIn(0.0, 1.0) else 0.0
            best = minOf(best, kotlin.math.hypot(px - (ax + t * dx), py - (ay + t * dy)))
        }
        return best
    }

    /** ¿Está dentro de la zona o a lo sumo a [toleranceM] de su borde? Una zona sin dibujar (menos de 3 puntos) no se puede medir. */
    fun isWithinZone(polygon: List<Pair<Double, Double>>, lat: Double, lng: Double, toleranceM: Double = ZONE_TOLERANCE_M): Boolean =
        polygon.size < 3 || contains(polygon, lat, lng) || distanceToEdge(polygon, lat, lng) <= toleranceM

    /** Porcentaje (0 a 100) de los puntos que están dentro de la zona; null si la zona no está dibujada o no hay puntos. */
    fun insidePercent(polygon: List<Pair<Double, Double>>, points: List<Pair<Double, Double>>): Int? {
        if (polygon.size < 3 || points.isEmpty()) return null
        val inside = points.count { isWithinZone(polygon, it.first, it.second) }
        return Math.round(100.0 * inside / points.size).toInt()
    }

    /** Longitud en metros de una trayectoria. */
    fun pathLength(points: List<Pair<Double, Double>>): Double =
        points.zipWithNext().sumOf { (a, b) -> distance(a.first, a.second, b.first, b.second) }
}
