package pe.gob.rsu.conductor.data.repo

import pe.gob.rsu.conductor.data.model.Driver
import pe.gob.rsu.conductor.data.model.HistoryResponse
import pe.gob.rsu.conductor.data.model.Incident
import pe.gob.rsu.conductor.data.model.IncidentDraft
import pe.gob.rsu.conductor.data.model.PauseReason
import pe.gob.rsu.conductor.data.model.Programming
import pe.gob.rsu.conductor.data.model.TrackPoint
import pe.gob.rsu.conductor.data.model.Tour
import pe.gob.rsu.conductor.data.model.TourDetail
import java.time.YearMonth

/** Error con un mensaje que se puede mostrar tal cual al conductor. */
class ApiException(message: String, val code: Int = 0) : Exception(message)

/** Todo lo que la app necesita del sistema. Tiene una versión real (servidor) y una de demostración. */
interface DriverRepository {
    suspend fun login(email: String, password: String): Driver
    suspend fun logout()

    /** Programaciones desde hoy en adelante. */
    suspend fun upcoming(): List<Programming>

    /** Programación de hoy del conductor, o null si no tiene. */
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
}
