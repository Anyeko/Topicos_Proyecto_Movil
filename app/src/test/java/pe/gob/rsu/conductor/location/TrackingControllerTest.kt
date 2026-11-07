package pe.gob.rsu.conductor.location

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pe.gob.rsu.conductor.data.model.Driver
import pe.gob.rsu.conductor.data.model.HistoryResponse
import pe.gob.rsu.conductor.data.model.Programming
import pe.gob.rsu.conductor.data.model.TrackPoint
import pe.gob.rsu.conductor.data.model.Tour
import pe.gob.rsu.conductor.data.model.TourDetail
import pe.gob.rsu.conductor.data.repo.ApiException
import pe.gob.rsu.conductor.data.repo.DriverRepository
import java.time.YearMonth

/** Repositorio falso: guarda los lotes que recibe y puede simular que no hay conexión. */
private class FakeRepository : DriverRepository {
    var offline = false
    val batches = mutableListOf<List<TrackPoint>>()

    override suspend fun sendPoints(tourId: Long, points: List<TrackPoint>) {
        if (offline) throw ApiException("Sin conexión")
        batches += points
    }

    override suspend fun login(email: String, password: String): Driver = error("no se usa")
    override suspend fun logout() = Unit
    override suspend fun upcoming(): List<Programming> = emptyList()
    override suspend fun today(): Programming? = null
    override suspend fun startTour(programmingId: Long): Tour = error("no se usa")
    override suspend fun finishTour(tourId: Long, observation: String): Tour = error("no se usa")
    override suspend fun history(month: YearMonth): HistoryResponse = HistoryResponse()
    override suspend fun tourDetail(tourId: Long): TourDetail = error("no se usa")
}

class TrackingControllerTest {
    private val t0 = 1_700_000_000_000L

    private fun point(i: Int, lngStep: Double = 0.0005) =
        GeoPoint(-6.7835, -79.8466 + i * lngStep, accuracy = 5f, speedMs = null, timeMillis = t0 + i * 5_000L)

    private fun started(repo: FakeRepository = FakeRepository()) =
        TrackingController(repo).also { it.begin(tourId = 9, programmingId = 3, title = "Zona Norte", startedAtMillis = t0) }

    @Test
    fun `sin recorrido activo se ignoran los puntos`() {
        val c = TrackingController(FakeRepository())
        c.onPoint(point(0))
        assertFalse(c.state.value.active)
        assertEquals(0, c.state.value.pointsCount)
        assertFalse(c.shouldFlush())
    }

    @Test
    fun `al iniciar queda activo con su titulo`() {
        val s = started().state.value
        assertTrue(s.active)
        assertEquals(9L, s.tourId)
        assertEquals("Zona Norte", s.title)
        assertEquals(0, s.pointsCount)
    }

    @Test
    fun `acumula puntos distancia y velocidad`() {
        val c = started()
        c.onPoint(point(0))
        c.onPoint(point(1))
        val s = c.state.value
        assertEquals(2, s.pointsCount)
        assertEquals(point(1), s.last)
        // 0,0005° de longitud ≈ 55 m en 5 s ≈ 40 km/h
        assertEquals(55.2, s.distanceM, 1.0)
        assertEquals(39.7, s.speedKmh, 1.5)
    }

    @Test
    fun `usa la velocidad del GPS cuando la trae`() {
        val c = started()
        c.onPoint(point(0))
        c.onPoint(point(1).copy(speedMs = 10f))
        assertEquals(36.0, c.state.value.speedKmh, 0.01)
    }

    @Test
    fun `pide enviar cuando junta un lote de seis puntos`() {
        val c = started()
        repeat(5) { c.onPoint(point(it)) }
        assertFalse(c.shouldFlush())
        c.onPoint(point(5))
        assertTrue(c.shouldFlush())
    }

    @Test
    fun `envia los puntos pendientes y los descarta`() = runTest {
        val repo = FakeRepository()
        val c = started(repo)
        repeat(6) { c.onPoint(point(it)) }
        assertTrue(c.flush())
        assertEquals(1, repo.batches.size)
        assertEquals(6, repo.batches[0].size)
        assertFalse(c.shouldFlush())
        // Sin pendientes no vuelve a enviar nada.
        assertTrue(c.flush())
        assertEquals(1, repo.batches.size)
    }

