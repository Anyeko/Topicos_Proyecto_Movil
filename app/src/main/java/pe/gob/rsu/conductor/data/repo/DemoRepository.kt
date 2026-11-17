package pe.gob.rsu.conductor.data.repo

import kotlinx.coroutines.delay
import pe.gob.rsu.conductor.data.model.Account
import pe.gob.rsu.conductor.data.model.CrewMember
import pe.gob.rsu.conductor.data.model.Driver
import pe.gob.rsu.conductor.data.model.HistoryResponse
import pe.gob.rsu.conductor.data.model.HistorySummary
import pe.gob.rsu.conductor.data.model.Incident
import pe.gob.rsu.conductor.data.model.IncidentDraft
import pe.gob.rsu.conductor.data.model.IncidentType
import pe.gob.rsu.conductor.data.model.PauseInfo
import pe.gob.rsu.conductor.data.model.PauseReason
import pe.gob.rsu.conductor.data.model.Presence
import pe.gob.rsu.conductor.data.model.Programming
import pe.gob.rsu.conductor.data.model.Role
import pe.gob.rsu.conductor.data.model.Shift
import pe.gob.rsu.conductor.data.model.TrackPoint
import pe.gob.rsu.conductor.data.model.Tour
import pe.gob.rsu.conductor.data.model.TourDetail
import pe.gob.rsu.conductor.data.model.TourFollow
import pe.gob.rsu.conductor.data.model.TourSummary
import pe.gob.rsu.conductor.data.model.Vehicle
import pe.gob.rsu.conductor.data.model.Zone
import pe.gob.rsu.conductor.data.session.SessionStore
import pe.gob.rsu.conductor.util.Fmt
import pe.gob.rsu.conductor.util.Geo
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.YearMonth
import java.time.ZoneId

/**
 * Datos de demostración para probar la app sin el servidor (se activa con demoMode=true en local.properties).
 * Imita el comportamiento del sistema: el último ayudante marca asistencia después de la primera consulta, el
 * recorrido guarda los puntos que envía la app y al finalizar queda en el historial.
 */
class DemoRepository(private val session: SessionStore) : DriverRepository {

    private val driver = Driver(1, "Juan", "Pérez", "Juan Pérez", "12345678", "juan.perez@rsu.test", "987654321", "Q12345678")

    /** El ayudante de demostración: entra con un correo que diga «ayudante» (o con el de Carlos o Luis). */
    private val assistant = Driver(2, "Carlos", "López", "Carlos López", "87654321", "carlos.lopez@rsu.test", "987000111", null)
    private val zones = DemoData.zones
    private val vehicles = DemoData.vehicles
    private val shifts = DemoData.shifts

    /** Instante de la primera consulta del día; el último ayudante «marca asistencia» pasado cierto tiempo. */
    private var firstTodayAt = 0L
    private var active: Tour? = null
    private var finished: Tour? = null
    private var nextTourId = 500L
    private val sentPoints = mutableMapOf<Long, MutableList<TrackPoint>>()
    private val tours = mutableListOf<TourDetail>()
    private val incidentLog = mutableMapOf<Long, MutableList<Incident>>()
    private val pauseLog = mutableMapOf<Long, MutableList<PauseInfo>>()
    private val reportedUuids = mutableMapOf<String, Incident>()
    private var nextIncidentId = 700L

    init {
        seedHistory()
    }

    override suspend fun login(email: String, password: String): Account {
        delay(700)
        if (email.isBlank() || password.isBlank()) throw ApiException("Ingrese su correo y su contraseña.")
        if (!email.contains('@')) throw ApiException("El correo no es válido.")
        val lower = email.lowercase()
        // En la demostración el tipo de cuenta lo da el correo: «ciudadano» o «vecino» entra como vecino, «ayudante» como ayudante.
        val account = when {
            "ciudadan" in lower || "vecino" in lower -> Account(Role.CITIZEN, citizen = DemoData.citizen)
            "ayudante" in lower || "carlos" in lower || "luis" in lower -> Account(Role.ASSISTANT, driver = assistant)
            else -> Account(Role.DRIVER, driver = driver)
        }
        session.save("demo-token", account)
        return account
    }

    override suspend fun logout() {
        session.clear()
    }

    /** El ayudante ve la misma programación, pero «tú» es él y nunca puede iniciarla. */
    private fun forViewer(p: Programming): Programming {
        if (session.role != Role.ASSISTANT) return p
        return p.copy(
            crew = p.crew.map { it.copy(you = it.id == assistant.id) },
            canStart = false,
            blockedReason = if (p.canStart) "Solo el conductor inicia el recorrido." else p.blockedReason,
        )
    }

