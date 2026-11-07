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
