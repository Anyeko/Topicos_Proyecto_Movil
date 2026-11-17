package pe.gob.rsu.conductor.data.repo

import kotlinx.coroutines.delay
import pe.gob.rsu.conductor.data.model.Account
import pe.gob.rsu.conductor.data.model.Citizen
import pe.gob.rsu.conductor.data.model.CitizenProgramming
import pe.gob.rsu.conductor.data.model.CitizenTourSummary
import pe.gob.rsu.conductor.data.model.FollowPoint
import pe.gob.rsu.conductor.data.model.FollowPosition
import pe.gob.rsu.conductor.data.model.MyRating
import pe.gob.rsu.conductor.data.model.PersonName
import pe.gob.rsu.conductor.data.model.RatingSummary
import pe.gob.rsu.conductor.data.model.RegisterRequest
import pe.gob.rsu.conductor.data.model.Role
import pe.gob.rsu.conductor.data.model.STATE_FINISHED
import pe.gob.rsu.conductor.data.model.STATE_PAUSED
import pe.gob.rsu.conductor.data.model.STATE_RUNNING
import pe.gob.rsu.conductor.data.model.Shift
import pe.gob.rsu.conductor.data.model.TourFollow
import pe.gob.rsu.conductor.data.model.TourRef
import pe.gob.rsu.conductor.data.model.TrackPoint
import pe.gob.rsu.conductor.data.model.Vehicle
import pe.gob.rsu.conductor.data.model.Zone
import pe.gob.rsu.conductor.data.session.SessionStore
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** Datos de ejemplo compartidos por la demostración del personal y la del ciudadano. */
object DemoData {
    val vehicles = listOf(Vehicle(1, "Camión 01", "ABC-123"), Vehicle(3, "Camión 03", "DEF-456"), Vehicle(5, "Camión 05", "GHI-789"))
    val shifts = listOf(Shift(1, "Mañana", "06:00", "14:00"), Shift(2, "Tarde", "14:00", "22:00"), Shift(3, "Noche", "22:00", "06:00"))

    // Tres zonas una al lado de la otra (la ruta simulada del GPS cae dentro de la Norte): así «Encontrar mi ubicación» elige una sola.
    val zones = listOf(
        Zone(1, "Zona Norte", "José Leonardo Ortiz · Chiclayo", DemoRoute.zoneOutline(), "Comprende los sectores A, B, C y D", 1.84),
        Zone(2, "Zona Centro", "José Leonardo Ortiz · Chiclayo", DemoRoute.zoneOutline(latShift = 0.0105), "Comprende los sectores E y F", 1.21),
        Zone(3, "Zona Sur", "José Leonardo Ortiz · Chiclayo", DemoRoute.zoneOutline(latShift = -0.0105), "Comprende los sectores G, H e I", 2.07),
    )

    val citizen = Citizen(1, "71234567", "Ana María", "Quispe Rojas", "Ana María Quispe Rojas", "ana.ciudadano@rsu.test", zones[0])

    /** Los puntos de la ruta simulada que ya «recorrió» el camión: 8 al salir y uno más cada 3 segundos. */
    fun simulatedPoints(startedAtMillis: Long, now: Long = System.currentTimeMillis()): List<TrackPoint> {
        val path = DemoRoute.path(rows = 5)
        val count = (MIN_POINTS + (now - startedAtMillis) / 3_000).coerceIn(MIN_POINTS.toLong(), path.size.toLong()).toInt()
        return path.take(count).mapIndexed { i, (lat, lng) ->
            TrackPoint(lat, lng, 6f, 7.5f, Instant.ofEpochMilli(startedAtMillis + i * 3_000L).toString())
        }
    }

    private const val MIN_POINTS = 8

