package pe.gob.rsu.conductor.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.LocalDate

// Modelos del contrato de la API (ver docs/API_CONTRATO.md). Los nombres de los campos van en snake_case.

@Serializable
data class LoginRequest(
    val email: String,
    val password: String,
    @SerialName("device_name") val deviceName: String = "app-conductor",
)

@Serializable
data class LoginResponse(val token: String, val driver: Driver)

@Serializable
data class Driver(
    val id: Long,
    val name: String,
    val lastname: String? = null,
    @SerialName("full_name") val fullName: String,
    val dni: String? = null,
    val email: String,
    val phone: String? = null,
    val license: String? = null,
) {
    /** Iniciales para el avatar: «Juan Pérez» → «JP». */
    val initials: String
        get() = fullName.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.take(2)
            .joinToString("") { it.first().uppercase() }.ifEmpty { "?" }

    val firstName: String get() = name.trim().substringBefore(' ')
}

/**
 * Zona de recolección. [polygon] es su perímetro como lista de [latitud, longitud]: solo lo traen «hoy» y el detalle de un
 * recorrido (en los listados viene vacío) y una zona sin dibujar tampoco lo tiene.
 */
@Serializable
data class Zone(val id: Long, val name: String, val place: String? = null, val polygon: List<List<Double>> = emptyList()) {
    /** Perímetro como pares (latitud, longitud) listos para el mapa; ignora los puntos mal formados. */
    val outline: List<Pair<Double, Double>>
        get() = polygon.filter { it.size >= 2 }.map { it[0] to it[1] }
}

@Serializable
data class Vehicle(val id: Long, val name: String, val plate: String)

@Serializable
data class Shift(val id: Long, val name: String, val start: String, val end: String)

/** Asistencia de una persona hoy: state = in (presente), out (ya marcó salida) o none (sin asistencia). */
@Serializable
data class Presence(val state: String = "none", val time: String? = null)

@Serializable
data class CrewMember(
    val id: Long,
    val name: String,
    /** driver o assistant. */
    val role: String,
    val you: Boolean = false,
    val presence: Presence = Presence(),
) {
    val isDriver: Boolean get() = role == "driver"
    val roleLabel: String get() = if (isDriver) "Conductor" else "Ayudante"
    val present: Boolean get() = presence.state == "in"
    val initials: String
        get() = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.take(2)
            .joinToString("") { it.first().uppercase() }.ifEmpty { "?" }
}

@Serializable
data class Tour(
    val id: Long,
    @SerialName("programming_id") val programmingId: Long,
    @SerialName("started_at") val startedAt: String,
    @SerialName("finished_at") val finishedAt: String? = null,
    val observation: String? = null,
    @SerialName("distance_m") val distanceM: Long = 0,
)

@Serializable
data class Programming(
    val id: Long,
    /** yyyy-MM-dd */
    val date: String,
    /** programado, reprogramado o finalizado. */
    val status: String,
    val zone: Zone,
    val vehicle: Vehicle,
    val schedule: Shift,
    val crew: List<CrewMember> = emptyList(),
    @SerialName("all_present") val allPresent: Boolean = false,
    @SerialName("can_start") val canStart: Boolean = false,
    @SerialName("blocked_reason") val blockedReason: String? = null,
    val tour: Tour? = null,
) {
    val localDate: LocalDate get() = LocalDate.parse(date)
    val isFinished: Boolean get() = status == "finalizado"
    val isRescheduled: Boolean get() = status == "reprogramado"
    /** Recorrido iniciado y todavía sin finalizar. */
    val activeTour: Tour? get() = tour?.takeIf { it.finishedAt == null }
    val missing: List<CrewMember> get() = crew.filter { !it.present }
    val assistants: List<CrewMember> get() = crew.filter { !it.isDriver }
}

@Serializable
data class TrackPoint(
    val latitude: Double,
    val longitude: Double,
    val accuracy: Float? = null,
    val speed: Float? = null,
    @SerialName("recorded_at") val recordedAt: String,
)

@Serializable
data class PointsRequest(val points: List<TrackPoint>)

@Serializable
data class StoredResponse(val stored: Int = 0)

@Serializable
data class FinishRequest(val observation: String)

@Serializable
data class TourSummary(
    val id: Long,
    @SerialName("programming_id") val programmingId: Long,
    val date: String,
    @SerialName("started_at") val startedAt: String,
    @SerialName("finished_at") val finishedAt: String,
    val zone: Zone,
    val vehicle: Vehicle,
    @SerialName("distance_m") val distanceM: Long = 0,
    @SerialName("duration_s") val durationS: Long = 0,
    val status: String = "completado",
) {
    val localDate: LocalDate get() = LocalDate.parse(date)
}

@Serializable
data class HistorySummary(
    val tours: Int = 0,
    val seconds: Long = 0,
    @SerialName("distance_m") val distanceM: Long = 0,
)

@Serializable
data class HistoryResponse(val data: List<TourSummary> = emptyList(), val summary: HistorySummary = HistorySummary())

@Serializable
data class TourDetail(
    val id: Long,
    @SerialName("programming_id") val programmingId: Long,
    val date: String,
    @SerialName("started_at") val startedAt: String,
    @SerialName("finished_at") val finishedAt: String? = null,
    val zone: Zone,
    val vehicle: Vehicle,
    val schedule: Shift? = null,
    val crew: List<CrewMember> = emptyList(),
    val observation: String? = null,
    @SerialName("distance_m") val distanceM: Long = 0,
    @SerialName("duration_s") val durationS: Long = 0,
    val status: String = "completado",
    val points: List<TrackPoint> = emptyList(),
) {
    val localDate: LocalDate get() = LocalDate.parse(date)
}

@Serializable
data class Envelope<T>(val data: T)

/**
 * Respuesta cuyo «data» puede ser null (por ejemplo, el conductor no tiene recorrido hoy). Es un tipo aparte porque Retrofit
 * pierde el «?» de `Envelope<Programming?>` y entonces un `{"data": null}` no se podría leer.
 */
@Serializable
data class NullableEnvelope<T>(val data: T? = null)

/** Recorrido en curso que se guarda en el teléfono para retomarlo si la app se cierra. */
@Serializable
data class ActiveTour(
    val tourId: Long,
    val programmingId: Long,
    val startedAtMillis: Long,
    val title: String,
)