    /** El recorrido en vivo (o el de hoy ya terminado) para seguirlo sin manejarlo. */
    override suspend fun track(tourId: Long, after: Long): TourFollow {
        delay(250)
        val tour = active?.takeIf { it.id == tourId } ?: finished?.takeIf { it.id == tourId }
            ?: throw ApiException("No se encontró lo que busca.")
        val programming = todayProgramming()
        val points = sentPoints[tourId].orEmpty().ifEmpty { DemoData.simulatedPoints(Fmt.millis(tour.startedAt)) }
        return DemoData.follow(
            id = tour.id, programmingId = programming.id, date = programming.date, startedAt = tour.startedAt, finishedAt = tour.finishedAt,
            zone = programming.zone, vehicle = programming.vehicle, schedule = programming.schedule,
            driver = "Juan Pérez", assistants = listOf("Carlos López", "Luis García"), points = points, after = after,
            paused = tour.isPaused, distanceM = tour.distanceM.takeIf { tour.finishedAt != null },
        )
    }

    override suspend fun upcoming(): List<Programming> {
        delay(400)
        val today = LocalDate.now()
        val plan = listOf(
            Triple(2, 1, "programado"), Triple(3, 1, "programado"), Triple(7, 2, "reprogramado"),
            Triple(8, 0, "programado"), Triple(10, 1, "programado"), Triple(14, 2, "programado"),
        )
        val list = mutableListOf<Programming>()
        if (finished == null) list += todayProgramming()
        plan.forEachIndexed { i, (offset, zoneIdx, status) ->
            val day = today.plusDays(offset.toLong())
            if (day.dayOfWeek == DayOfWeek.SUNDAY) return@forEachIndexed
            list += Programming(
                id = 9100L + i, date = day.toString(), status = status, zone = zones[zoneIdx % zones.size],
                vehicle = vehicles[zoneIdx % vehicles.size], schedule = shifts[zoneIdx % shifts.size],
                crew = crew(luisPresent = false, withPresence = false),
            )
        }
        return list.map(::forViewer)
    }

    override suspend fun today(): Programming? {
        delay(350)
        if (firstTodayAt == 0L) firstTodayAt = System.currentTimeMillis()
        return forViewer(todayProgramming())
    }

    override suspend fun startTour(programmingId: Long): Tour {
        delay(500)
        val current = todayProgramming()
        if (!current.canStart) throw ApiException(current.blockedReason ?: "No se puede iniciar el recorrido.")
        val tour = Tour(nextTourId++, current.id, Instant.now().toString())
        active = tour
        sentPoints[tour.id] = mutableListOf()
        return tour
    }

    override suspend fun sendPoints(tourId: Long, points: List<TrackPoint>) {
        delay(120)
        sentPoints.getOrPut(tourId) { mutableListOf() }.addAll(points)
    }

    override suspend fun pauseTour(tourId: Long, reason: PauseReason): Tour {
        delay(300)
        val tour = active?.takeIf { it.id == tourId } ?: throw ApiException("Este recorrido ya no está en curso.")
        if (tour.pausedAt != null) return tour // ya estaba en pausa: la misma
        return tour.copy(pausedAt = Instant.now().toString(), pauseReason = reason.key).also { active = it }
    }

    override suspend fun resumeTour(tourId: Long): Tour {
        delay(300)
        val tour = active?.takeIf { it.id == tourId } ?: throw ApiException("Este recorrido ya no está en curso.")
        return closePause(tour).also { active = it }
    }

    override suspend fun reportIncident(tourId: Long, draft: IncidentDraft): Incident {
        delay(700)
        val tour = active?.takeIf { it.id == tourId } ?: throw ApiException("Este recorrido ya no está en curso.")
        reportedUuids[draft.clientUuid]?.let { return it } // un reintento no la duplica
        val incident = Incident(
            id = nextIncidentId++, type = draft.type.key, typeLabel = draft.type.label, note = draft.note.trim().ifEmpty { null },
            latitude = draft.latitude, longitude = draft.longitude, reportedAt = draft.reportedAt, hasPhoto = draft.photo != null,
        )
        reportedUuids[draft.clientUuid] = incident
        incidentLog.getOrPut(tourId) { mutableListOf() } += incident
        active = tour.copy(incidentsCount = tour.incidentsCount + 1)
        return incident
    }