    /** Un recorrido para seguirlo (con solo los puntos posteriores a [after]). */
    fun follow(
        id: Long,
        programmingId: Long,
        date: String,
        startedAt: String,
        finishedAt: String?,
        zone: Zone,
        vehicle: Vehicle,
        schedule: Shift,
        driver: String,
        assistants: List<String>,
        points: List<TrackPoint>,
        after: Long,
        paused: Boolean = false,
        distanceM: Long? = null,
        rating: RatingSummary = RatingSummary(),
    ): TourFollow {
        val all = points.mapIndexed { i, p -> FollowPoint(i + 1L, p.latitude, p.longitude, p.recordedAt) }
        val last = points.lastOrNull()
        val started = Instant.parse(startedAt).toEpochMilli()
        val end = finishedAt?.let { Instant.parse(it).toEpochMilli() }
        return TourFollow(
            id = id, programmingId = programmingId, date = date,
            state = when {
                finishedAt != null -> STATE_FINISHED
                paused -> STATE_PAUSED
                else -> STATE_RUNNING
            },
            startedAt = startedAt, finishedAt = finishedAt,
            elapsedS = ((end ?: System.currentTimeMillis()) - started) / 1000,
            zone = zone, vehicle = vehicle, schedule = schedule,
            driver = PersonName(driver), assistants = assistants.map(::PersonName),
            distanceM = distanceM,
            position = last?.let { FollowPosition(it.latitude, it.longitude, it.recordedAt, 18) },
            signalAt = last?.recordedAt,
            points = all.filter { it.id > after },
            rating = rating, canRate = finishedAt != null,
        )
    }
}

/**
 * Demostración del ciudadano sin servidor: tres zonas, las programaciones del mes de la zona elegida, un recorrido en vivo simulado
 * (el de hoy), el historial con calificaciones y la calificación propia.
 */
class DemoCitizenRepository(private val session: SessionStore) : CitizenRepository {
    private var citizen = DemoData.citizen
    private val myRatings = mutableMapOf<Long, MyRating>()
    private val appStart = System.currentTimeMillis()

    override suspend fun register(form: RegisterRequest): Account {
        delay(700)
        val zone = DemoData.zones.firstOrNull { it.id == form.zoneId } ?: throw ApiException("La zona elegida no está disponible. Elija otra.")
        citizen = Citizen(2, form.dni, form.name, form.lastname, "${form.name} ${form.lastname}", form.email.lowercase(), zone)
        val account = Account(Role.CITIZEN, citizen = citizen)
        session.save("demo-token", account)
        return account
    }

    override suspend fun zones(): List<Zone> {
        delay(300)
        return DemoData.zones
    }

    override suspend fun me(): Citizen = citizen

    override suspend fun changeZone(zoneId: Long): Citizen {
        delay(300)
        val zone = DemoData.zones.firstOrNull { it.id == zoneId } ?: throw ApiException("La zona elegida no está disponible. Elija otra.")
        citizen = citizen.copy(zone = zone)
        session.updateCitizen(citizen)
        return citizen
    }

    override suspend fun programmings(month: YearMonth): List<CitizenProgramming> {
        delay(350)
        return (1..month.lengthOfMonth()).map { month.atDay(it) }.filter { it.dayOfWeek != DayOfWeek.SUNDAY }.map(::programmingOf)
    }

    override suspend fun programming(id: Long): CitizenProgramming {
        delay(250)
        return programmingOf(LocalDate.ofEpochDay(id), detail = true)
    }

    override suspend fun tours(month: YearMonth): List<CitizenTourSummary> {
        delay(350)
        val today = LocalDate.now()
        return (1..month.lengthOfMonth()).map { month.atDay(it) }
            .filter { it.dayOfWeek != DayOfWeek.SUNDAY && it.isBefore(today) }
            .sortedDescending()
            .map { day ->
                val p = programmingOf(day)
                val start = day.atTime(p.schedule.start.take(2).toInt(), 8).atZone(ZoneId.systemDefault()).toInstant()
                val seconds = 7L * 3600 + 40 * 60
                CitizenTourSummary(
                    id = tourId(day), programmingId = p.id, date = day.toString(), startedAt = start.toString(),
                    finishedAt = start.plusSeconds(seconds).toString(), zone = p.zone, schedule = p.schedule,
                    vehicle = DemoData.vehicles[(day.toEpochDay() % 3).toInt()], distanceM = 28_000L + day.toEpochDay() % 9 * 600,
                    durationS = seconds, rating = ratingOf(tourId(day)),
                )
            }
    }

