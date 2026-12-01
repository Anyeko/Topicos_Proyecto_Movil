package pe.gob.rsu.conductor.data.repo

import pe.gob.rsu.conductor.data.model.Account
import pe.gob.rsu.conductor.data.model.Citizen
import pe.gob.rsu.conductor.data.model.CitizenProgramming
import pe.gob.rsu.conductor.data.model.CitizenTourSummary
import pe.gob.rsu.conductor.data.model.CommentList
import pe.gob.rsu.conductor.data.model.CommentLocation
import pe.gob.rsu.conductor.data.model.CommentSent
import pe.gob.rsu.conductor.data.model.DeviceRegistration
import pe.gob.rsu.conductor.data.model.HistoryResponse
import pe.gob.rsu.conductor.data.model.Incident
import pe.gob.rsu.conductor.data.model.IncidentDraft
import pe.gob.rsu.conductor.data.model.PauseReason
import pe.gob.rsu.conductor.data.model.Programming
import pe.gob.rsu.conductor.data.model.RatingSummary
import pe.gob.rsu.conductor.data.model.RegisterRequest
import pe.gob.rsu.conductor.data.model.TrackPoint
import pe.gob.rsu.conductor.data.model.Tour
import pe.gob.rsu.conductor.data.model.TourDetail
import pe.gob.rsu.conductor.data.model.TourFollow
import pe.gob.rsu.conductor.data.model.TruckAlertState
import pe.gob.rsu.conductor.data.model.Zone
import java.time.YearMonth

/** Error con un mensaje que se puede mostrar tal cual a la persona. */
class ApiException(message: String, val code: Int = 0) : Exception(message)

/**
 * Lo que la app necesita del sistema para el personal de calle (conductor y ayudante) y para el ingreso de cualquier cuenta. Tiene
 * una versión real (servidor) y una de demostración. El ayudante usa solo lo que consulta: programaciones, historial, detalle y
 * seguimiento; lo demás es del conductor y el servidor se lo rechaza.
 */
interface DriverRepository {
    /** Ingresa con el correo y la contraseña. Responde qué cuenta es: conductor, ayudante o ciudadano. */
    suspend fun login(email: String, password: String): Account
    suspend fun logout()

    /** Programaciones desde hoy en adelante. */
    suspend fun upcoming(): List<Programming>

    /** Programación de hoy de la persona, o null si no tiene. */
    suspend fun today(): Programming?

    suspend fun startTour(programmingId: Long): Tour
    suspend fun sendPoints(tourId: Long, points: List<TrackPoint>)
    suspend fun finishTour(tourId: Long, observation: String): Tour

    /** Pone el recorrido en pausa (si ya lo estaba, devuelve el mismo) y lo reanuda. */
    suspend fun pauseTour(tourId: Long, reason: PauseReason): Tour
    suspend fun resumeTour(tourId: Long): Tour

    /** Reporta una incidencia del recorrido con su ubicación y, si hay, su foto. Repetirla con el mismo `clientUuid` no la duplica. */
    suspend fun reportIncident(tourId: Long, draft: IncidentDraft): Incident

    suspend fun history(month: YearMonth): HistoryResponse
    suspend fun tourDetail(tourId: Long): TourDetail

    /** El recorrido en vivo con solo los puntos nuevos desde `after` (el ayudante sigue el de su cuadrilla sin manejarlo). */
    suspend fun track(tourId: Long, after: Long): TourFollow
}

/**
 * Lo que la app necesita del sistema para el ciudadano: registrarse con su zona, ver las programaciones de su zona, seguir el
 * recorrido (en vivo o pasado) y calificar el servicio. El ingreso es el mismo que el del personal ([DriverRepository.login]).
 */
interface CitizenRepository {
    /** Registra al ciudadano y deja la sesión abierta. */
    suspend fun register(form: RegisterRequest): Account

    /** Las zonas que puede elegir, con su perímetro. */
    suspend fun zones(): List<Zone>

    suspend fun me(): Citizen

    /** Cambia la zona donde vive y devuelve el perfil actualizado. */
    suspend fun changeZone(zoneId: Long): Citizen

    suspend fun programmings(month: YearMonth): List<CitizenProgramming>
    suspend fun programming(id: Long): CitizenProgramming

    /** Los recorridos finalizados de su zona en un mes, con cómo los calificaron los vecinos. */
    suspend fun tours(month: YearMonth): List<CitizenTourSummary>

    /** El recorrido de su zona para seguirlo, con solo los puntos nuevos desde `after` (0 trae toda la ruta). */
    suspend fun follow(tourId: Long, after: Long): TourFollow

    /** Califica un recorrido terminado (1 a 5 estrellas y un comentario opcional): si ya lo había calificado, lo corrige. */
    suspend fun rate(tourId: Long, stars: Int, comment: String): RatingSummary

    /** Registra el identificador de Firebase de este teléfono: el servidor responde el tema de su zona y si puede enviar notificaciones. */
    suspend fun registerDevice(token: String): DeviceRegistration

    /** Al cerrar sesión: el servidor olvida este teléfono (y la casa del aviso si no le queda ninguno). */
    suspend fun unregisterDevice(token: String)

    /** El aviso «avísame cuando el camión se acerque» que tiene activo hoy (o inactivo). */
    suspend fun truckAlert(): TruckAlertState

    /**
     * Activa el aviso para hoy: la casa ([latitude], [longitude]; la app ya la envía redondeada) y a cuántos metros lo quiere. El servidor
     * avisa una sola vez y solo cuando el camión se ACERCA a esa distancia.
     */
    suspend fun setTruckAlert(latitude: Double, longitude: Double, radiusM: Int): TruckAlertState

    /** Quita el aviso (y con él la casa guardada en el servidor). */
    suspend fun cancelTruckAlert(): TruckAlertState

    /** Sus comentarios y cuántos le quedan por enviar esta hora (como máximo 5 por hora). */
    suspend fun comments(): CommentList

    /**
     * Envía un comentario con hasta 3 fotos (JPEG ya reducidas) y, si el vecino quiso, su ubicación actual ([location]). [clientId]
     * identifica el envío: si se reintenta, el sistema no lo duplica. Al llegar al límite de la hora responde un error con el tiempo
     * que falta.
     */
    suspend fun sendComment(body: String, photos: List<ByteArray>, clientId: String, location: CommentLocation? = null): CommentSent

    /** Los bytes de una foto de un comentario propio (JPEG o PNG), para mostrarla. */
    suspend fun commentImage(commentId: Long, imageId: Long): ByteArray
}