    /** Cierra la pausa en curso y suma lo que duró al total de pausas. */
    private fun closePause(tour: Tour): Tour {
        val since = tour.pausedAt ?: return tour
        val now = Instant.now()
        val seconds = (now.epochSecond - Instant.parse(since).epochSecond).coerceAtLeast(0)
        pauseLog.getOrPut(tour.id) { mutableListOf() } += PauseInfo(
            tour.pauseReason ?: PauseReason.OTHER.key, PauseReason.labelOf(tour.pauseReason), since, now.toString(), seconds,
        )
        return tour.copy(pausedAt = null, pauseReason = null, pausedS = tour.pausedS + seconds)
    }

    override suspend fun finishTour(tourId: Long, observation: String): Tour {
        delay(600)
        val running = active?.takeIf { it.id == tourId } ?: throw ApiException("Este recorrido ya no está en curso.")
        val tour = closePause(running)
        val points = sentPoints[tourId].orEmpty()
        val distance = Geo.pathLength(points.map { it.latitude to it.longitude }).toLong()
        val done = tour.copy(finishedAt = Instant.now().toString(), observation = observation, distanceM = distance)
        val programming = todayProgramming()
        val durationS = Instant.parse(done.finishedAt).epochSecond - Instant.parse(done.startedAt).epochSecond
        tours.add(
            0,
            TourDetail(
                id = done.id, programmingId = done.programmingId, date = LocalDate.now().toString(), startedAt = done.startedAt,
                finishedAt = done.finishedAt, zone = programming.zone, vehicle = programming.vehicle, schedule = programming.schedule,
                crew = programming.crew, observation = observation, distanceM = distance, durationS = durationS, points = points,
                pausedS = done.pausedS, movingS = (durationS - done.pausedS).coerceAtLeast(0),
                insideZonePct = Geo.insidePercent(programming.zone.outline, points.map { it.latitude to it.longitude }),
                pauses = pauseLog[tourId].orEmpty(), incidents = incidentLog[tourId].orEmpty(),
            ),
        )
        active = null
        finished = done
        return done
    }

    override suspend fun history(month: YearMonth): HistoryResponse {
        delay(350)
        val inMonth = tours.filter { YearMonth.from(it.localDate) == month }.sortedByDescending { it.startedAt }
        val data = inMonth.map {
            TourSummary(
                it.id, it.programmingId, it.date, it.startedAt, it.finishedAt ?: it.startedAt, it.zone, it.vehicle,
                it.distanceM, it.durationS,
            )
        }
        return HistoryResponse(data, HistorySummary(data.size, data.sumOf { it.durationS }, data.sumOf { it.distanceM }))
    }

    override suspend fun tourDetail(tourId: Long): TourDetail {
        delay(300)
        return tours.firstOrNull { it.id == tourId } ?: throw ApiException("No se encontró el recorrido.")
    }

    // ---- datos de ejemplo ---------------------------------------------------------------------------------------

    private fun crew(luisPresent: Boolean, withPresence: Boolean = true): List<CrewMember> = listOf(
        CrewMember(1, "Juan Pérez", "driver", true, if (withPresence) Presence("in", "05:48") else Presence()),
        CrewMember(2, "Carlos López", "assistant", false, if (withPresence) Presence("in", "05:52") else Presence()),
        CrewMember(3, "Luis García", "assistant", false, if (withPresence && luisPresent) Presence("in", "05:55") else Presence()),
    )

    private fun todayProgramming(): Programming {
        val tour = finished ?: active
        // El último ayudante marca asistencia ~20 s después de la primera consulta (así se ve el botón bloqueado y luego habilitado).
        val waited = firstTodayAt != 0L && System.currentTimeMillis() - firstTodayAt >= 20_000
        val crew = crew(luisPresent = waited || tour != null)
        val all = crew.all { it.present }
        val blocked = when {
            finished != null -> "El recorrido de hoy ya fue finalizado."
            active != null -> "Ya hay un recorrido en curso."
            !all -> "Falta marcar asistencia: " + crew.filter { !it.present }.joinToString(", ") { it.name }
            else -> null
        }
        return Programming(
            id = 9001, date = LocalDate.now().toString(), status = if (finished != null) "finalizado" else "programado",
            zone = zones[0], vehicle = vehicles[0], schedule = shifts[0], crew = crew, allPresent = all,
            canStart = all && tour == null, blockedReason = blocked, tour = tour,
        )
    }

