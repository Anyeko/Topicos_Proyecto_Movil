package pe.gob.rsu.conductor.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.LocalDate

// Modelos del contrato de la API (ver docs/API_CONTRATO.md). Los nombres de los campos van en snake_case.

@Serializable
data class LoginRequest(
    val email: String,
    val password: String,
    @SerialName("device_name") val deviceName: String = "app-rsu",
)

/**
 * Lo que responde el ingreso. [role] dice qué cuenta es: conductor y ayudante traen sus datos en [driver] (la clave que la app lee
 * desde el Avance 08) y el ciudadano en [citizen]. Una respuesta sin «role» es de un servidor anterior al Avance 09: es un conductor.
 */
@Serializable
data class LoginResponse(val token: String, val role: String = "driver", val driver: Driver? = null, val citizen: Citizen? = null)

/** El tipo de cuenta: define qué navegación ve la persona al entrar (la clave es la que entiende el servidor). */
enum class Role(val key: String) {
    DRIVER("driver"),
    ASSISTANT("assistant"),
    CITIZEN("citizen"),
    ;

    /** Conductor y ayudante son personal de calle: comparten las programaciones, el historial y el seguimiento. */
    val isStaff: Boolean get() = this != CITIZEN

    companion object {
        fun fromKey(key: String?): Role = entries.firstOrNull { it.key == key } ?: DRIVER
    }
}

/** La cuenta con la sesión abierta: su tipo y sus datos. */
data class Account(val role: Role, val driver: Driver? = null, val citizen: Citizen? = null) {
    val fullName: String get() = citizen?.fullName ?: driver?.fullName.orEmpty()

    companion object {
        fun of(response: LoginResponse): Account {
            val role = Role.fromKey(response.role)
            return when (role) {
                Role.CITIZEN -> Account(role, citizen = response.citizen ?: error("El ingreso del ciudadano no trae sus datos"))
                else -> Account(role, driver = response.driver ?: error("El ingreso no trae los datos de la cuenta"))
            }
        }
    }
}

/** Un vecino que usa la app para seguir los recorridos de su zona y calificar el servicio. [zone] es null si todavía no la eligió. */
@Serializable
data class Citizen(
    val id: Long,
    val dni: String? = null,
    val name: String,
    val lastname: String? = null,
    @SerialName("full_name") val fullName: String,
    val email: String,
    val zone: Zone? = null,
) {
    val initials: String
        get() = fullName.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.take(2)
            .joinToString("") { it.first().uppercase() }.ifEmpty { "?" }

    val firstName: String get() = name.trim().substringBefore(' ')
}

/** Los datos del registro de un ciudadano. */
@Serializable
data class RegisterRequest(
    val dni: String,
    val name: String,
    val lastname: String,
    val email: String,
    val password: String,
    @SerialName("zone_id") val zoneId: Long,
    @SerialName("device_name") val deviceName: String = "app-rsu",
)

@Serializable
data class ZoneRequest(@SerialName("zone_id") val zoneId: Long)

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
data class Zone(
    val id: Long,
    val name: String,
    val place: String? = null,
    val polygon: List<List<Double>> = emptyList(),
    /** Lo que comprende la zona («los sectores A, B, C y D»); solo lo traen las zonas que ve un vecino. */
    val description: String? = null,
    @SerialName("area_km2") val areaKm2: Double? = null,
) {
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
    /** Desde cuándo está en pausa (null si el recorrido sigue su marcha). */
    @SerialName("paused_at") val pausedAt: String? = null,
    @SerialName("pause_reason") val pauseReason: String? = null,
    /** Segundos acumulados en pausa (sin contar la que está en curso). */
    @SerialName("paused_s") val pausedS: Long = 0,
    /** Incidencias que el conductor reportó en este recorrido. */
    @SerialName("incidents_count") val incidentsCount: Int = 0,
) {
    val isPaused: Boolean get() = pausedAt != null && finishedAt == null
}

