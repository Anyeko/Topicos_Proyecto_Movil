package pe.gob.rsu.conductor.data

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import pe.gob.rsu.conductor.data.api.ApiClient
import pe.gob.rsu.conductor.data.model.RegisterRequest
import pe.gob.rsu.conductor.data.model.Role
import pe.gob.rsu.conductor.data.repo.ApiException
import pe.gob.rsu.conductor.data.repo.RemoteRepository
import java.time.YearMonth

/**
 * La app hablando con un servidor simulado que responde lo que responde la API de Laravel para el ayudante y el ciudadano (ver
 * docs/API_CONTRATO.md): el ingreso por rol, el registro, las zonas públicas, las programaciones y el seguimiento del recorrido
 * de la zona y su calificación.
 */
class CitizenRepositoryTest {
    private lateinit var server: MockWebServer
    private lateinit var session: MemorySession
    private lateinit var repository: RemoteRepository
    private var unauthorized = 0

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        session = MemorySession()
        val api = ApiClient.create(server.url("/api/v1/").toString(), { session.token }, { unauthorized++ })
        repository = RemoteRepository(api, session)
    }

    @After
    fun tearDown() {
        runCatching { server.shutdown() }
    }

    private fun reply(body: String, code: Int = 200) {
        server.enqueue(MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body))
    }

    private val citizenLogin = """
        {"token":"9|k","role":"citizen","citizen":{"id":4,"dni":"71234567","name":"Ana","lastname":"Quispe","full_name":"Ana Quispe",
         "email":"ana@correo.com","zone":{"id":1,"name":"Zona Norte"}}}
    """.trimIndent()

    // ---- Ingreso y registro -----------------------------------------------------------------------------------------------------

    @Test
    fun `el ingreso de un ciudadano guarda la sesion con su tipo de cuenta`() = runTest {
        reply(citizenLogin)

        val account = repository.login("ana@correo.com", "clave")

        assertEquals(Role.CITIZEN, account.role)
        assertEquals("Ana Quispe", account.citizen?.fullName)
        assertNull(account.driver)
        assertEquals("9|k", session.token)
        assertEquals(Role.CITIZEN, session.account?.role)
        assertEquals("Zona Norte", session.account?.citizen?.zone?.name)
    }

    @Test
    fun `el ingreso de un ayudante guarda la sesion como ayudante`() = runTest {
        reply("""{"token":"8|a","role":"assistant","driver":{"id":18,"name":"Luis","full_name":"Luis García","email":"l@rsu.test"}}""")

        val account = repository.login("l@rsu.test", "clave")

        assertEquals(Role.ASSISTANT, account.role)
        assertEquals("Luis García", account.driver?.fullName)
        assertEquals(Role.ASSISTANT, session.account?.role)
    }

    @Test
    fun `un ingreso de ciudadano sin sus datos no cierra la app y se avisa`() = runTest {
        reply("""{"token":"9|k","role":"citizen"}""")

        try {
            repository.login("ana@correo.com", "clave")
            fail("Debía avisar el error")
        } catch (e: ApiException) {
            assertEquals("El sistema respondió algo que la app no entiende. Intente de nuevo o avise a soporte.", e.message)
        }
        // La sesión no queda a medias.
        assertNull(session.token)
    }

    @Test
    fun `el registro envia los datos y deja la sesion abierta`() = runTest {
        reply(citizenLogin, 201)

        val account = repository.register(RegisterRequest("71234567", "Ana", "Quispe", "ana@correo.com", "clave-segura", 1))

        assertEquals(Role.CITIZEN, account.role)
        assertEquals("9|k", session.token)
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/api/v1/register", request.path)
        // Es pública: todavía no hay sesión.
        assertNull(request.getHeader("Authorization"))
        val body = request.body.readUtf8()
        assertTrue(body, body.contains(""""dni":"71234567""""))
        assertTrue(body, body.contains(""""email":"ana@correo.com""""))
        assertTrue(body, body.contains(""""zone_id":1"""))
    }

    @Test
    fun `un DNI repetido se muestra con el mensaje del sistema`() = runTest {
        reply("""{"message":"Ya existe una cuenta con ese DNI.","errors":{"dni":["Ya existe una cuenta con ese DNI."]}}""", 422)

        try {
            repository.register(RegisterRequest("71234567", "Ana", "Quispe", "ana@correo.com", "clave-segura", 1))
            fail("Debía avisar el error")
        } catch (e: ApiException) {
            assertEquals("Ya existe una cuenta con ese DNI.", e.message)
            assertEquals(422, e.code)
        }
        assertNull(session.token)
    }

    // ---- Zonas ---------------------------------------------------------------------------------------------------------------

    @Test
    fun `las zonas se piden sin sesion y traen su perimetro y lo que comprenden`() = runTest {
        reply(
            """
            {"data":[{"id":1,"name":"Zona Norte","place":"José Leonardo Ortiz · Chiclayo","description":"Comprende los sectores A, B, C y D","area_km2":2.41,
              "polygon":[[-6.76,-79.845],[-6.756,-79.845],[-6.756,-79.84]]},
             {"id":2,"name":"Zona Sur","place":null,"description":null,"area_km2":1.2,"polygon":[]}]}
            """.trimIndent(),
        )

        val zones = repository.zones()

        assertEquals(listOf("Zona Norte", "Zona Sur"), zones.map { it.name })
        assertEquals(3, zones[0].outline.size)
        assertEquals("Comprende los sectores A, B, C y D", zones[0].description)
        assertTrue(zones[1].outline.isEmpty())
        val request = server.takeRequest()
        assertEquals("/api/v1/zones", request.path)
        assertNull(request.getHeader("Authorization"))
    }

    @Test
    fun `cambiar de zona manda la zona elegida`() = runTest {
        reply("""{"data":{"id":4,"name":"Ana","full_name":"Ana","email":"a@b.c","zone":{"id":3,"name":"Zona Sur"}}}""")

        val citizen = repository.changeZone(3)

        assertEquals("Zona Sur", citizen.zone?.name)
        val request = server.takeRequest()
        assertEquals("PATCH", request.method)
        assertEquals("/api/v1/citizen/me", request.path)
        assertEquals("""{"zone_id":3}""", request.body.readUtf8())
    }

    // ---- Programaciones de mi zona --------------------------------------------------------------------------------------------

    @Test
    fun `las programaciones de la zona se piden por mes`() = runTest {
        session.token = "9|k"
        reply(
            """
            {"data":[
              {"id":1,"date":"2026-11-02","status":"programado","zone":{"id":1,"name":"Zona Norte"},"schedule":{"id":1,"name":"Mañana","start":"06:00","end":"14:00"},"tour":null},
              {"id":2,"date":"2026-11-04","status":"programado","zone":{"id":1,"name":"Zona Norte"},"schedule":{"id":1,"name":"Mañana","start":"06:00","end":"14:00"},
               "tour":{"id":9,"state":"running","started_at":"2026-11-04T06:05:00-05:00","finished_at":null}}]}
            """.trimIndent(),
        )

        val list = repository.programmings(YearMonth.of(2026, 11))

        assertEquals(2, list.size)
        assertNull(list[0].tour)
        assertEquals(9L, list[1].liveTour?.id)
        val request = server.takeRequest()
        assertEquals("/api/v1/citizen/programmings?month=2026-11", request.path)
        assertEquals("Bearer 9|k", request.getHeader("Authorization"))
    }

    @Test
    fun `sin zona el sistema pide elegirla y la app muestra ese mensaje`() = runTest {
        reply("""{"message":"Elija la zona donde vive para ver sus programaciones."}""", 422)

        try {
            repository.programmings(YearMonth.of(2026, 11))
            fail("Debía avisar el error")
        } catch (e: ApiException) {
            assertEquals("Elija la zona donde vive para ver sus programaciones.", e.message)
        }
    }

    @Test
    fun `una programacion de otra zona responde como si no existiera`() = runTest {
        reply("""{"message":"No se encontró lo que busca."}""", 404)

        try {
            repository.programming(999)
            fail("Debía avisar el error")
        } catch (e: ApiException) {
            assertEquals("No se encontró lo que busca.", e.message)
            assertEquals(404, e.code)
        }
    }

    // ---- Historial, seguimiento y calificación ---------------------------------------------------------------------------------

    @Test
    fun `el historial trae el promedio y la cantidad de calificaciones de cada recorrido`() = runTest {
        reply(
            """
            {"data":[{"id":77,"programming_id":41,"date":"2026-10-23","started_at":"2026-10-23T06:08:00-05:00","finished_at":"2026-10-23T13:48:00-05:00",
              "zone":{"id":1,"name":"Zona Norte"},"schedule":{"id":1,"name":"Mañana","start":"06:00","end":"14:00"},
              "vehicle":{"id":1,"name":"Camión 01","plate":"ABC-123"},"distance_m":28000,"duration_s":27600,
              "rating":{"average":4.5,"count":124,"mine":null}}]}
            """.trimIndent(),
        )

        val tours = repository.tours(YearMonth.of(2026, 10))

        assertEquals(1, tours.size)
        assertEquals(4.5, tours[0].rating.average!!, 0.0001)
        assertEquals(124, tours[0].rating.count)
        assertNull(tours[0].rating.mine)
        assertEquals("/api/v1/citizen/tours?month=2026-10", server.takeRequest().path)
    }

    private val follow = """
        {"data":{"id":9,"programming_id":41,"date":"2026-11-07","state":"running","started_at":"2026-11-07T06:05:00-05:00","elapsed_s":1500,
         "zone":{"id":1,"name":"Zona Norte"},"vehicle":{"id":1,"name":"Camión 01","plate":"ABC-123"},
         "schedule":{"id":1,"name":"Mañana","start":"06:00","end":"14:00"},"points":[{"id":6,"latitude":-6.757,"longitude":-79.842,"recorded_at":"2026-11-07T06:25:00-05:00"}],
         "has_more":false}}
    """.trimIndent()

    @Test
    fun `el seguimiento pide solo los puntos posteriores al ultimo que se tiene`() = runTest {
        reply(follow)

        val tour = repository.follow(9, after = 5)

        assertEquals(1, tour.points.size)
        assertEquals(6L, tour.points[0].id)
        assertEquals("/api/v1/citizen/tours/9?after=5", server.takeRequest().path)
    }

    @Test
    fun `el ayudante sigue el recorrido por la ruta del personal`() = runTest {
        reply(follow)

        repository.track(9, after = 0)

        assertEquals("/api/v1/tours/9/track?after=0", server.takeRequest().path)
    }

    @Test
    fun `calificar envia las estrellas y el comentario y devuelve el promedio`() = runTest {
        reply("""{"data":{"average":4.3,"count":3,"mine":{"stars":4,"comment":"Buen servicio","rated_at":"2026-11-07T14:00:00-05:00"}}}""", 201)

        val summary = repository.rate(9, 4, "  Buen servicio ")

        assertEquals(4.3, summary.average!!, 0.0001)
        assertEquals(3, summary.count)
        assertEquals(4, summary.mine?.stars)
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/api/v1/citizen/tours/9/rating", request.path)
        // El comentario se envía sin espacios de más.
        assertEquals("""{"stars":4,"comment":"Buen servicio"}""", request.body.readUtf8())
    }

    @Test
    fun `calificar sin comentario no lo envia`() = runTest {
        reply("""{"data":{"average":5,"count":1,"mine":{"stars":5}}}""", 201)

        repository.rate(9, 5, "   ")

        assertEquals("""{"stars":5}""", server.takeRequest().body.readUtf8())
    }

    @Test
    fun `calificar un recorrido que no termino muestra el aviso del sistema`() = runTest {
        reply("""{"message":"Solo puede calificar el servicio cuando el recorrido ya terminó."}""", 422)

        try {
            repository.rate(9, 5, "")
            fail("Debía avisar el error")
        } catch (e: ApiException) {
            assertEquals("Solo puede calificar el servicio cuando el recorrido ya terminó.", e.message)
        }
    }

    // ---- Sesión ---------------------------------------------------------------------------------------------------------------

    @Test
    fun `una sesion vencida del ciudadano avisa para volver al ingreso`() = runTest {
        session.token = "9|k"
        reply("""{"message":"Su sesión terminó. Ingrese de nuevo."}""", 401)

        try {
            repository.programmings(YearMonth.of(2026, 11))
            fail("Debía avisar el error")
        } catch (e: ApiException) {
            assertEquals(401, e.code)
        }
        assertEquals(1, unauthorized)
    }

    @Test
    fun `un ciudadano sin permiso en una parte del personal ve el aviso`() = runTest {
        session.token = "9|k"
        reply("""{"message":"Su cuenta no tiene perfil de conductor ni de ayudante."}""", 403)

        try {
            repository.upcoming()
            fail("Debía avisar el error")
        } catch (e: ApiException) {
            assertEquals("Su cuenta no tiene perfil de conductor ni de ayudante.", e.message)
            assertFalse(e.message!!.isEmpty())
        }
    }
}
