package pe.gob.rsu.conductor.util

import pe.gob.rsu.conductor.data.model.FollowPoint
import pe.gob.rsu.conductor.data.model.Zone

/** Averigua en qué zona de recolección está una ubicación (el vecino que se registra desde su casa no tiene que buscarla en una lista). */
object ZoneFinder {
    /**
     * La zona que contiene el punto o, si ninguna lo contiene, la más cercana a lo sumo a [Geo.ZONE_TOLERANCE_M] de su borde (el
     * perímetro se dibuja a mano y el GPS tiene su error; es la misma holgura que usa el sistema para medir el recorrido). Una
     * zona sin dibujar (menos de 3 puntos) no se puede ubicar. Si el punto cae en dos zonas que se tocan, gana la primera.
     */
    fun find(zones: List<Zone>, lat: Double, lng: Double): Zone? {
        val drawn = zones.filter { it.outline.size >= 3 }
        drawn.firstOrNull { Geo.contains(it.outline, lat, lng) }?.let { return it }

        return drawn.map { it to Geo.distanceToEdge(it.outline, lat, lng) }
            .filter { (_, meters) -> meters <= Geo.ZONE_TOLERANCE_M }
            .minByOrNull { (_, meters) -> meters }?.first
    }
}

/** Suma los puntos que llegan en cada consulta del recorrido a los que la app ya tiene. */
object FollowMerge {
    /** Los puntos nuevos se agregan sin repetir los que ya estaban (por su número) y todos quedan en el orden en que se capturaron. */
    fun merge(current: List<FollowPoint>, incoming: List<FollowPoint>): List<FollowPoint> {
        if (incoming.isEmpty()) return current

        val byId = LinkedHashMap<Long, FollowPoint>()
        current.forEach { byId[it.id] = it }
        incoming.forEach { byId[it.id] = it }

        // Un lote que llega tarde puede traer puntos anteriores a otros que ya estaban: se ordena por el instante de captura.
        return byId.values.map { it to Fmt.millis(it.recordedAt) }
            .sortedWith(compareBy({ it.second }, { it.first.id }))
            .map { it.first }
    }

    /** El número del último punto que se tiene: con él se piden solo los nuevos (0 si no se tiene ninguno). */
    fun lastId(points: List<FollowPoint>): Long = points.maxOfOrNull { it.id } ?: 0L
}
