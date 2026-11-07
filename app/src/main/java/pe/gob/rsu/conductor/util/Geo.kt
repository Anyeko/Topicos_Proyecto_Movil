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

    /** Longitud en metros de una trayectoria. */
    fun pathLength(points: List<Pair<Double, Double>>): Double =
        points.zipWithNext().sumOf { (a, b) -> distance(a.first, a.second, b.first, b.second) }
}
