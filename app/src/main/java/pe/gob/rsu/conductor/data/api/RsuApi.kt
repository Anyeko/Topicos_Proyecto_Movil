package pe.gob.rsu.conductor.data.api

import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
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
import pe.gob.rsu.conductor.data.model.StoredResponse
import pe.gob.rsu.conductor.data.model.Tour
import pe.gob.rsu.conductor.data.model.TourDetail
import retrofit2.Retrofit
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query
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
