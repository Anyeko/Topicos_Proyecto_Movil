package pe.gob.rsu.conductor.data.repo

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import pe.gob.rsu.conductor.data.api.ApiClient
import pe.gob.rsu.conductor.data.api.RsuApi
import pe.gob.rsu.conductor.data.model.Driver
import pe.gob.rsu.conductor.data.model.FinishRequest
import pe.gob.rsu.conductor.data.model.HistoryResponse
import pe.gob.rsu.conductor.data.model.Incident
import pe.gob.rsu.conductor.data.model.IncidentDraft
import pe.gob.rsu.conductor.data.model.LoginRequest
import pe.gob.rsu.conductor.data.model.PauseReason
import pe.gob.rsu.conductor.data.model.PauseRequest
import pe.gob.rsu.conductor.data.model.PointsRequest
import pe.gob.rsu.conductor.data.model.Programming
import pe.gob.rsu.conductor.data.model.Tour
import pe.gob.rsu.conductor.data.model.TourDetail
import pe.gob.rsu.conductor.data.model.TrackPoint
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import pe.gob.rsu.conductor.data.session.SessionStorage
import retrofit2.HttpException
import java.io.IOException
import java.time.YearMonth
import java.util.Locale

/** Repositorio que habla con el servidor Laravel del sistema. */
class RemoteRepository(private val api: RsuApi, private val session: SessionStorage) : DriverRepository {

    override suspend fun login(email: String, password: String): Driver {
        val response = call { api.login(LoginRequest(email.trim(), password)) }
        session.save(response.token, response.driver)
        return response.driver
    }

    override suspend fun logout() {
        runCatching { api.logout() }
        session.clear()
    }

    override suspend fun upcoming(): List<Programming> = call { api.upcoming().data }

    override suspend fun today(): Programming? = call { api.today().data }

    override suspend fun startTour(programmingId: Long): Tour = call { api.startTour(programmingId).data }

    override suspend fun sendPoints(tourId: Long, points: List<TrackPoint>) {
        call { api.sendPoints(tourId, PointsRequest(points)) }
    }

    override suspend fun finishTour(tourId: Long, observation: String): Tour =
        call { api.finishTour(tourId, FinishRequest(observation.trim())).data }

    override suspend fun pauseTour(tourId: Long, reason: PauseReason): Tour = call { api.pauseTour(tourId, PauseRequest(reason.key)).data }

    override suspend fun resumeTour(tourId: Long): Tour = call { api.resumeTour(tourId).data }

    override suspend fun reportIncident(tourId: Long, draft: IncidentDraft): Incident = call { api.reportIncident(tourId, draft.toParts()).data }

    override suspend fun history(month: YearMonth): HistoryResponse = call { api.history(month.toString()) }

    override suspend fun tourDetail(tourId: Long): TourDetail = call { api.tourDetail(tourId).data }

    /** Las partes del formulario de la incidencia; los campos vacíos no se mandan y la foto va como archivo JPEG. */
    private fun IncidentDraft.toParts(): List<MultipartBody.Part> = buildList {
        add(MultipartBody.Part.createFormData("type", type.key))
        note.trim().takeIf { it.isNotEmpty() }?.let { add(MultipartBody.Part.createFormData("note", it)) }
        // Siete decimales y punto decimal siempre (nunca notación científica ni coma): es lo que valida el servidor.
        if (latitude != null && longitude != null) {
            add(MultipartBody.Part.createFormData("latitude", String.format(Locale.US, "%.7f", latitude)))
            add(MultipartBody.Part.createFormData("longitude", String.format(Locale.US, "%.7f", longitude)))
        }
        add(MultipartBody.Part.createFormData("reported_at", reportedAt))
        add(MultipartBody.Part.createFormData("client_uuid", clientUuid))
        photo?.let { add(MultipartBody.Part.createFormData("photo", "incidencia.jpg", it.toRequestBody("image/jpeg".toMediaType()))) }
    }

    /** Ejecuta una llamada y convierte los fallos de red o del servidor en un mensaje entendible. */
    private suspend fun <T> call(block: suspend () -> T): T = try {
        block()
    } catch (e: HttpException) {
        throw ApiException(messageOf(e), e.code())
    } catch (e: IOException) {
        throw ApiException("No se pudo conectar con el sistema. Revise su conexión a internet e intente de nuevo.")
    } catch (e: SerializationException) {
        // Una respuesta que la app no entiende nunca debe cerrarla: se avisa como cualquier otro error.
        throw ApiException("El sistema respondió algo que la app no entiende. Intente de nuevo o avise a soporte.")
    }

    /** Laravel responde {"message": "..."} y, en validaciones, {"errors": {"campo": ["..."]}}. */
    private fun messageOf(e: HttpException): String {
        val body = runCatching { e.response()?.errorBody()?.string() }.getOrNull()
        val parsed = body?.let { runCatching { ApiClient.json.parseToJsonElement(it).jsonObject }.getOrNull() }
        val firstError = parsed?.get("errors")?.let { it as? JsonObject }?.values?.firstOrNull()
            ?.let { runCatching { (it as kotlinx.serialization.json.JsonArray).first().jsonPrimitive.content }.getOrNull() }
        val message = (parsed?.get("message") as? JsonPrimitive)?.contentOrNull
        return firstError ?: message ?: when (e.code()) {
            401 -> "Su sesión terminó. Ingrese de nuevo."
            403 -> "No tiene permiso para realizar esta acción."
            404 -> "No se encontró lo que busca."
            422 -> "Los datos enviados no son válidos."
            429 -> "Demasiados intentos. Espere un momento."
            else -> "El sistema no pudo atender la solicitud (${e.code()})."
        }
    }
}
