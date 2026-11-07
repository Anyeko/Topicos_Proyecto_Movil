package pe.gob.rsu.conductor.data

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import pe.gob.rsu.conductor.data.api.ApiClient
import pe.gob.rsu.conductor.data.api.RsuApi
import pe.gob.rsu.conductor.data.model.Driver
import pe.gob.rsu.conductor.data.model.IncidentDraft
import pe.gob.rsu.conductor.data.model.IncidentType
import pe.gob.rsu.conductor.data.model.PauseReason
import pe.gob.rsu.conductor.data.model.TrackPoint
import pe.gob.rsu.conductor.data.repo.ApiException
import pe.gob.rsu.conductor.data.repo.RemoteRepository
import pe.gob.rsu.conductor.data.session.SessionStorage
import java.time.YearMonth

/** Una sesión en memoria. */
private class MemorySession : SessionStorage {
    var token: String? = null
    var driver: Driver? = null

    override suspend fun save(token: String, driver: Driver) {
        this.token = token
        this.driver = driver
    }

    override suspend fun clear() {
        token = null
        driver = null
    }
}

/**
 * La app hablando con un servidor simulado que responde exactamente lo que responde la API de Laravel (ver
 * docs/API_CONTRATO.md). Cubre sobre todo lo que no debe cerrar la app: respuestas con `"data": null`, errores del servidor
 * y cuerpos que no se entienden.
 */
