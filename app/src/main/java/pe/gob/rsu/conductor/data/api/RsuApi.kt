package pe.gob.rsu.conductor.data.api

import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import pe.gob.rsu.conductor.data.model.Citizen
import pe.gob.rsu.conductor.data.model.DeviceRegistrationResponse
import pe.gob.rsu.conductor.data.model.DeviceRequest
import pe.gob.rsu.conductor.data.model.CitizenProgramming
import pe.gob.rsu.conductor.data.model.CommentList
import pe.gob.rsu.conductor.data.model.CommentSent
import pe.gob.rsu.conductor.data.model.CitizenTourSummary
import pe.gob.rsu.conductor.data.model.Envelope
import pe.gob.rsu.conductor.data.model.FinishRequest
import pe.gob.rsu.conductor.data.model.HistoryResponse
import pe.gob.rsu.conductor.data.model.Incident
import pe.gob.rsu.conductor.data.model.LoginRequest
import pe.gob.rsu.conductor.data.model.LoginResponse
import pe.gob.rsu.conductor.data.model.NullableEnvelope
import pe.gob.rsu.conductor.data.model.PauseRequest
import pe.gob.rsu.conductor.data.model.PointsRequest
import pe.gob.rsu.conductor.data.model.Programming
import pe.gob.rsu.conductor.data.model.RatingRequest
import pe.gob.rsu.conductor.data.model.RatingSummary
import pe.gob.rsu.conductor.data.model.RegisterRequest
import pe.gob.rsu.conductor.data.model.StoredResponse
import pe.gob.rsu.conductor.data.model.Tour
import pe.gob.rsu.conductor.data.model.TourDetail
import pe.gob.rsu.conductor.data.model.TourFollow
import pe.gob.rsu.conductor.data.model.TruckAlertRequest
import pe.gob.rsu.conductor.data.model.TruckAlertResponse
import pe.gob.rsu.conductor.data.model.Zone
import pe.gob.rsu.conductor.data.model.ZoneRequest
import retrofit2.Retrofit
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Streaming
import java.util.concurrent.TimeUnit

/** Servicios del sistema web que usa la app (ver docs/API_CONTRATO.md). */
interface RsuApi {
    @POST("login")
    suspend fun login(@Body body: LoginRequest): LoginResponse

    @POST("logout")
    suspend fun logout()

    @GET("programmings")
    suspend fun upcoming(): Envelope<List<Programming>>

    @GET("programmings/today")
    suspend fun today(): NullableEnvelope<Programming>

    @POST("programmings/{id}/tour/start")
    suspend fun startTour(@Path("id") programmingId: Long): Envelope<Tour>

    @POST("tours/{id}/points")
    suspend fun sendPoints(@Path("id") tourId: Long, @Body body: PointsRequest): StoredResponse

    @POST("tours/{id}/finish")
    suspend fun finishTour(@Path("id") tourId: Long, @Body body: FinishRequest): Envelope<Tour>

    @POST("tours/{id}/pause")
    suspend fun pauseTour(@Path("id") tourId: Long, @Body body: PauseRequest): Envelope<Tour>

    @POST("tours/{id}/resume")
    suspend fun resumeTour(@Path("id") tourId: Long): Envelope<Tour>

    /** Incidencia con foto opcional: va como formulario con archivo (multipart), no como JSON. */
    @Multipart
    @POST("tours/{id}/incidents")
    suspend fun reportIncident(@Path("id") tourId: Long, @Part parts: List<MultipartBody.Part>): Envelope<Incident>

    @GET("tours")
    suspend fun history(@Query("month") month: String): HistoryResponse

    @GET("tours/{id}")
    suspend fun tourDetail(@Path("id") tourId: Long): Envelope<TourDetail>

    @GET("tours/active")
    suspend fun activeTour(): NullableEnvelope<Tour>

    /** El recorrido para seguirlo en vivo (el ayudante mira el de su cuadrilla): solo los puntos nuevos desde `after`. */
    @GET("tours/{id}/track")
    suspend fun track(@Path("id") tourId: Long, @Query("after") after: Long): Envelope<TourFollow>