    @Test
    fun `si falla el envio conserva los puntos y avisa`() = runTest {
        val repo = FakeRepository().apply { offline = true }
        val c = started(repo)
        repeat(6) { c.onPoint(point(it)) }
        assertFalse(c.flush())
        assertTrue(c.state.value.uploadFailed)
        assertTrue(c.shouldFlush())

        // Al volver la conexión se envían todos, incluidos los nuevos.
        repo.offline = false
        c.onPoint(point(6))
        assertTrue(c.flush())
        assertFalse(c.state.value.uploadFailed)
        assertEquals(7, repo.batches.single().size)
    }

    /** Una lectura en Mountain View: la posición guardada que a veces entrega primero el emulador (o un GPS sin señal). */
    private fun staleFix(i: Int) = GeoPoint(37.4219983, -122.084, accuracy = 5f, speedMs = null, timeMillis = t0 + i * 5_000L)

    @Test
    fun `una primera lectura de otro lugar se descarta cuando el salto se repite`() = runTest {
        val repo = FakeRepository()
        val c = started(repo)

        assertTrue(c.onPoint(staleFix(0)))
        // La siguiente ya es de Chiclayo: salto imposible, se ignora una vez...
        assertFalse(c.onPoint(point(1)))
        assertEquals(1, c.state.value.pointsCount)
        // ...y al repetirse se da por mala la primera lectura: se empieza de nuevo desde aquí.
        assertTrue(c.onPoint(point(2)))

        val s = c.state.value
        assertEquals(1, s.pointsCount)
        assertEquals(listOf(point(2)), s.trail)
        assertEquals(0.0, s.distanceM, 0.0001)

        repeat(5) { c.onPoint(point(3 + it)) }
        assertTrue(c.flush())
        // Lo que se envía al sistema ya no incluye la lectura equivocada.
        val sent = repo.batches.single()
        assertEquals(6, sent.size)
        assertTrue(sent.all { it.latitude < 0 })
    }

    @Test
    fun `un salto aislado a mitad del recorrido se ignora y la ruta sigue`() {
        val c = started()
        repeat(10) { assertTrue(c.onPoint(point(it))) }
        val distanceBefore = c.state.value.distanceM

        assertFalse(c.onPoint(staleFix(10)))
        assertEquals(10, c.state.value.pointsCount)
        assertEquals(point(9), c.state.value.last)

        assertTrue(c.onPoint(point(11)))
        assertEquals(11, c.state.value.pointsCount)
        assertTrue(c.state.value.distanceM > distanceBefore)
        assertTrue("la distancia sigue siendo la de la ruta, no miles de km", c.state.value.distanceM < 1_000)
    }

    @Test
    fun `con el recorrido ya avanzado varios saltos seguidos no reinician el trazado`() {
        val c = started()
        repeat(6) { c.onPoint(point(it)) }

        repeat(3) { assertFalse(c.onPoint(staleFix(6 + it))) }

        assertEquals(6, c.state.value.pointsCount)
        assertEquals(6, c.state.value.trail.size)
        assertTrue(c.onPoint(point(9)))
        assertEquals(7, c.state.value.pointsCount)
    }

    @Test
    fun `un tramo largo sin señal no es un salto`() {
        val c = started()
        c.onPoint(point(0))
        // 8 km en 10 minutos (13 m/s): posible.
        val afterBlackout = GeoPoint(-6.7835, -79.8466 + 0.0725, 5f, null, t0 + 600_000L)

        assertTrue(c.onPoint(afterBlackout))
        assertEquals(2, c.state.value.pointsCount)
        assertTrue(c.state.value.distanceM > 7_000)
    }

    @Test
    fun `una lectura muy imprecisa se ignora`() {
        val c = started()

        assertFalse(c.onPoint(point(0).copy(accuracy = 150f)))
        assertEquals(0, c.state.value.pointsCount)
        assertTrue(c.onPoint(point(1).copy(accuracy = 100f)))
        assertTrue("sin precisión informada también sirve", c.onPoint(point(2).copy(accuracy = null)))
    }

    @Test
    fun `al terminar se limpia todo`() {
        val c = started()
        repeat(3) { c.onPoint(point(it)) }
        c.end()
        val s = c.state.value
        assertFalse(s.active)
        assertEquals(0, s.pointsCount)
        assertTrue(s.trail.isEmpty())
        assertFalse(c.shouldFlush())
    }
}
