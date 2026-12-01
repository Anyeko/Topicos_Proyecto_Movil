package pe.gob.rsu.conductor.data

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pe.gob.rsu.conductor.data.api.ApiClient
import pe.gob.rsu.conductor.data.model.Account
import pe.gob.rsu.conductor.data.model.CitizenProgramming
import pe.gob.rsu.conductor.data.model.Envelope
import pe.gob.rsu.conductor.data.model.LoginResponse
import pe.gob.rsu.conductor.data.model.RatingRequest
import pe.gob.rsu.conductor.data.model.RegisterRequest
import pe.gob.rsu.conductor.data.model.Role
import pe.gob.rsu.conductor.data.model.TourFollow
import pe.gob.rsu.conductor.data.model.Zone
import pe.gob.rsu.conductor.util.Fmt

/** Lo que la app entiende de las respuestas del sistema para el ayudante y el ciudadano (Avance 09). */
class CitizenModelsTest {
    private val json = ApiClient.json

    // ---- El ingreso dice qué cuenta es ------------------------------------------------------------------------------------

    @Test
    fun `el ingreso de un conductor y de un ayudante traen sus datos en driver`() {
        val body = """{"token":"7|a","role":"%s","driver":{"id":12,"name":"Luis","lastname":"García","full_name":"Luis García","email":"l@rsu.test"}}"""

        val driver = Account.of(json.decodeFromString<LoginResponse>(body.format("driver")))
        val assistant = Account.of(json.decodeFromString<LoginResponse>(body.format("assistant")))

        assertEquals(Role.DRIVER, driver.role)
        assertEquals(Role.ASSISTANT, assistant.role)
        assertEquals("Luis García", assistant.driver?.fullName)
        assertNull(assistant.citizen)
        assertTrue(assistant.role.isStaff)
    }

    @Test
    fun `el ingreso de un ciudadano trae sus datos y su zona`() {
        val body = """
            {"token":"9|k","role":"citizen","citizen":{"id":4,"dni":"71234567","name":"Ana María","lastname":"Quispe Rojas",
             "full_name":"Ana María Quispe Rojas","email":"ana@correo.com",
             "zone":{"id":1,"name":"Zona Norte","place":"José Leonardo Ortiz · Chiclayo","description":"Comprende los sectores A, B, C y D","area_km2":2.41}}}
        """.trimIndent()

        val account = Account.of(json.decodeFromString<LoginResponse>(body))

        assertEquals(Role.CITIZEN, account.role)
        assertFalse(account.role.isStaff)
        assertEquals("Ana María Quispe Rojas", account.fullName)
        assertEquals("AM", account.citizen?.initials)
        assertEquals("Ana", account.citizen?.firstName?.take(3))
        assertEquals("Zona Norte", account.citizen?.zone?.name)
        assertEquals("Comprende los sectores A, B, C y D", account.citizen?.zone?.description)
        assertEquals(2.41, account.citizen?.zone?.areaKm2!!, 0.0001)
    }

    @Test
    fun `un ciudadano puede no tener zona`() {
        val body = """{"token":"9|k","role":"citizen","citizen":{"id":4,"name":"Ana","full_name":"Ana","email":"a@b.c","zone":null}}"""

        assertNull(Account.of(json.decodeFromString<LoginResponse>(body)).citizen?.zone)
    }

    @Test
    fun `una respuesta sin role es de un servidor anterior y es un conductor`() {
        val body = """{"token":"7|a","driver":{"id":12,"name":"Juan","full_name":"Juan Pérez","email":"j@rsu.test"}}"""

        assertEquals(Role.DRIVER, Account.of(json.decodeFromString<LoginResponse>(body)).role)
        assertEquals(Role.DRIVER, Role.fromKey(null))
        assertEquals(Role.DRIVER, Role.fromKey("algo-raro"))
    }

    @Test(expected = IllegalStateException::class)
    fun `un ciudadano sin sus datos no es una respuesta valida`() {
        Account.of(LoginResponse("9|k", "citizen", driver = null, citizen = null))
    }