    // ---- Ciudadano (Avance 09) ----------------------------------------------------------------------------------------

    /** Registro del ciudadano: al terminar ya tiene la sesión abierta (responde lo mismo que el ingreso). */
    @POST("register")
    suspend fun register(@Body body: RegisterRequest): LoginResponse

    /** Las zonas que puede elegir un vecino, con su perímetro. Es pública: el registro la pide antes de tener sesión. */
    @GET("zones")
    suspend fun zones(): Envelope<List<Zone>>

    @GET("citizen/me")
    suspend fun citizenMe(): Envelope<Citizen>

    /** POST y no PATCH: el servidor en línea (IIS) solo deja pasar GET, HEAD y POST a PHP y respondía 405 a un PATCH. */
    @POST("citizen/me")
    suspend fun changeZone(@Body body: ZoneRequest): Envelope<Citizen>

    @GET("citizen/programmings")
    suspend fun citizenProgrammings(@Query("month") month: String): Envelope<List<CitizenProgramming>>

    @GET("citizen/programmings/{id}")
    suspend fun citizenProgramming(@Path("id") id: Long): Envelope<CitizenProgramming>

    @GET("citizen/tours")
    suspend fun citizenTours(@Query("month") month: String): Envelope<List<CitizenTourSummary>>

    @GET("citizen/tours/{id}")
    suspend fun citizenTour(@Path("id") tourId: Long, @Query("after") after: Long): Envelope<TourFollow>

    @POST("citizen/tours/{id}/rating")
    suspend fun rateTour(@Path("id") tourId: Long, @Body body: RatingRequest): Envelope<RatingSummary>

    /** Sus comentarios (los últimos 50) y cuántos le quedan por enviar esta hora. */
    @GET("citizen/comments")
    suspend fun citizenComments(): CommentList

    /** Comentario con hasta tres fotos: va como formulario con archivos (multipart), no como JSON. */
    @Multipart
    @POST("citizen/comments")
    suspend fun sendComment(@Part parts: List<MultipartBody.Part>): CommentSent

    /** Una foto de un comentario propio (JPEG o PNG): se lee entera para mostrarla, no se guarda en el teléfono. */
    @Streaming
    @GET("citizen/comments/{comment}/images/{image}")
    suspend fun commentImage(@Path("comment") commentId: Long, @Path("image") imageId: Long): ResponseBody

    // ---- Notificaciones push (Firebase) -------------------------------------------------------------------------------
    // El servidor en línea (IIS) solo deja pasar GET, HEAD y POST a PHP: «quitar» también se hace con POST.

    /** Registra el identificador de Firebase de este teléfono; responde el tema de su zona. */
    @POST("citizen/devices")
    suspend fun registerDevice(@Body body: DeviceRequest): DeviceRegistrationResponse

    /** Al cerrar sesión: el servidor olvida ese teléfono (y la casa del aviso si no le queda ninguno). */
    @POST("citizen/devices/unregister")
    suspend fun unregisterDevice(@Body body: DeviceRequest)

    @GET("citizen/truck-alert")
    suspend fun truckAlert(): TruckAlertResponse

    @POST("citizen/truck-alert")
    suspend fun setTruckAlert(@Body body: TruckAlertRequest): TruckAlertResponse

    @POST("citizen/truck-alert/cancel")
    suspend fun cancelTruckAlert(): TruckAlertResponse
}

object ApiClient {
    val json = Json {
        ignoreUnknownKeys = true
        // Los valores por defecto (p. ej. device_name del login) también viajan al servidor.
        encodeDefaults = true
        explicitNulls = false
        coerceInputValues = true
    }

    fun create(baseUrl: String, token: () -> String?, onUnauthorized: () -> Unit): RsuApi {
        val http = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val request = chain.request().newBuilder().header("Accept", "application/json")
                token()?.let { request.header("Authorization", "Bearer $it") }
                val response = chain.proceed(request.build())
                // Un 401 fuera del login significa que el token ya no vale: se cierra la sesión.
                if (response.code == 401 && !chain.request().url.encodedPath.endsWith("/login")) onUnauthorized()
                response
            }
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()

        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(http)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(RsuApi::class.java)
    }
}
