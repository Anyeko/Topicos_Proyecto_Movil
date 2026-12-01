package pe.gob.rsu.conductor.push

import pe.gob.rsu.conductor.alerts.Notifier

/**
 * Una notificación push que llegó de Firebase. El servidor envía solo datos (sin el bloque «notification») para que la app, esté abierta
 * o no, arme ella misma la notificación: así elige el canal, el ícono y a dónde lleva al tocarla.
 *
 * Tipos: [TRUCK_NEAR] (el camión se acerca a la casa del vecino; solo a quien lo pidió) y los avisos de la zona [TOUR_STARTED],
 * [TOUR_FINISHED] y [SCHEDULE_CHANGED] (a todos los que viven en ella).
 */
data class PushMessage(
    val type: String,
    val title: String,
    val body: String,
    val zoneId: Long?,
    val tourId: Long?,
) {
    /** «El camión se acerca» suena con prioridad alta; los avisos de la zona, con la normal. */
    val channel: String get() = if (type == TRUCK_NEAR) Notifier.CH_NEAR else Notifier.CH_ZONE

    /** Cada tipo reemplaza a su aviso anterior (no se acumulan «el camión salió» uno tras otro), pero no a los de otro tipo. */
    val notificationId: Int
        get() = when (type) {
            TRUCK_NEAR -> Notifier.ID_NEAR
            TOUR_STARTED -> Notifier.ID_TOUR_STARTED
            TOUR_FINISHED -> Notifier.ID_TOUR_FINISHED
            else -> Notifier.ID_SCHEDULE
        }

    companion object {
        const val TRUCK_NEAR = "truck_near"
        const val TOUR_STARTED = "tour_started"
        const val TOUR_FINISHED = "tour_finished"
        const val SCHEDULE_CHANGED = "schedule_changed"

        private val KNOWN = setOf(TRUCK_NEAR, TOUR_STARTED, TOUR_FINISHED, SCHEDULE_CHANGED)

        /** Lee los datos del mensaje; null si no es de un tipo conocido o le falta el título o el texto (no se muestra una notificación vacía). */
        fun parse(data: Map<String, String>): PushMessage? {
            val type = data["type"]?.trim().orEmpty()
            val title = data["title"]?.trim().orEmpty()
            val body = data["body"]?.trim().orEmpty()
            if (type !in KNOWN || title.isEmpty() || body.isEmpty()) return null
            return PushMessage(type, title, body, data["zone_id"]?.toLongOrNull(), data["tour_id"]?.toLongOrNull())
        }
    }
}