/** Motivos de pausa que ofrece la app (la clave es la que entiende el servidor). */
enum class PauseReason(val key: String, val label: String) {
    LUNCH("almuerzo", "Almuerzo o descanso"),
    BREAKDOWN("averia", "Avería del vehículo"),
    FUEL("combustible", "Carga de combustible"),
    OTHER("otro", "Otro motivo"),
    ;

    companion object {
        fun labelOf(key: String?): String = entries.firstOrNull { it.key == key }?.label ?: "Pausa"
    }
}

/** Tipos de incidencia que ofrece la app (la clave es la que entiende el servidor). */
enum class IncidentType(val key: String, val label: String) {
    BLOCKED_ROAD("via_bloqueada", "Vía bloqueada"),
    VEHICLE_FAILURE("falla_vehiculo", "Falla del vehículo"),
    WASTE_PILED("residuos_acumulados", "Residuos acumulados"),
    ACCIDENT("accidente", "Accidente"),
    OTHER("otro", "Otro"),
}

/** Una incidencia ya registrada en el servidor. La foto no se baja a la app: se ve en el panel. */
@Serializable
data class Incident(
    val id: Long,
    val type: String,
    @SerialName("type_label") val typeLabel: String,
    val note: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    @SerialName("reported_at") val reportedAt: String,
    @SerialName("has_photo") val hasPhoto: Boolean = false,
) {
    val hasLocation: Boolean get() = latitude != null && longitude != null
}

/** Lo que el conductor llena para reportar una incidencia (la foto ya viene reducida, en JPEG). */
class IncidentDraft(
    val type: IncidentType,
    val note: String,
    val latitude: Double?,
    val longitude: Double?,
    val photo: ByteArray?,
    /** Identificador del reporte: si el envío se repite (se cortó la conexión), el servidor no lo duplica. */
    val clientUuid: String,
    /** Cuándo ocurrió (ISO 8601). */
    val reportedAt: String,
)

/** Una pausa del recorrido, ya cerrada o en curso (para el detalle). */
@Serializable
data class PauseInfo(
    val reason: String,
    @SerialName("reason_label") val reasonLabel: String,
    @SerialName("started_at") val startedAt: String,
    @SerialName("ended_at") val endedAt: String? = null,
    val seconds: Long = 0,
)

@Serializable
data class PauseRequest(val reason: String)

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
    /** Segundos en pausa y en movimiento (la duración total menos las pausas). */
    @SerialName("paused_s") val pausedS: Long = 0,
    @SerialName("moving_s") val movingS: Long = 0,
    /** Porcentaje del recorrido que se hizo dentro de la zona (null si la zona no está dibujada o no hubo puntos). */
    @SerialName("inside_zone_pct") val insideZonePct: Int? = null,
    val pauses: List<PauseInfo> = emptyList(),
    val incidents: List<Incident> = emptyList(),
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

// ---- Ciudadano y seguimiento del recorrido (Avance 09) -------------------------------------------------------------------

/** Una persona de la cuadrilla vista por un vecino: solo su nombre. */
@Serializable
data class PersonName(val name: String)

/** El recorrido de una programación y cómo va: running (en ruta), paused (en pausa) o finished (terminó). */
@Serializable
data class TourRef(
    val id: Long,
    val state: String,
    @SerialName("started_at") val startedAt: String? = null,
    @SerialName("finished_at") val finishedAt: String? = null,
) {
    /** Salió y todavía no termina: se puede seguir en vivo. */
    val isLive: Boolean get() = state == STATE_RUNNING || state == STATE_PAUSED
    val isFinished: Boolean get() = state == STATE_FINISHED
}

const val STATE_RUNNING = "running"
const val STATE_PAUSED = "paused"
const val STATE_FINISHED = "finished"

/**
 * Una programación de la zona del vecino. En el listado trae solo la fecha, el turno y cómo va el recorrido; el detalle suma el
 * vehículo y el perímetro de la zona. Muestra el turno como un rango, nunca una hora de paso. El vecino no ve quién es el conductor
 * ni los ayudantes: esos nombres son datos del personal y el sistema no se los envía.
 */