    override suspend fun follow(tourId: Long, after: Long): TourFollow {
        delay(250)
        val zone = citizen.zone ?: DemoData.zones[0]
        if (tourId == LIVE_TOUR_ID) {
            val started = appStart - 24_000
            return DemoData.follow(
                id = LIVE_TOUR_ID, programmingId = LocalDate.now().toEpochDay(), date = LocalDate.now().toString(),
                startedAt = Instant.ofEpochMilli(started).toString(), finishedAt = null, zone = zone,
                vehicle = DemoData.vehicles[0], schedule = DemoData.shifts[0], driver = "Juan Pérez",
                assistants = listOf("Carlos López", "Luis García"), points = DemoData.simulatedPoints(started), after = after,
            )
        }
        val day = LocalDate.ofEpochDay(tourId - TOUR_ID_BASE)
        val p = programmingOf(day)
        val start = day.atTime(p.schedule.start.take(2).toInt(), 8).atZone(ZoneId.systemDefault()).toInstant()
        val route = DemoRoute.path(rows = 5)
        val points = route.mapIndexed { i, (lat, lng) -> TrackPoint(lat, lng, 6f, 7.5f, start.plusSeconds(i * 300L).toString()) }
        return DemoData.follow(
            id = tourId, programmingId = p.id, date = day.toString(), startedAt = start.toString(),
            finishedAt = start.plusSeconds(7L * 3600 + 40 * 60).toString(), zone = p.zone, vehicle = DemoData.vehicles[(day.toEpochDay() % 3).toInt()],
            schedule = p.schedule, driver = "Juan Pérez", assistants = listOf("Carlos López", "Luis García"), points = points, after = after,
            distanceM = 28_000L + day.toEpochDay() % 9 * 600, rating = ratingOf(tourId),
        )
    }

    override suspend fun rate(tourId: Long, stars: Int, comment: String): RatingSummary {
        delay(500)
        if (stars !in 1..5) throw ApiException("Elija de 1 a 5 estrellas.")
        myRatings[tourId] = MyRating(stars, comment.trim().ifEmpty { null }, Instant.now().toString())
        return ratingOf(tourId)
    }

    // ---- datos de ejemplo -----------------------------------------------------------------------------------------------

    private fun tourId(day: LocalDate): Long = TOUR_ID_BASE + day.toEpochDay()

    /** La calificación de los vecinos a un recorrido (inventada pero estable) más la propia, si la hay. */
    private fun ratingOf(tourId: Long): RatingSummary {
        val seed = (tourId % 13).toInt()
        val baseCount = 40 + seed * 7
        val baseAverage = (38 + seed).coerceAtMost(50) / 10.0
        val mine = myRatings[tourId] ?: return RatingSummary(baseAverage, baseCount)
        val count = baseCount + 1
        return RatingSummary(((baseAverage * baseCount + mine.stars) / count * 10).toInt() / 10.0, count, mine)
    }

    private fun programmingOf(day: LocalDate, detail: Boolean = false): CitizenProgramming {
        val today = LocalDate.now()
        val zone = citizen.zone ?: DemoData.zones[0]
        val shift = DemoData.shifts[(day.dayOfMonth % 3)]
        val tour = when {
            day == today -> TourRef(LIVE_TOUR_ID, STATE_RUNNING, Instant.ofEpochMilli(appStart - 24_000).toString())
            day.isBefore(today) -> TourRef(tourId(day), STATE_FINISHED)
            else -> null
        }
        return CitizenProgramming(
            id = day.toEpochDay(), date = day.toString(),
            status = when {
                day.isBefore(today) -> "finalizado"
                day.dayOfMonth % 7 == 0 -> "reprogramado"
                else -> "programado"
            },
            zone = if (detail) zone else zone.copy(polygon = emptyList()),
            schedule = shift, tour = tour,
            vehicle = if (detail) DemoData.vehicles[(day.toEpochDay() % 3).toInt()] else null,
            driver = if (detail) PersonName("Juan Pérez") else null,
            assistants = if (detail) listOf(PersonName("Carlos López"), PersonName("Luis García")) else emptyList(),
        )
    }

    private companion object {
        /** El recorrido de hoy (el que se sigue en vivo). */
        const val LIVE_TOUR_ID = 9500L

        /** Los recorridos de días pasados se identifican por su fecha. */
        const val TOUR_ID_BASE = 100_000L
    }
}