    private fun seedHistory() {
        val today = LocalDate.now()
        val zoneAt = listOf(0, 1, 2, 0, 1, 2)
        var id = 100L
        for (back in 1..40) {
            val day = today.minusDays(back.toLong())
            if (day.dayOfWeek == DayOfWeek.SUNDAY) continue
            val k = zoneAt[(back + 2) % zoneAt.size]
            val shift = shifts[k]
            val start = day.atTime(shift.start.take(2).toInt(), 5 + back % 7).atZone(ZoneId.systemDefault()).toOffsetDateTime()
            val durationS = 7L * 3600 + (50 + back % 6) * 60
            val end: OffsetDateTime = start.plusSeconds(durationS)
            val route = DemoRoute.path(rows = 5)
            val points = route.mapIndexed { i, (lat, lng) ->
                TrackPoint(lat, lng, 6f, 7.5f, start.plusSeconds(i * 5L).toInstant().toString())
            }
            // Algunos recorridos de ejemplo traen una pausa y una incidencia para que el detalle se vea completo.
            val pausedS = if (back % 5 == 0) 35L * 60 else 0L
            val pauses = if (pausedS > 0) {
                listOf(PauseInfo(PauseReason.LUNCH.key, PauseReason.LUNCH.label, start.plusHours(3).toString(), start.plusHours(3).plusSeconds(pausedS).toString(), pausedS))
            } else {
                emptyList()
            }
            val incidents = if (back % 5 == 0) {
                listOf(
                    Incident(
                        id = 600L + back, type = IncidentType.BLOCKED_ROAD.key, typeLabel = IncidentType.BLOCKED_ROAD.label,
                        note = "Obras en la avenida: se tomó la calle paralela.", latitude = route[route.size / 2].first,
                        longitude = route[route.size / 2].second, reportedAt = start.plusHours(1).toString(), hasPhoto = true,
                    ),
                )
            } else {
                emptyList()
            }
            tours.add(
                TourDetail(
                    id = id++, programmingId = 8000L + back, date = day.toString(), startedAt = start.toString(), finishedAt = end.toString(),
                    zone = zones[k], vehicle = vehicles[k], schedule = shift, crew = crew(true),
                    observation = if (back % 4 == 0) "Tráfico intenso en la avenida principal. Se completó la zona." else "Sin incidencias.",
                    distanceM = 30_000L + (back * 377L) % 6_000, durationS = durationS, points = points,
                    pausedS = pausedS, movingS = durationS - pausedS, insideZonePct = Geo.insidePercent(zones[k].outline, route),
                    pauses = pauses, incidents = incidents,
                ),
            )
        }
    }
}

/** Trayectoria en serpentina cerca de José Leonardo Ortiz (Chiclayo) para la demostración. */
object DemoRoute {
    private const val BASE_LAT = -6.7835
    private const val BASE_LNG = -79.8470
    private const val STEP = 0.00040

    /**
     * Perímetro de las zonas de demostración, como lista de [latitud, longitud]: un rectángulo que rodea la ruta simulada pero deja
     * fuera su extremo este, para que en la demostración el vehículo salga de la zona y se vea el aviso.
     */
    fun zoneOutline(latShift: Double = 0.0): List<List<Double>> {
        val path = path(rows = 6)
        val pad = 0.0012
        val south = path.minOf { it.first } - pad + latShift
        val north = path.maxOf { it.first } + pad + latShift
        val west = path.minOf { it.second } - pad
        val east = BASE_LNG + 6 * STEP
        return listOf(listOf(south, west), listOf(south, east), listOf(north, east), listOf(north, west))
    }

    fun path(rows: Int = 5): List<Pair<Double, Double>> {
        val corners = mutableListOf(0 to 0)
        var y = 0
        var east = true
        repeat(rows) {
            corners += (if (east) 11 else 0) to y
            y += 3
            corners += (if (east) 11 else 0) to y
            east = !east
        }
        val points = mutableListOf<Pair<Double, Double>>()
        corners.zipWithNext().forEach { (a, b) ->
            val steps = maxOf(kotlin.math.abs(b.first - a.first), kotlin.math.abs(b.second - a.second))
            for (s in 0 until steps) {
                val x = a.first + (b.first - a.first) * s / steps.toDouble()
                val yy = a.second + (b.second - a.second) * s / steps.toDouble()
                points += (BASE_LAT + yy * STEP) to (BASE_LNG + x * STEP)
            }
        }
        val last = corners.last()
        points += (BASE_LAT + last.second * STEP) to (BASE_LNG + last.first * STEP)
        return points
    }
}
