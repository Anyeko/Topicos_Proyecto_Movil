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
import pe.gob.rsu.conductor.data.model.CommentLocation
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
        // POST y no PATCH: el servidor en línea (IIS) solo deja pasar GET, HEAD y POST a PHP.
        assertEquals("POST", request.method)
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

    // ---- Notificaciones push: el teléfono y el aviso «se acerca el camión» ----------------------------------------------------

    @Test
    fun `registrar el telefono envia el identificador y trae el tema de la zona`() = runTest {
        session.token = "9|k"
        reply("""{"data":{"topic":"zona-4","enabled":true}}""")

        val registration = repository.registerDevice("fcm-token-0123456789abcdef")

        assertEquals("zona-4", registration.topic)
        assertTrue(registration.enabled)
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/api/v1/citizen/devices", request.path)
        assertEquals("""{"token":"fcm-token-0123456789abcdef"}""", request.body.readUtf8())
    }

    @Test
    fun `sin zona o sin firebase en el servidor el registro lo dice`() = runTest {
        session.token = "9|k"
        reply("""{"data":{"topic":null,"enabled":false}}""")

        val registration = repository.registerDevice("fcm-token-0123456789abcdef")

        assertNull(registration.topic)
        assertFalse(registration.enabled)
    }

    @Test
    fun `al cerrar sesion se le dice al servidor que olvide el telefono con un POST`() = runTest {
        session.token = "9|k"
        reply("", 204)

        repository.unregisterDevice("fcm-token-0123456789abcdef")

        val request = server.takeRequest()
        // IIS solo deja pasar GET, HEAD y POST a PHP.
        assertEquals("POST", request.method)
        assertEquals("/api/v1/citizen/devices/unregister", request.path)
        assertEquals("""{"token":"fcm-token-0123456789abcdef"}""", request.body.readUtf8())
    }

    @Test
    fun `el aviso activo trae la distancia y si ya se le aviso`() = runTest {
        session.token = "9|k"
        reply("""{"data":{"active":true,"radius_m":300,"valid_on":"2026-11-30","notified":false,"options":[200,300,500,1000],"enabled":true}}""")

        val alert = repository.truckAlert()

        assertTrue(alert.active)
        assertEquals(300, alert.radiusM)
        assertFalse(alert.notified)
        assertEquals(listOf(200, 300, 500, 1000), alert.options)
        assertTrue(alert.enabled)
        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/api/v1/citizen/truck-alert", request.path)
    }

    @Test
    fun `activar el aviso envia la casa aproximada y la distancia en metros`() = runTest {
        session.token = "9|k"
        reply("""{"data":{"active":true,"radius_m":500,"valid_on":"2026-11-30","notified":false,"options":[200,300,500,1000],"enabled":true}}""", 201)

        val alert = repository.setTruckAlert(-6.759, -79.842, 500)

        assertTrue(alert.active)
        assertEquals(500, alert.radiusM)
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/api/v1/citizen/truck-alert", request.path)
        assertEquals("""{"latitude":-6.759,"longitude":-79.842,"radius_m":500}""", request.body.readUtf8())
    }

    @Test
    fun `quitar el aviso es un POST y deja el aviso inactivo`() = runTest {
        session.token = "9|k"
        reply("""{"data":{"active":false,"radius_m":null,"valid_on":null,"notified":false,"options":[200,300,500,1000],"enabled":true}}""")

        val alert = repository.cancelTruckAlert()

        assertFalse(alert.active)
        assertNull(alert.radiusM)
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/api/v1/citizen/truck-alert/cancel", request.path)
    }

    @Test
    fun `si el servidor rechaza el aviso se muestra su mensaje`() = runTest {
        session.token = "9|k"
        reply("""{"message":"Active las notificaciones de la app para recibir el aviso."}""", 422)

        try {
            repository.setTruckAlert(-6.759, -79.842, 300)
            fail("Debía avisar el error")
        } catch (e: ApiException) {
            assertEquals("Active las notificaciones de la app para recibir el aviso.", e.message)
        }
    }

    // ---- Comentarios ----------------------------------------------------------------------------------------------------------

    private val commentJson = """{"id":12,"body":"El camión no pasó por mi calle.","status":"pending","status_label":"Pendiente","created_at":"2026-11-30T07:15:00-05:00","images_count":2}"""

    @Test
    fun `los comentarios traen su estado y lo que le queda de la hora`() = runTest {
        session.token = "9|k"
        reply("""{"data":[$commentJson],"quota":{"limit":5,"used":2,"remaining":3,"resets_at":null,"retry_after":null}}""")

        val list = repository.comments()

        assertEquals(1, list.data.size)
        assertEquals("Pendiente", list.data[0].statusLabel)
        assertEquals(2, list.data[0].imagesCount)
        assertFalse(list.data[0].isAttended)
        assertEquals(3, list.quota.remaining)
        assertEquals("GET", server.takeRequest().method)
    }

    @Test
    fun `enviar un comentario manda el texto el identificador y las fotos como formulario`() = runTest {
        session.token = "9|k"
        reply("""{"data":$commentJson,"quota":{"limit":5,"used":1,"remaining":4}}""", 201)

        val sent = repository.sendComment("  El camión no pasó por mi calle.  ", listOf(byteArrayOf(1, 2, 3), byteArrayOf(4, 5)), "b2a7d0a4-0000-4000-8000-000000000001")

        assertEquals(12L, sent.data.id)
        assertEquals(4, sent.quota.remaining)
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/api/v1/citizen/comments", request.path)
        assertTrue(request.getHeader("Content-Type")!!.startsWith("multipart/form-data"))
        val body = request.body.readUtf8()
        assertTrue(body, body.contains("""name="body""""))
        assertTrue("el texto va sin espacios sobrantes", body.contains("\r\nEl camión no pasó por mi calle.\r\n"))
        assertTrue(body, body.contains("""name="client_uuid""""))
        assertTrue(body, body.contains("b2a7d0a4-0000-4000-8000-000000000001"))
        assertEquals("dos fotos", 2, Regex("""name="images\[\]"""").findAll(body).count())
        assertTrue(body, body.contains("Content-Type: image/jpeg"))
    }

    @Test
    fun `un comentario trae sus fotos por numero y la ubicacion que adjunto`() = runTest {
        session.token = "9|k"
        reply(
            """{"data":[{"id":12,"body":"Hay basura.","status":"pending","status_label":"Pendiente","created_at":"2026-12-01T07:15:00-05:00",
                "images_count":2,"images":[{"id":31},{"id":32}],"location":{"latitude":-6.771412,"longitude":-79.840988,"accuracy":13}},
                {"id":11,"body":"Sin nada.","status":"attended","status_label":"Atendido","created_at":"2026-12-01T06:15:00-05:00",
                "images_count":0,"images":[],"location":null}],"quota":{"limit":5,"used":2,"remaining":3}}""",
        )

        val list = repository.comments().data

        assertEquals(listOf(31L, 32L), list[0].images.map { it.id })
        assertEquals(-6.771412, list[0].location!!.latitude, 0.0)
        assertEquals(13, list[0].location!!.accuracy)
        assertTrue(list[1].images.isEmpty())
        assertNull(list[1].location)
    }

    @Test
    fun `un servidor anterior sin fotos ni ubicacion en la respuesta sigue funcionando`() = runTest {
        session.token = "9|k"
        reply("""{"data":[$commentJson],"quota":{"limit":5,"used":1,"remaining":4}}""")

        val comment = repository.comments().data[0]

        assertEquals(2, comment.imagesCount)
        assertTrue(comment.images.isEmpty())
        assertNull(comment.location)
    }

    @Test
    fun `al adjuntar la ubicacion se manda la latitud la longitud y la precision`() = runTest {
        session.token = "9|k"
        reply("""{"data":$commentJson,"quota":{"limit":5,"used":1,"remaining":4}}""", 201)

        repository.sendComment("Hay basura en la esquina.", emptyList(), "b2a7d0a4-0000-4000-8000-000000000005", CommentLocation(-6.7714123, -79.8409876, 13))

        val body = server.takeRequest().body.readUtf8()
        assertTrue(body, body.contains("""name="latitude""""))
        assertTrue("siete decimales y con punto", body.contains("\r\n-6.7714123\r\n"))
        assertTrue(body, body.contains("\r\n-79.8409876\r\n"))
        assertTrue(body, body.contains("""name="accuracy""""))
        assertTrue(body, body.contains("\r\n13\r\n"))
    }

    @Test
    fun `sin precision solo se mandan la latitud y la longitud y sin ubicacion nada`() = runTest {
        session.token = "9|k"
        reply("""{"data":$commentJson,"quota":{"limit":5,"used":1,"remaining":4}}""", 201)
        reply("""{"data":$commentJson,"quota":{"limit":5,"used":2,"remaining":3}}""", 201)

        repository.sendComment("Con la ubicación sin precisión.", emptyList(), "b2a7d0a4-0000-4000-8000-000000000006", CommentLocation(-6.77, -79.84))
        repository.sendComment("Sin ubicación para nada.", emptyList(), "b2a7d0a4-0000-4000-8000-000000000007")

        val withPlace = server.takeRequest().body.readUtf8()
        assertTrue(withPlace.contains("""name="latitude""""))
        assertFalse(withPlace.contains("""name="accuracy""""))
        val without = server.takeRequest().body.readUtf8()
        assertFalse(without.contains("latitude"))
        assertFalse(without.contains("longitude"))
        assertFalse(without.contains("accuracy"))
    }

    @Test
    fun `la foto de un comentario se pide por su numero y llega como bytes`() = runTest {
        session.token = "9|k"
        val photo = byteArrayOf(-1, -40, -1, -32, 1, 2, 3, 4)
        server.enqueue(MockResponse().setResponseCode(200).setHeader("Content-Type", "image/jpeg").setBody(okio.Buffer().write(photo)))

        val bytes = repository.commentImage(12, 31)

        assertEquals(photo.toList(), bytes.toList())
        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/api/v1/citizen/comments/12/images/31", request.path)
        assertEquals("Bearer 9|k", request.getHeader("Authorization"))
    }

    @Test
    fun `si la foto no existe se avisa y no se cae`() = runTest {
        session.token = "9|k"
        reply("""{"message":"No se encontró lo que busca."}""", 404)

        try {
            repository.commentImage(12, 999)
            fail("Debía avisar que no existe")
        } catch (e: ApiException) {
            assertEquals(404, e.code)
        }
    }

    @Test
    fun `sin fotos el comentario se envia solo con el texto`() = runTest {
        session.token = "9|k"
        reply("""{"data":$commentJson,"quota":{"limit":5,"used":1,"remaining":4}}""", 201)

        repository.sendComment("Hola vecinos, hay basura.", emptyList(), "b2a7d0a4-0000-4000-8000-000000000002")

        assertFalse(server.takeRequest().body.readUtf8().contains("images[]"))
    }

    @Test
    fun `al llegar al limite de la hora se muestra cuanto falta para enviar otro`() = runTest {
        session.token = "9|k"
        reply("""{"message":"Ya envió 5 comentarios en la última hora. Podrá enviar otro en 12 minutos.","quota":{"limit":5,"used":5,"remaining":0,"retry_after":720}}""", 429)

        try {
            repository.sendComment("Otro comentario más.", emptyList(), "b2a7d0a4-0000-4000-8000-000000000003")
            fail("Debía avisar el límite")
        } catch (e: ApiException) {
            assertEquals(429, e.code)
            assertEquals("Ya envió 5 comentarios en la última hora. Podrá enviar otro en 12 minutos.", e.message)
        }
    }

    @Test
    fun `un comentario muy corto se rechaza con el mensaje del sistema`() = runTest {
        session.token = "9|k"
        reply("""{"message":"El comentario debe tener al menos 5 caracteres.","errors":{"body":["El comentario debe tener al menos 5 caracteres."]}}""", 422)

        try {
            repository.sendComment("Hola", emptyList(), "b2a7d0a4-0000-4000-8000-000000000004")
            fail("Debía rechazarlo")
        } catch (e: ApiException) {
            assertEquals(422, e.code)
            assertEquals("El comentario debe tener al menos 5 caracteres.", e.message)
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
