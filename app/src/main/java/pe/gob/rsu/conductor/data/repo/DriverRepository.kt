package pe.gob.rsu.conductor.data.repo

import pe.gob.rsu.conductor.data.model.Driver
import pe.gob.rsu.conductor.data.model.HistoryResponse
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

    suspend fun history(month: YearMonth): HistoryResponse
    suspend fun tourDetail(tourId: Long): TourDetail
}