class RemoteRepositoryTest {
    private lateinit var server: MockWebServer
    private lateinit var session: MemorySession
    private lateinit var api: RsuApi
    private lateinit var repository: RemoteRepository
    private var unauthorized = 0

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        session = MemorySession()
        api = ApiClient.create(server.url("/api/v1/").toString(), { session.token }, { unauthorized++ })
        repository = RemoteRepository(api, session)
    }

    @After
    fun tearDown() {
        runCatching { server.shutdown() }
    }

    private fun reply(body: String, code: Int = 200) {
        server.enqueue(MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body))
    }

    private val programming = """
        {"data":{"id":41,"date":"2026-11-07","status":"programado",
         "zone":{"id":1,"name":"Zona Norte","place":"José Leonardo Ortiz · Chiclayo"},
         "vehicle":{"id":1,"name":"Camión 01","plate":"ABC-123"},
         "schedule":{"id":1,"name":"Mañana","start":"04:00","end":"12:00"},
         "crew":[
           {"id":12,"name":"Juan Pérez","role":"driver","you":true,"presence":{"state":"in","time":"05:48"}},
           {"id":18,"name":"Luis García","role":"assistant","you":false,"presence":{"state":"none","time":null}}],
         "all_present":false,"can_start":false,"blocked_reason":"Falta marcar asistencia: Luis García.","tour":null}}
    """.trimIndent()

    // ---- Lo que antes cerraba la app ------------------------------------------------------------------------------------

    @Test
    fun `hoy sin recorrido programado responde null y no cierra la app`() = runTest {
        reply("""{"data":null}""")

        assertNull(repository.today())
    }

    @Test
    fun `el recorrido en curso puede ser null`() = runBlocking {
        reply("""{"data":null}""")

        assertNull(api.activeTour().data)
    }

    @Test
    fun `hay recorrido en curso`() = runBlocking {
        reply("""{"data":{"id":77,"programming_id":41,"started_at":"2026-11-07T05:56:10-05:00","finished_at":null,"observation":null,"distance_m":0}}""")

        val tour = api.activeTour().data
        assertNotNull(tour)
        assertEquals(77L, tour!!.id)
        assertNull(tour.finishedAt)
    }

    @Test
    fun `una respuesta que la app no entiende se avisa como error y no la cierra`() = runTest {
        reply("""{"data":"esto no es una programacion"}""")
        reply("<html><body>Error del servidor</body></html>")

        for (attempt in 1..2) {
            try {
                repository.today()
                fail("Debía avisar el error")
            } catch (e: ApiException) {
                assertEquals("El sistema respondió algo que la app no entiende. Intente de nuevo o avise a soporte.", e.message)
            }
        }
    }

    // ---- Lectura de las respuestas --------------------------------------------------------------------------------------

    @Test
    fun `hoy con programacion trae el personal con su asistencia y el motivo del bloqueo`() = runTest {
        reply(programming)

        val p = repository.today()!!
        assertEquals(41L, p.id)
        assertEquals("José Leonardo Ortiz · Chiclayo", p.zone.place)
        assertEquals("04:00", p.schedule.start)
        assertEquals(listOf("Juan Pérez", "Luis García"), p.crew.map { it.name })
        assertTrue(p.crew[0].present)
        assertFalse(p.crew[1].present)
        assertFalse(p.canStart)
        assertEquals("Falta marcar asistencia: Luis García.", p.blockedReason)
        assertNull(p.tour)
    }

    @Test
    fun `las proximas pueden venir vacias`() = runTest {
        reply("""{"data":[]}""")

        assertTrue(repository.upcoming().isEmpty())
    }

    @Test
    fun `el historial trae los recorridos y sus totales`() = runTest {
        reply(
            """{"data":[{"id":77,"programming_id":41,"date":"2026-11-07","started_at":"2026-11-07T05:56:10-05:00",
              "finished_at":"2026-11-07T13:57:00-05:00","zone":{"id":1,"name":"Zona Norte","place":null},
              "vehicle":{"id":1,"name":"Camión 01","plate":"ABC-123"},"distance_m":34800,"duration_s":28850,"status":"completado"}],
              "summary":{"tours":1,"seconds":28850,"distance_m":34800}}""",
        )

        val history = repository.history(YearMonth.of(2026, 11))
        assertEquals(1, history.data.size)
        assertEquals(34_800L, history.data[0].distanceM)
        assertEquals(1, history.summary.tours)
        assertEquals("/api/v1/tours?month=2026-11", server.takeRequest().path)
    }

    @Test
    fun `el detalle trae la ruta y el personal`() = runTest {
        reply(
            """{"data":{"id":77,"programming_id":41,"date":"2026-11-07","started_at":"2026-11-07T05:56:10-05:00",
              "finished_at":"2026-11-07T13:57:00-05:00","zone":{"id":1,"name":"Zona Norte"},
              "vehicle":{"id":1,"name":"Camión 01","plate":"ABC-123"},
              "schedule":{"id":1,"name":"Mañana","start":"04:00","end":"12:00"},
              "crew":[{"id":12,"name":"Juan Pérez","role":"driver","you":true}],
              "observation":"Sin incidencias.","distance_m":680,"duration_s":28850,"status":"completado",
              "points":[{"latitude":-6.7519983,"longitude":-79.84672,"accuracy":5,"speed":0,"recorded_at":"2026-11-07T05:56:15-05:00"},
                        {"latitude":-6.7519983,"longitude":-79.8464434,"accuracy":null,"speed":null,"recorded_at":"2026-11-07T05:56:20-05:00"}]}}""",
        )

        val detail = repository.tourDetail(77)
        assertEquals("Sin incidencias.", detail.observation)
        assertEquals(2, detail.points.size)
        assertNull(detail.points[1].accuracy)
        assertEquals("Juan Pérez", detail.crew.single().name)
    }

    // ---- Lo que la app envía ---------------------------------------------------------------------------------------------

    @Test
    fun `el ingreso guarda la sesion y las siguientes llamadas llevan el token`() = runTest {
        reply(
            """{"token":"7|abc","driver":{"id":12,"name":"Juan","lastname":"Pérez","full_name":"Juan Pérez","dni":"12345678",
              "email":"juan.perez@rsu.test","phone":"987654321","license":"Q12345678"}}""",
        )
        reply("""{"data":[]}""")

        val driver = repository.login("  juan.perez@rsu.test ", "clave")
        repository.upcoming()

        assertEquals("Juan Pérez", driver.fullName)
        assertEquals("7|abc", session.token)

        val login = server.takeRequest()
        assertEquals("POST", login.method)
        assertEquals("/api/v1/login", login.path)
        assertNull(login.getHeader("Authorization"))
        assertEquals("application/json", login.getHeader("Accept"))
        val body = login.body.readUtf8()
        assertTrue(body, body.contains(""""email":"juan.perez@rsu.test""""))
        assertTrue(body, body.contains(""""device_name":"app-conductor""""))

        assertEquals("Bearer 7|abc", server.takeRequest().getHeader("Authorization"))
    }

    @Test
    fun `iniciar el recorrido pide la ruta correcta y devuelve el recorrido`() = runTest {
        reply("""{"data":{"id":77,"programming_id":41,"started_at":"2026-11-07T05:56:10-05:00","finished_at":null,"observation":null,"distance_m":0}}""", 201)

        val tour = repository.startTour(41)

        assertEquals(77L, tour.id)
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/api/v1/programmings/41/tour/start", request.path)
    }

    @Test
    fun `los puntos GPS se envian por lotes con su instante`() = runTest {
        reply("""{"stored":2}""", 201)

        repository.sendPoints(77, listOf(TrackPoint(-6.7835, -79.8466, 5f, 8.25f, "2026-11-07T10:56:15.250Z"), TrackPoint(-6.7836, -79.8465, null, null, "2026-11-07T10:56:20.250Z")))

        val request = server.takeRequest()
        assertEquals("/api/v1/tours/77/points", request.path)
        val body = request.body.readUtf8()
        assertTrue(body, body.contains(""""latitude":-6.7835"""))
        assertTrue(body, body.contains(""""recorded_at":"2026-11-07T10:56:15.250Z""""))
        assertTrue(body, body.contains(""""accuracy":5.0"""))
    }

    @Test
    fun `finalizar envia la observacion sin espacios sobrantes`() = runTest {
        reply("""{"data":{"id":77,"programming_id":41,"started_at":"2026-11-07T05:56:10-05:00","finished_at":"2026-11-07T13:57:00-05:00","observation":"Sin incidencias.","distance_m":680}}""")

        val tour = repository.finishTour(77, "  Sin incidencias.  ")

        assertEquals("Sin incidencias.", tour.observation)
        assertEquals(680L, tour.distanceM)
        assertEquals("""{"observation":"Sin incidencias."}""", server.takeRequest().body.readUtf8())
    }

    // ---- Pausa e incidencias ---------------------------------------------------------------------------------------------

    private val pausedTour = """{"data":{"id":77,"programming_id":41,"started_at":"2026-11-07T05:56:10-05:00","finished_at":null,"observation":null,
        "distance_m":0,"paused_at":"2026-11-07T09:30:00-05:00","pause_reason":"almuerzo","paused_s":0,"incidents_count":2}}"""

    @Test
    fun `pausar envia el motivo y devuelve el recorrido en pausa`() = runTest {
        reply(pausedTour, 201)

        val tour = repository.pauseTour(77, PauseReason.LUNCH)

        assertTrue(tour.isPaused)
        assertEquals("almuerzo", tour.pauseReason)
        assertEquals(2, tour.incidentsCount)
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/api/v1/tours/77/pause", request.path)
        assertEquals("""{"reason":"almuerzo"}""", request.body.readUtf8())
    }

    @Test
    fun `reanudar es un POST sin cuerpo y el recorrido vuelve a su marcha`() = runTest {
        reply("""{"data":{"id":77,"programming_id":41,"started_at":"2026-11-07T05:56:10-05:00","finished_at":null,"distance_m":0,"paused_at":null,"pause_reason":null,"paused_s":2700}}""")

        val tour = repository.resumeTour(77)

        assertFalse(tour.isPaused)
        assertEquals(2700L, tour.pausedS)
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/api/v1/tours/77/resume", request.path)
        // IIS rechaza un POST sin Content-Length: la app siempre lo manda.
        assertEquals("0", request.getHeader("Content-Length"))
    }

    @Test
    fun `una incidencia con foto y ubicacion se envia como formulario con archivo`() = runTest {
        reply("""{"data":{"id":5,"type":"via_bloqueada","type_label":"Vía bloqueada","note":"Obras","latitude":-6.7835,"longitude":-79.8466,"reported_at":"2026-11-07T09:30:00-05:00","has_photo":true}}""", 201)
        val photo = ByteArray(2048) { (it % 251).toByte() }

        val incident = repository.reportIncident(
            77,
            IncidentDraft(IncidentType.BLOCKED_ROAD, "  Obras  ", -6.7835, -79.8466, photo, "3f1d0c5e-8f0a-4c35-9a52-0b7b8a1e6d11", "2026-11-07T14:30:00Z"),
        )

        assertEquals(5L, incident.id)
        assertEquals("Vía bloqueada", incident.typeLabel)
        assertTrue(incident.hasPhoto)
        assertTrue(incident.hasLocation)

        val request = server.takeRequest()
        assertEquals("/api/v1/tours/77/incidents", request.path)
        assertTrue(request.getHeader("Content-Type")!!.startsWith("multipart/form-data"))
        val body = request.body.readUtf8()
        assertTrue(body, body.contains("""name="type""""))
        assertTrue(body, body.contains("via_bloqueada"))
        assertTrue(body, body.contains("""name="note""""))
        assertTrue("la nota va sin espacios sobrantes", body.contains("\r\n\r\nObras\r\n"))
        // Siete decimales y punto decimal, nunca notación científica ni coma.
        assertTrue(body, body.contains("-6.7835000"))
        assertTrue(body, body.contains("-79.8466000"))
        assertTrue(body, body.contains("""name="client_uuid""""))
        assertTrue(body, body.contains("3f1d0c5e-8f0a-4c35-9a52-0b7b8a1e6d11"))
        assertTrue(body, body.contains("""name="reported_at""""))
        assertTrue(body, body.contains("""name="photo"; filename="incidencia.jpg""""))
        assertTrue(body, body.contains("Content-Type: image/jpeg"))
    }

    @Test
    fun `una incidencia sin foto, sin ubicacion y sin nota solo manda lo necesario`() = runTest {
        reply("""{"data":{"id":6,"type":"otro","type_label":"Otro","reported_at":"2026-11-07T09:30:00-05:00","has_photo":false}}""", 201)

        val incident = repository.reportIncident(77, IncidentDraft(IncidentType.OTHER, "   ", null, null, null, "11111111-2222-4333-8444-555555555555", "2026-11-07T14:30:00Z"))

        assertFalse(incident.hasPhoto)
        assertFalse(incident.hasLocation)
        val body = server.takeRequest().body.readUtf8()
        assertTrue(body, body.contains("""name="type""""))
        assertFalse(body, body.contains("""name="note""""))
        assertFalse(body, body.contains("""name="latitude""""))
        assertFalse(body, body.contains("""name="longitude""""))
        assertFalse(body, body.contains("""name="photo""""))
    }

    @Test
    fun `si el servidor rechaza la incidencia se muestra su mensaje`() = runTest {
        reply("""{"message":"El recorrido ya fue finalizado."}""", 422)

        try {
            repository.reportIncident(77, IncidentDraft(IncidentType.ACCIDENT, "", null, null, null, "11111111-2222-4333-8444-555555555555", "2026-11-07T14:30:00Z"))
            fail("Debía avisar el error")
        } catch (e: ApiException) {
            assertEquals("El recorrido ya fue finalizado.", e.message)
        }
    }

    @Test
    fun `el detalle trae las pausas, las incidencias y cuanto fue dentro de la zona`() = runTest {
        reply(
            """{"data":{"id":77,"programming_id":41,"date":"2026-11-07","started_at":"2026-11-07T05:56:10-05:00",
              "finished_at":"2026-11-07T13:57:00-05:00","zone":{"id":1,"name":"Zona Norte","polygon":[[-6.78,-79.85],[-6.78,-79.84],[-6.79,-79.845]]},
              "vehicle":{"id":1,"name":"Camión 01","plate":"ABC-123"},"observation":"Listo","distance_m":680,"duration_s":28850,"status":"completado",
              "paused_s":2700,"moving_s":26150,"inside_zone_pct":96,
              "pauses":[{"reason":"almuerzo","reason_label":"Almuerzo o descanso","started_at":"2026-11-07T11:00:00-05:00","ended_at":"2026-11-07T11:45:00-05:00","seconds":2700}],
              "incidents":[{"id":5,"type":"via_bloqueada","type_label":"Vía bloqueada","note":"Obras","latitude":-6.7835,"longitude":-79.8466,"reported_at":"2026-11-07T09:30:00-05:00","has_photo":true},
                           {"id":6,"type":"otro","type_label":"Otro","note":null,"latitude":null,"longitude":null,"reported_at":"2026-11-07T10:00:00-05:00","has_photo":false}],
              "points":[]}}""",
        )

        val detail = repository.tourDetail(77)

        assertEquals(2700L, detail.pausedS)
        assertEquals(26150L, detail.movingS)
        assertEquals(96, detail.insideZonePct)
        assertEquals("Almuerzo o descanso", detail.pauses.single().reasonLabel)
        assertEquals(listOf("Vía bloqueada", "Otro"), detail.incidents.map { it.typeLabel })
        assertTrue(detail.incidents[0].hasLocation)
        assertFalse(detail.incidents[1].hasLocation)
        assertEquals(3, detail.zone.outline.size)
    }

    @Test
    fun `un detalle de un sistema anterior, sin esos campos, se lee igual`() = runTest {
        reply(
            """{"data":{"id":77,"programming_id":41,"date":"2026-11-07","started_at":"2026-11-07T05:56:10-05:00","finished_at":"2026-11-07T13:57:00-05:00",
              "zone":{"id":1,"name":"Zona Norte"},"vehicle":{"id":1,"name":"Camión 01","plate":"ABC-123"},"distance_m":680,"duration_s":28850,"points":[]}}""",
        )

        val detail = repository.tourDetail(77)

        assertNull(detail.insideZonePct)
        assertTrue(detail.pauses.isEmpty())
        assertTrue(detail.incidents.isEmpty())
        assertEquals(0L, detail.pausedS)
    }

    // ---- Errores ---------------------------------------------------------------------------------------------------------

    @Test
    fun `el mensaje del servidor se muestra tal cual`() = runTest {
        reply("""{"message":"Falta marcar asistencia: Luis García."}""", 422)

        try {
            repository.startTour(41)
            fail("Debía avisar el error")
        } catch (e: ApiException) {
            assertEquals("Falta marcar asistencia: Luis García.", e.message)
            assertEquals(422, e.code)
        }
    }

    @Test
    fun `en una validacion se muestra el primer error`() = runTest {
        reply("""{"message":"The given data was invalid.","errors":{"observation":["La observación es obligatoria."]}}""", 422)

        try {
            repository.finishTour(77, "")
            fail("Debía avisar el error")
        } catch (e: ApiException) {
            assertEquals("La observación es obligatoria.", e.message)
        }
    }

    @Test
    fun `una sesion vencida avisa para volver al ingreso`() = runTest {
        reply("""{"message":"Su sesión terminó. Ingrese de nuevo."}""", 401)

        try {
            repository.today()
            fail("Debía avisar el error")
        } catch (e: ApiException) {
            assertEquals(401, e.code)
        }
        assertEquals(1, unauthorized)
    }

    @Test
    fun `un correo o clave incorrectos en el ingreso no cierran la sesion`() = runTest {
        reply("""{"message":"Correo o contraseña incorrectos.","errors":{"email":["Correo o contraseña incorrectos."]}}""", 422)

        try {
            repository.login("juan.perez@rsu.test", "mala")
            fail("Debía avisar el error")
        } catch (e: ApiException) {
            assertEquals("Correo o contraseña incorrectos.", e.message)
        }
        assertEquals(0, unauthorized)
        assertNull(session.token)
    }

    @Test
    fun `sin conexion se avisa y no se cierra la app`() = runTest {
        server.shutdown()

        try {
            repository.today()
            fail("Debía avisar el error")
        } catch (e: ApiException) {
            assertEquals("No se pudo conectar con el sistema. Revise su conexión a internet e intente de nuevo.", e.message)
        }
    }

    @Test
    fun `cerrar sesion limpia la sesion aunque el servidor no responda`() = runTest {
        session.save("7|abc", Driver(12, "Juan", "Pérez", "Juan Pérez", email = "j@rsu.test"))
        server.shutdown()

        repository.logout()

        assertNull(session.token)
        assertNull(session.driver)
    }
}
