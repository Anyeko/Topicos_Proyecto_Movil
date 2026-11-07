package pe.gob.rsu.conductor.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pe.gob.rsu.conductor.data.model.Programming
import pe.gob.rsu.conductor.data.model.Shift
import pe.gob.rsu.conductor.data.model.Tour
import pe.gob.rsu.conductor.data.model.Vehicle
import pe.gob.rsu.conductor.data.model.Zone
import java.time.LocalDate

/** «Hoy» se actualiza solo mientras se espera que el último integrante marque asistencia, y avisa cuando ya se puede iniciar. */
class HomeRefreshTest {
    private val day = LocalDate.of(2026, 11, 7)

    private fun programming(
        allPresent: Boolean = false, canStart: Boolean = false, status: String = "programado", tour: Tour? = null, date: LocalDate = day, id: Long = 41,
    ) = Programming(
        id = id, date = date.toString(), status = status, zone = Zone(1, "Zona Norte"), vehicle = Vehicle(1, "Camión 01", "ABC-123"),
        schedule = Shift(1, "Mañana", "04:00", "12:00"), allPresent = allPresent, canStart = canStart, tour = tour,
    )

    @Test
    fun `se consulta sola mientras falta alguien por marcar asistencia hoy`() {
        assertTrue(HomeRefresh.shouldPoll(programming(), now = day))
    }

    @Test
    fun `no se consulta sola si ya asistieron todos, ya se inicio, ya se finalizo o no es hoy`() {
        assertFalse(HomeRefresh.shouldPoll(programming(allPresent = true, canStart = true), now = day))
        assertFalse(HomeRefresh.shouldPoll(programming(tour = Tour(1, 41, "2026-11-07T06:00:00Z")), now = day))
        assertFalse(HomeRefresh.shouldPoll(programming(status = "finalizado"), now = day))
        assertFalse(HomeRefresh.shouldPoll(programming(date = day.plusDays(1)), now = day))
        assertFalse(HomeRefresh.shouldPoll(null, now = day))
    }

    @Test
    fun `un recorrido terminado ya no se consulta aunque lo vuelva a abrir`() {
        val done = Tour(1, 41, "2026-11-07T06:00:00Z", finishedAt = "2026-11-07T13:00:00Z")
        assertFalse(HomeRefresh.shouldPoll(programming(allPresent = true, tour = done), now = day))
    }

    @Test
    fun `se avisa cuando el boton de iniciar pasa de bloqueado a habilitado`() {
        val waiting = programming()
        val ready = programming(allPresent = true, canStart = true)

        assertTrue(HomeRefresh.attendanceJustCompleted(waiting, ready))
        // Nada que avisar si ya estaba habilitado, si sigue bloqueado o si es otra programación.
        assertFalse(HomeRefresh.attendanceJustCompleted(ready, ready))
        assertFalse(HomeRefresh.attendanceJustCompleted(waiting, waiting))
        assertFalse(HomeRefresh.attendanceJustCompleted(waiting, programming(allPresent = true, canStart = true, id = 99)))
        assertFalse(HomeRefresh.attendanceJustCompleted(null, ready))
        assertFalse(HomeRefresh.attendanceJustCompleted(waiting, null))
    }

    @Test
    fun `no avisa si estaba bloqueado por otra razon (ya finalizada)`() {
        val finished = programming(allPresent = true, canStart = false, status = "finalizado")
        assertFalse(HomeRefresh.attendanceJustCompleted(finished, programming(allPresent = true, canStart = true)))
    }

    @Test
    fun `el intervalo es de 30 segundos`() {
        assertEquals(30_000L, HomeRefresh.INTERVAL_MS)
    }
}