    // ---- Solicitudes --------------------------------------------------------------------------------------------------------

    @Test
    fun `el registro envia sus campos con los nombres que entiende el sistema`() {
        val body = json.encodeToString(RegisterRequest("71234567", "Ana María", "Quispe Rojas", "ana@correo.com", "clave-segura", 3))

        assertTrue(body, body.contains(""""dni":"71234567""""))
        assertTrue(body, body.contains(""""zone_id":3"""))
        assertTrue(body, body.contains(""""device_name":"app-rsu""""))
    }

    @Test
    fun `la calificacion sin comentario no lo envia`() {
        assertEquals("""{"stars":4}""", json.encodeToString(RatingRequest(4, null)))
        assertEquals("""{"stars":5,"comment":"Muy bien"}""", json.encodeToString(RatingRequest(5, "Muy bien")))
    }

    // ---- Programaciones y recorrido de mi zona --------------------------------------------------------------------------------

    private val programming = """
        {"id":41,"date":"2026-11-07","status":"%s","zone":{"id":1,"name":"Zona Norte"},
         "schedule":{"id":1,"name":"Mañana","start":"06:00","end":"14:00"},"tour":%s}
    """.trimIndent()

    @Test
    fun `una programacion de la zona sin recorrido no se puede seguir`() {
        val p = json.decodeFromString<CitizenProgramming>(programming.format("programado", "null"))

        assertNull(p.tour)
        assertNull(p.liveTour)
        assertFalse(p.isFinished)
        // El listado no trae el vehículo.
        assertNull(p.vehicle)
    }

    @Test
    fun `el recorrido en ruta o en pausa se puede seguir en vivo y el terminado no`() {
        val running = json.decodeFromString<CitizenProgramming>(programming.format("programado", """{"id":9,"state":"running","started_at":"2026-11-07T06:05:00-05:00"}"""))
        val paused = json.decodeFromString<CitizenProgramming>(programming.format("programado", """{"id":9,"state":"paused"}"""))
        val finished = json.decodeFromString<CitizenProgramming>(programming.format("finalizado", """{"id":9,"state":"finished","finished_at":"2026-11-07T13:40:00-05:00"}"""))

        assertEquals(9L, running.liveTour?.id)
        assertTrue(running.tour!!.isLive)
        assertEquals(9L, paused.liveTour?.id)
        assertNull(finished.liveTour)
        assertTrue(finished.tour!!.isFinished)
        assertTrue(finished.isFinished)
    }

    @Test
    fun `el detalle de la programacion trae el vehiculo y el vecino no recibe los nombres del personal`() {
        val body = """
            {"id":41,"date":"2026-11-07","status":"programado",
             "zone":{"id":1,"name":"Zona Norte","polygon":[[-6.76,-79.845],[-6.756,-79.845],[-6.756,-79.84]]},
             "schedule":{"id":1,"name":"Mañana","start":"06:00","end":"14:00"},"tour":null,
             "vehicle":{"id":1,"name":"Camión 01","plate":"ABC-123"},"driver":{"name":"Juan Pérez"},
             "assistants":[{"name":"Carlos López"},{"name":"Luis García"}]}
        """.trimIndent()

        val p = json.decodeFromString<CitizenProgramming>(body)

        assertEquals("ABC-123", p.vehicle?.plate)
        assertEquals(3, p.zone.outline.size)
        // El modelo del vecino ni siquiera tiene dónde guardar al conductor o a los ayudantes: aunque un servidor viejo los enviara, se ignoran.
        assertTrue(CitizenProgramming::class.java.declaredFields.none { it.name == "driver" || it.name == "assistants" })
    }

    private val follow = """
        {"data":{"id":9,"programming_id":41,"date":"2026-11-07","state":"running","started_at":"2026-11-07T06:05:00-05:00","finished_at":null,
         "elapsed_s":1500,"zone":{"id":1,"name":"Zona Norte"},"vehicle":{"id":1,"name":"Camión 01","plate":"ABC-123"},
         "schedule":{"id":1,"name":"Mañana","start":"06:00","end":"14:00"},"driver":{"name":"Juan Pérez"},"assistants":[],
         "distance_m":null,"position":{"latitude":-6.757,"longitude":-79.842,"recorded_at":"2026-11-07T06:25:00-05:00","speed_kmh":18},
         "signal_at":"2026-11-07T06:25:20-05:00",
         "points":[{"id":1,"latitude":-6.759,"longitude":-79.844,"recorded_at":"2026-11-07T06:15:00-05:00"},
                   {"id":2,"latitude":-6.757,"longitude":-79.842,"recorded_at":"2026-11-07T06:25:00-05:00"}],
         "has_more":false,"rating":{"average":null,"count":0,"mine":null},"can_rate":false}}
    """.trimIndent()

    @Test
    fun `el seguimiento de un recorrido en curso`() {
        val t = json.decodeFromString<Envelope<TourFollow>>(follow).data

        assertTrue(t.isLive)
        assertFalse(t.isPaused)
        assertFalse(t.isFinished)
        assertEquals(1500L, t.elapsedS)
        assertNull(t.distanceM)
        assertEquals(2, t.points.size)
        assertEquals(2L, t.points.last().id)
        assertEquals(-6.757, t.position!!.latitude, 0.00001)
        assertEquals(18, t.position!!.speedKmh)
        assertFalse(t.canRate)
        assertNull(t.rating.average)
        assertEquals(0, t.rating.count)
    }

    @Test
    fun `un recorrido terminado se puede calificar y trae la calificacion propia`() {
        val body = follow.replace(""""state":"running"""", """"state":"finished"""")
            .replace(""""finished_at":null""", """"finished_at":"2026-11-07T13:40:00-05:00"""")
            .replace(""""distance_m":null""", """"distance_m":8700""")
            .replace(""""can_rate":false""", """"can_rate":true""")
            .replace(""""rating":{"average":null,"count":0,"mine":null}""", """"rating":{"average":4.3,"count":3,"mine":{"stars":4,"comment":"Buen servicio","rated_at":"2026-11-07T14:00:00-05:00"}}""")

        val t = json.decodeFromString<Envelope<TourFollow>>(body).data

        assertTrue(t.isFinished)
        assertEquals(8700L, t.distanceM)
        assertTrue(t.canRate)
        assertEquals(4.3, t.rating.average!!, 0.0001)
        assertEquals(3, t.rating.count)
        assertEquals(4, t.rating.mine?.stars)
        assertEquals("Buen servicio", t.rating.mine?.comment)
    }

    @Test
    fun `el seguimiento del ayudante no trae calificaciones y se entiende igual`() {
        val body = follow.replace(""","has_more":false,"rating":{"average":null,"count":0,"mine":null},"can_rate":false""", ""","has_more":false""")

        val t = json.decodeFromString<Envelope<TourFollow>>(body).data

        assertEquals(0, t.rating.count)
        assertFalse(t.canRate)
    }

    @Test
    fun `una zona sin descripcion ni area se lee igual`() {
        val z = json.decodeFromString<Zone>("""{"id":1,"name":"Zona Norte"}""")

        assertNull(z.description)
        assertNull(z.areaKm2)
        assertTrue(z.outline.isEmpty())
    }

    // ---- Formatos --------------------------------------------------------------------------------------------------------------

    @Test
    fun `la calificacion se escribe con punto como en el panel`() {
        assertEquals("4.5", Fmt.stars(4.5))
        assertEquals("5.0", Fmt.stars(5.0))
        assertEquals("—", Fmt.stars(null))
        assertEquals("4.5 (124)", Fmt.rating(4.5, 124))
        assertEquals("Sin calificaciones", Fmt.rating(null, 0))
        assertEquals("Sin calificaciones", Fmt.rating(4.0, 0))
    }

    @Test
    fun `el turno se muestra como un rango`() {
        assertEquals("06:00 - 14:00", Fmt.range("06:00", "14:00"))
        assertEquals("Mañana (06:00 - 14:00)", Fmt.shift("Mañana", "06:00", "14:00"))
    }
}