@Serializable
data class CitizenProgramming(
    val id: Long,
    val date: String,
    /** programado, reprogramado o finalizado. */
    val status: String,
    val zone: Zone,
    val schedule: Shift,
    val tour: TourRef? = null,
    val vehicle: Vehicle? = null,
) {
    val localDate: LocalDate get() = LocalDate.parse(date)
    val isRescheduled: Boolean get() = status == "reprogramado"
    val isFinished: Boolean get() = status == "finalizado"

    /** El recorrido que se puede seguir en vivo ahora mismo, si lo hay. */
    val liveTour: TourRef? get() = tour?.takeIf { it.isLive }
}

/** La calificación del vecino a un recorrido: de 1 a 5 estrellas y un comentario opcional. */
@Serializable
data class MyRating(val stars: Int, val comment: String? = null, @SerialName("rated_at") val ratedAt: String? = null)

/** Cómo calificaron los vecinos un recorrido: el promedio (null si nadie lo calificó), cuántas calificaciones tiene y la propia. */
@Serializable
data class RatingSummary(val average: Double? = null, val count: Int = 0, val mine: MyRating? = null)

/** Una foto de un comentario propio: solo su número; el archivo se pide aparte (está en un disco privado del servidor). */
@Serializable
data class CommentImage(val id: Long)

/**
 * Dónde estaba el vecino al escribir el comentario, si decidió adjuntarlo: [latitude] y [longitude] en grados y [accuracy], el margen de
 * error del GPS en metros (null si el teléfono no lo dijo).
 */
@Serializable
data class CommentLocation(val latitude: Double, val longitude: Double, val accuracy: Int? = null)

/** Un comentario del vecino con su seguimiento: pending (pendiente), reviewing (en revisión) o attended (atendido). */
@Serializable
data class CitizenComment(
    val id: Long,
    val body: String,
    val status: String,
    @SerialName("status_label") val statusLabel: String,
    @SerialName("created_at") val createdAt: String,
    @SerialName("images_count") val imagesCount: Int = 0,
    /** Las fotos que adjuntó (un servidor anterior no las lista: solo trae [imagesCount]). */
    val images: List<CommentImage> = emptyList(),
    /** La ubicación que adjuntó, o null si no quiso. */
    val location: CommentLocation? = null,
) {
    val isAttended: Boolean get() = status == "attended"
    val isReviewing: Boolean get() = status == "reviewing"
}

/**
 * Cuántos comentarios puede enviar el vecino todavía: el límite por hora, cuántos lleva y, si ya llegó al tope, cuándo podrá enviar
 * otro ([resetsAt]) y en cuántos segundos ([retryAfter]).
 */
@Serializable
data class CommentQuota(
    val limit: Int = 5,
    val used: Int = 0,
    val remaining: Int = 5,
    @SerialName("resets_at") val resetsAt: String? = null,
    @SerialName("retry_after") val retryAfter: Long? = null,
)

/** Los comentarios del vecino (del más reciente al más antiguo) y su cuota de la hora. */
@Serializable
data class CommentList(val data: List<CitizenComment> = emptyList(), val quota: CommentQuota = CommentQuota())

/** El comentario recién enviado y la cuota que le queda. */
@Serializable
data class CommentSent(val data: CitizenComment, val quota: CommentQuota = CommentQuota())

/** El teléfono quedó registrado en el servidor: [topic] es el tema de Firebase de su zona (null si aún no tiene zona) y [enabled] dice si el servidor puede enviar notificaciones. */
@Serializable
data class DeviceRegistration(val topic: String? = null, val enabled: Boolean = false)

@Serializable
data class DeviceRegistrationResponse(val data: DeviceRegistration)

@Serializable
data class DeviceRequest(val token: String)

/** Lo que se envía para activar el aviso «se acerca el camión»: la casa (ya redondeada por la app; el servidor la vuelve a redondear) y la distancia en metros. */
@Serializable
data class TruckAlertRequest(val latitude: Double, val longitude: Double, @SerialName("radius_m") val radiusM: Int)

