package pe.gob.rsu.conductor.alerts

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * El aviso «avísame cuando el camión se acerque». La distancia se elige en METROS y es en línea recta: ni la app ni el servidor conocen
 * las calles. El servidor compara la casa del vecino con cada posición del camión y avisa UNA vez, solo cuando el camión está a esa
 * distancia o menos Y se está acercando (si pasa por una calle paralela y se aleja, no avisa).
 *
 * A la casa se le quita precisión antes de enviarla ([roundHome]): el servidor solo guarda una ubicación aproximada, de unos 100 m,
 * y por eso la distancia más corta que se ofrece es de 200 m.
 */
object Proximity {
    /** Las distancias que se pueden elegir, en metros (las mismas que acepta el servidor). */
    val OPTIONS_M = listOf(200, 300, 500, 1000)

    /** La distancia que aparece elegida al empezar. */
    const val DEFAULT_M = 300

    /** Con 3 decimales la casa sale del teléfono con unos 110 m de margen. */
    private const val HOME_SCALE = 1_000.0

    /** La casa con menos precisión: es lo único que se envía al servidor (la ubicación exacta se queda en el teléfono). */
    fun roundHome(value: Double): Double = Math.round(value * HOME_SCALE) / HOME_SCALE

    /** «300 m», «1 km». */
    fun label(meters: Int): String = if (meters >= 1000 && meters % 1000 == 0) "${meters / 1000} km" else "$meters m"
}

/** Cuándo recordar que hay que sacar la basura. */
enum class ReminderLead(val key: String, val label: String) {
    OFF("off", "Sin recordatorio"),
    NIGHT_BEFORE("night", "La noche anterior (8:00 p. m.)"),
    TWO_HOURS("2h", "2 horas antes del turno");

    companion object {
        fun of(key: String?): ReminderLead = entries.firstOrNull { it.key == key } ?: OFF
    }
}

/** Un día en que el camión puede pasar por la zona y la hora en que empieza su turno. */
data class UpcomingPickup(val date: LocalDate, val start: LocalTime) {
    /** Se guarda como «2026-12-01|06:00». */
    fun encode(): String = "$date|$start"

    companion object {
        fun decode(text: String): UpcomingPickup? = runCatching {
            val (date, start) = text.split('|')
            UpcomingPickup(LocalDate.parse(date), LocalTime.parse(start))
        }.getOrNull()
    }
}

/** Calcula cuándo suena el recordatorio y qué dice. Todo en la hora de Lima, que es la del turno. */
object ReminderPlanner {
    val ZONE: ZoneId = ZoneId.of("America/Lima")

    /** Hora de la noche en que llega el recordatorio «la noche anterior». */
    const val NIGHT_HOUR = 20

    fun reminderAt(pickup: UpcomingPickup, lead: ReminderLead): ZonedDateTime? = when (lead) {
        ReminderLead.OFF -> null
        ReminderLead.NIGHT_BEFORE -> pickup.date.minusDays(1).atTime(NIGHT_HOUR, 0).atZone(ZONE)
        ReminderLead.TWO_HOURS -> pickup.date.atTime(pickup.start).minusHours(2).atZone(ZONE)
    }

    /** El próximo recordatorio posterior a [now] (el más cercano de todos los días que vienen), con el día al que corresponde. */
    fun next(pickups: List<UpcomingPickup>, lead: ReminderLead, now: ZonedDateTime): Pair<UpcomingPickup, ZonedDateTime>? =
        pickups.mapNotNull { pickup -> reminderAt(pickup, lead)?.let { pickup to it } }
            .filter { it.second.isAfter(now) }
            .minByOrNull { it.second }

    fun message(pickup: UpcomingPickup, lead: ReminderLead): String {
        val from = "%02d:%02d".format(pickup.start.hour, pickup.start.minute)
        return when (lead) {
            ReminderLead.NIGHT_BEFORE -> "Mañana pasa el camión por su zona (desde las $from). Saque la basura esta noche."
            ReminderLead.TWO_HOURS -> "Hoy el camión pasa por su zona desde las $from. Es hora de sacar la basura."
            ReminderLead.OFF -> ""
        }
    }
}

/** La cuadrícula de un mes para el calendario de la zona: empieza en lunes y las casillas vacías antes del día 1 son null. */
object MonthGrid {
    fun cells(month: java.time.YearMonth): List<LocalDate?> {
        val first = month.atDay(1)
        val blanks = first.dayOfWeek.value - 1 // lunes = 1
        return List(blanks) { null } + (1..month.lengthOfMonth()).map { month.atDay(it) }
    }

    /** Las casillas en filas de siete (la última se completa con vacías). */
    fun weeks(month: java.time.YearMonth): List<List<LocalDate?>> =
        cells(month).chunked(7).map { week -> week + List(7 - week.size) { null } }
}
