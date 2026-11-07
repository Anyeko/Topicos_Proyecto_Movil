package pe.gob.rsu.conductor.data

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pe.gob.rsu.conductor.data.api.ApiClient
import pe.gob.rsu.conductor.data.model.CrewMember
import pe.gob.rsu.conductor.data.model.Driver
import pe.gob.rsu.conductor.data.model.Envelope
import pe.gob.rsu.conductor.data.model.FinishRequest
import pe.gob.rsu.conductor.data.model.LoginRequest
import pe.gob.rsu.conductor.data.model.Presence
import pe.gob.rsu.conductor.data.model.Programming
import pe.gob.rsu.conductor.data.model.Zone

class ModelsTest {
    private val json = ApiClient.json

    @Test
    fun `iniciales de dos palabras una palabra y vacio`() {
        assertEquals("JP", member("Juan Pérez").initials)
        assertEquals("JC", member("Juan Carlos Pérez").initials)
        assertEquals("A", member("Ana").initials)
        assertEquals("?", member("  ").initials)
    }

    @Test
    fun `presente solo cuando la ultima marca es de entrada`() {
        assertTrue(member("A", Presence("in", "05:48")).present)
        assertFalse(member("A", Presence("out", "13:50")).present)
        assertFalse(member("A", Presence("none")).present)
    }

    @Test
    fun `etiquetas de rol`() {
        assertEquals("Conductor", member("A", role = "driver").roleLabel)
        assertEquals("Ayudante", member("A", role = "assistant").roleLabel)
    }

    @Test
    fun `conductor con nombre y apellido`() {
        val d = Driver(1, "Juan Carlos", "Pérez", "Juan Carlos Pérez", email = "j@rsu.test")
        assertEquals("JC", d.initials)
        assertEquals("Juan", d.firstName)
    }

    @Test
    fun `programacion de la API en snake_case`() {
        val body = """
            {"data":{
              "id":7,"date":"2026-11-07","status":"programado",
              "zone":{"id":1,"name":"Zona Norte","place":"José Leonardo Ortiz · Chiclayo"},
              "vehicle":{"id":1,"name":"Camión 01","plate":"ABC-123"},
              "schedule":{"id":1,"name":"Mañana","start":"06:00","end":"14:00"},
              "crew":[
                {"id":1,"name":"Juan Pérez","role":"driver","you":true,"presence":{"state":"in","time":"05:48"}},
                {"id":2,"name":"Carlos López","role":"assistant","presence":{"state":"none"}}
              ],
              "all_present":false,"can_start":false,"blocked_reason":"Falta 1 persona por marcar asistencia.",
              "tour":null,"campo_nuevo_que_la_app_ignora":123
            }}
        """.trimIndent()
        val p = json.decodeFromString<Envelope<Programming>>(body).data
        assertEquals(7L, p.id)
        assertEquals("Zona Norte", p.zone.name)
        assertEquals(2, p.crew.size)
        assertEquals(listOf("Carlos López"), p.missing.map { it.name })
        assertEquals(listOf("Carlos López"), p.assistants.map { it.name })
        assertFalse(p.canStart)
        assertEquals("Falta 1 persona por marcar asistencia.", p.blockedReason)
        assertNull(p.tour)
        assertFalse(p.isFinished)
        assertFalse(p.isRescheduled)
        assertEquals(2026, p.localDate.year)
    }

    @Test
    fun `la zona trae su perimetro como pares de latitud y longitud`() {
        val zone = json.decodeFromString<Zone>(
            """{"id":1,"name":"Zona 7","place":"JLO","polygon":[[-6.78,-79.85],[-6.78,-79.84],[-6.79,-79.845]]}""",
        )
        assertEquals(3, zone.outline.size)
        assertEquals(-6.78 to -79.85, zone.outline.first())
        assertEquals(-6.79 to -79.845, zone.outline.last())
    }

    @Test
    fun `una zona sin perimetro (listados o sin dibujar) queda con el contorno vacio`() {
        assertTrue(json.decodeFromString<Zone>("""{"id":1,"name":"Z"}""").outline.isEmpty())
        assertTrue(json.decodeFromString<Zone>("""{"id":1,"name":"Z","polygon":[]}""").outline.isEmpty())
    }

    @Test
    fun `el contorno ignora los puntos mal formados`() {
        val zone = json.decodeFromString<Zone>("""{"id":1,"name":"Z","polygon":[[-6.78,-79.85],[1.0],[],[-6.79,-79.84]]}""")
        assertEquals(listOf(-6.78 to -79.85, -6.79 to -79.84), zone.outline)
    }

    @Test
    fun `un recorrido sin hora de fin esta en curso`() {
        val body = """
            {"id":7,"date":"2026-11-07","status":"programado",
             "zone":{"id":1,"name":"Z"},"vehicle":{"id":1,"name":"C","plate":"X"},
             "schedule":{"id":1,"name":"M","start":"06:00","end":"14:00"},
             "tour":{"id":3,"programming_id":7,"started_at":"2026-11-07T10:38:00Z"}}
        """.trimIndent()
        val p = json.decodeFromString<Programming>(body)
        assertEquals(3L, p.activeTour?.id)
    }

    @Test
    fun `estados finalizado y reprogramado`() {
        val base = """
            {"id":7,"date":"2026-11-07","status":"%s",
             "zone":{"id":1,"name":"Z"},"vehicle":{"id":1,"name":"C","plate":"X"},
             "schedule":{"id":1,"name":"M","start":"06:00","end":"14:00"}}
        """.trimIndent()
        assertTrue(json.decodeFromString<Programming>(base.format("finalizado")).isFinished)
        assertTrue(json.decodeFromString<Programming>(base.format("reprogramado")).isRescheduled)
    }

    @Test
    fun `solicitudes que envia la app`() {
        val login = json.encodeToString(LoginRequest("a@b.c", "clave"))
        assertTrue(login.contains("\"device_name\":\"app-conductor\""))
        assertEquals("""{"observation":"Sin incidencias."}""", json.encodeToString(FinishRequest("Sin incidencias.")))
    }

    private fun member(name: String, presence: Presence = Presence(), role: String = "assistant") =
        CrewMember(id = 1, name = name, role = role, presence = presence)
}