/**
 * El aviso «avísame cuando el camión se acerque» tal como lo tiene el servidor. [active] solo es verdadero si se activó hoy; [notified] si
 * ya se le avisó; [options] son las distancias que acepta el servidor y [enabled] si puede enviar notificaciones.
 */
@Serializable
data class TruckAlertState(
    val active: Boolean = false,
    @SerialName("radius_m") val radiusM: Int? = null,
    @SerialName("valid_on") val validOn: String? = null,
    val notified: Boolean = false,
    val options: List<Int> = emptyList(),
    val enabled: Boolean = false,
)

@Serializable
data class TruckAlertResponse(val data: TruckAlertState)

/** Un punto de la ruta; el [id] sirve para pedir solo los nuevos la próxima vez. */
@Serializable
data class FollowPoint(
    val id: Long,
    val latitude: Double,
    val longitude: Double,
    @SerialName("recorded_at") val recordedAt: String,
)

/** Dónde está el camión: la última coordenada que registró la app del conductor. */
@Serializable
data class FollowPosition(
    val latitude: Double,
    val longitude: Double,
    @SerialName("recorded_at") val recordedAt: String,
    @SerialName("speed_kmh") val speedKmh: Int? = null,
)

/**
 * Un recorrido para seguirlo, en vivo o ya terminado. Lo usan el vecino (el de su zona) y el ayudante (el de su cuadrilla; este no
 * trae calificaciones). Con `after` solo trae los puntos nuevos: la app los suma a los que ya tiene. [driver] y [assistants] solo
 * vienen para el ayudante (personal): al vecino el sistema no le envía los nombres de la cuadrilla.
 */
@Serializable
data class TourFollow(
    val id: Long,
    @SerialName("programming_id") val programmingId: Long,
    val date: String,
    val state: String,
    @SerialName("started_at") val startedAt: String,
    @SerialName("finished_at") val finishedAt: String? = null,
    /** Segundos desde que salió (el reloj de «En curso»); en un recorrido terminado, lo que duró. */
    @SerialName("elapsed_s") val elapsedS: Long = 0,
    val zone: Zone,
    val vehicle: Vehicle,
    val schedule: Shift,
    val driver: PersonName? = null,
    val assistants: List<PersonName> = emptyList(),
    /** Solo se conoce cuando el recorrido termina. */
    @SerialName("distance_m") val distanceM: Long? = null,
    val position: FollowPosition? = null,
    @SerialName("signal_at") val signalAt: String? = null,
    val points: List<FollowPoint> = emptyList(),
    /** Hay más puntos de los que cupieron en esta respuesta: se piden enseguida. */
    @SerialName("has_more") val hasMore: Boolean = false,
    val rating: RatingSummary = RatingSummary(),
    /** El recorrido terminó y el vecino puede calificarlo. */
    @SerialName("can_rate") val canRate: Boolean = false,
) {
    val localDate: LocalDate get() = LocalDate.parse(date)
    val isLive: Boolean get() = state == STATE_RUNNING || state == STATE_PAUSED
    val isPaused: Boolean get() = state == STATE_PAUSED
    val isFinished: Boolean get() = state == STATE_FINISHED
}

/** Un recorrido terminado de la zona del vecino, en su historial, con cómo lo calificaron los vecinos. */
@Serializable
data class CitizenTourSummary(
    val id: Long,
    @SerialName("programming_id") val programmingId: Long,
    val date: String,
    @SerialName("started_at") val startedAt: String,
    @SerialName("finished_at") val finishedAt: String,
    val zone: Zone,
    val schedule: Shift,
    val vehicle: Vehicle,
    @SerialName("distance_m") val distanceM: Long = 0,
    @SerialName("duration_s") val durationS: Long = 0,
    val rating: RatingSummary = RatingSummary(),
) {
    val localDate: LocalDate get() = LocalDate.parse(date)
}

@Serializable
data class RatingRequest(val stars: Int, val comment: String? = null)
