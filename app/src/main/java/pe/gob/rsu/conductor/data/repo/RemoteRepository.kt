package pe.gob.rsu.conductor.data.repo

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import pe.gob.rsu.conductor.data.api.ApiClient
import pe.gob.rsu.conductor.data.api.RsuApi
import pe.gob.rsu.conductor.data.model.Account
import pe.gob.rsu.conductor.data.model.Citizen
import pe.gob.rsu.conductor.data.model.CitizenProgramming
import pe.gob.rsu.conductor.data.model.CitizenTourSummary
import pe.gob.rsu.conductor.data.model.CommentList
import pe.gob.rsu.conductor.data.model.CommentLocation
import pe.gob.rsu.conductor.data.model.CommentSent
import pe.gob.rsu.conductor.data.model.DeviceRegistration
import pe.gob.rsu.conductor.data.model.DeviceRequest
import pe.gob.rsu.conductor.data.model.FinishRequest
import pe.gob.rsu.conductor.data.model.HistoryResponse
import pe.gob.rsu.conductor.data.model.Incident
import pe.gob.rsu.conductor.data.model.IncidentDraft
import pe.gob.rsu.conductor.data.model.LoginRequest
import pe.gob.rsu.conductor.data.model.LoginResponse
import pe.gob.rsu.conductor.data.model.PauseReason
import pe.gob.rsu.conductor.data.model.PauseRequest
import pe.gob.rsu.conductor.data.model.PointsRequest
import pe.gob.rsu.conductor.data.model.Programming
import pe.gob.rsu.conductor.data.model.RatingRequest
import pe.gob.rsu.conductor.data.model.RatingSummary
import pe.gob.rsu.conductor.data.model.RegisterRequest
import pe.gob.rsu.conductor.data.model.Tour
import pe.gob.rsu.conductor.data.model.TourDetail
import pe.gob.rsu.conductor.data.model.TourFollow
import pe.gob.rsu.conductor.data.model.TruckAlertRequest
import pe.gob.rsu.conductor.data.model.TruckAlertState
import pe.gob.rsu.conductor.data.model.TrackPoint
import pe.gob.rsu.conductor.data.model.Zone
import pe.gob.rsu.conductor.data.model.ZoneRequest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import pe.gob.rsu.conductor.data.session.SessionStorage
import retrofit2.HttpException
import java.io.IOException
import java.time.YearMonth
import java.util.Locale

/** Repositorio que habla con el servidor Laravel del sistema, para el personal de calle y para el ciudadano. */
class RemoteRepository(private val api: RsuApi, private val session: SessionStorage) : DriverRepository, CitizenRepository {

    override suspend fun login(email: String, password: String): Account {
        val response = call { api.login(LoginRequest(email.trim(), password)) }
        return open(response)
    }

    /** Guarda la sesión con lo que respondió el ingreso o el registro (el tipo de cuenta decide qué datos trae). */
    private suspend fun open(response: LoginResponse): Account {
        val account = try {
            Account.of(response)
        } catch (e: IllegalStateException) {
            // El servidor respondió un tipo de cuenta sin sus datos: es una respuesta que la app no entiende.
            throw ApiException("El sistema respondió algo que la app no entiende. Intente de nuevo o avise a soporte.")
        }
        session.save(response.token, account)
        return account
    }

    // ---- Ciudadano ------------------------------------------------------------------------------------------------------

    override suspend fun register(form: RegisterRequest): Account = open(call { api.register(form) })

    override suspend fun zones(): List<Zone> = call { api.zones().data }

    override suspend fun me(): Citizen = call { api.citizenMe().data }

    override suspend fun changeZone(zoneId: Long): Citizen = call { api.changeZone(ZoneRequest(zoneId)).data }

    override suspend fun programmings(month: YearMonth): List<CitizenProgramming> = call { api.citizenProgrammings(month.toString()).data }

    override suspend fun programming(id: Long): CitizenProgramming = call { api.citizenProgramming(id).data }

    override suspend fun tours(month: YearMonth): List<CitizenTourSummary> = call { api.citizenTours(month.toString()).data }

    override suspend fun follow(tourId: Long, after: Long): TourFollow = call { api.citizenTour(tourId, after).data }

    override suspend fun rate(tourId: Long, stars: Int, comment: String): RatingSummary =
        call { api.rateTour(tourId, RatingRequest(stars, comment.trim().ifEmpty { null })).data }

    override suspend fun registerDevice(token: String): DeviceRegistration = call { api.registerDevice(DeviceRequest(token)).data }

    override suspend fun unregisterDevice(token: String) {
        call { api.unregisterDevice(DeviceRequest(token)) }
    }

    override suspend fun truckAlert(): TruckAlertState = call { api.truckAlert().data }

    override suspend fun setTruckAlert(latitude: Double, longitude: Double, radiusM: Int): TruckAlertState =
        call { api.setTruckAlert(TruckAlertRequest(latitude, longitude, radiusM)).data }

    override suspend fun cancelTruckAlert(): TruckAlertState = call { api.cancelTruckAlert().data }

    override suspend fun comments(): CommentList = call { api.citizenComments() }

    override suspend fun sendComment(body: String, photos: List<ByteArray>, clientId: String, location: CommentLocation?): CommentSent = call {
        api.sendComment(
            buildList {
                add(MultipartBody.Part.createFormData("body", body.trim()))
                add(MultipartBody.Part.createFormData("client_uuid", clientId))
                // Siete decimales y punto decimal siempre (nunca notación científica ni coma): es lo que valida el servidor.
                if (location != null) {
                    add(MultipartBody.Part.createFormData("latitude", String.format(Locale.US, "%.7f", location.latitude)))
                    add(MultipartBody.Part.createFormData("longitude", String.format(Locale.US, "%.7f", location.longitude)))
                    location.accuracy?.let { add(MultipartBody.Part.createFormData("accuracy", it.toString())) }
                }
                photos.forEachIndexed { i, bytes ->
                    add(MultipartBody.Part.createFormData("images[]", "foto${i + 1}.jpg", bytes.toRequestBody("image/jpeg".toMediaType())))
                }
            },
        )
    }

    override suspend fun commentImage(commentId: Long, imageId: Long): ByteArray = call {
        // El cuerpo se lee fuera del hilo principal y siempre se cierra, haya foto o no.
        withContext(Dispatchers.IO) { api.commentImage(commentId, imageId).use { it.bytes() } }
    }

    // ---- Personal de calle ----------------------------------------------------------------------------------------------

    override suspend fun track(tourId: Long, after: Long): TourFollow = call { api.track(tourId, after).data }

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
