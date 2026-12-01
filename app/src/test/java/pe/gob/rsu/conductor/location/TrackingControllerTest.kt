package pe.gob.rsu.conductor.location

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pe.gob.rsu.conductor.data.model.Account
import pe.gob.rsu.conductor.data.model.HistoryResponse
import pe.gob.rsu.conductor.data.model.Incident
import pe.gob.rsu.conductor.data.model.IncidentDraft
import pe.gob.rsu.conductor.data.model.PauseReason
import pe.gob.rsu.conductor.data.model.Programming
import pe.gob.rsu.conductor.data.model.TrackPoint
import pe.gob.rsu.conductor.data.model.Tour
import pe.gob.rsu.conductor.data.model.TourDetail
import pe.gob.rsu.conductor.data.model.TourFollow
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

    override suspend fun login(email: String, password: String): Account = error("no se usa")
    override suspend fun track(tourId: Long, after: Long): TourFollow = error("no se usa")
    override suspend fun logout() = Unit
    override suspend fun upcoming(): List<Programming> = emptyList()
    override suspend fun today(): Programming? = null
    override suspend fun startTour(programmingId: Long): Tour = error("no se usa")
    override suspend fun finishTour(tourId: Long, observation: String): Tour = error("no se usa")
    override suspend fun pauseTour(tourId: Long, reason: PauseReason): Tour = error("no se usa")
    override suspend fun resumeTour(tourId: Long): Tour = error("no se usa")
    override suspend fun reportIncident(tourId: Long, draft: IncidentDraft): Incident = error("no se usa")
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

    // ---- Cuándo se envía: un vehículo detenido también tiene que verse en el panel y en la app de los vecinos ----------------------

    /** Un recorrido que empezó en t0 y cuyo reloj controla la prueba (todo en milisegundos desde t0). */
    private fun startedAtT0(repo: FakeRepository) =
        TrackingController(repo).also { it.begin(tourId = 9, programmingId = 3, title = "Zona Norte", startedAtMillis = t0, nowMillis = t0) }

    /** El teléfono quieto: la misma posición (con el «temblor» del GPS dentro del umbral) en cada lectura. */
    private fun parked(atSeconds: Int) =
        GeoPoint(-6.7835, -79.8466, accuracy = 5f, speedMs = 0f, timeMillis = t0 + atSeconds * 1_000L)

    @Test
    fun `un vehiculo detenido con pocos puntos igual se envia a los 10 segundos`() = runTest {
        val repo = FakeRepository()
        val c = startedAtT0(repo)
        c.onPoint(parked(5), nowMillis = t0 + 5_000)    // la primera lectura es la salida del camión
        c.onPoint(parked(10), nowMillis = t0 + 10_000)  // quieto: no suma otro punto

        assertEquals(1, c.state.value.pointsCount)
        assertFalse("con un solo punto aún no toca", c.shouldFlush(t0 + 9_999))
        assertTrue(c.shouldFlush(t0 + 10_000))

        assertTrue(c.sendDue(t0 + 10_000))
        assertEquals("el panel ya sabe dónde está", 1, repo.batches.single().size)
        assertFalse(c.shouldFlush(t0 + 11_000))
    }

    @Test
    fun `quieto sin puntos nuevos avisa que sigue aqui cada 30 segundos`() = runTest {
        val repo = FakeRepository()
        val c = startedAtT0(repo)
        c.onPoint(parked(5), nowMillis = t0 + 5_000)
        assertTrue(c.sendDue(t0 + 10_000))               // el punto de salida

        // Pasan lecturas iguales: no hay nada nuevo, pero a los 30 s del último envío manda la última lectura.
        c.onPoint(parked(35), nowMillis = t0 + 35_000)
        assertFalse(c.shouldFlush(t0 + 39_999))
        assertTrue(c.shouldFlush(t0 + 40_000))
        assertTrue(c.sendDue(t0 + 40_000))

        assertEquals(2, repo.batches.size)
        val ping = repo.batches.last().single()
        assertEquals(-6.7835, ping.latitude, 0.0)
        assertEquals(-79.8466, ping.longitude, 0.0)
        assertFalse("y vuelve a esperar otros 30 s", c.shouldFlush(t0 + 41_000))
        assertTrue(c.shouldFlush(t0 + 70_000))
    }

    @Test
    fun `en pausa no avisa que sigue aqui`() = runTest {
        val c = startedAtT0(FakeRepository())
        c.onPoint(parked(5), nowMillis = t0 + 5_000)
        assertTrue(c.sendDue(t0 + 10_000))                 // el punto de salida ya se envió
        c.pause("almuerzo", sinceMillis = t0 + 12_000)
        c.onPoint(parked(40), nowMillis = t0 + 40_000)

        assertFalse("la pausa ya le dice al sistema por qué no hay posiciones", c.shouldFlush(t0 + 600_000))
    }

    @Test
    fun `sin ninguna lectura o con mala senal no hay nada que avisar`() {
        val c = startedAtT0(FakeRepository())
        assertFalse("todavía no hay lectura", c.shouldFlush(t0 + 600_000))

        c.onPoint(parked(5).copy(accuracy = 250f), nowMillis = t0 + 5_000)
        assertFalse("una lectura con 250 m de error no sirve", c.shouldFlush(t0 + 600_000))
    }

    @Test
    fun `si falla el aviso de que sigue aqui lo marca y reintenta en la siguiente lectura`() = runTest {
        val repo = FakeRepository()
        val c = startedAtT0(repo)
        c.onPoint(parked(5), nowMillis = t0 + 5_000)
        assertTrue(c.sendDue(t0 + 10_000))

        repo.offline = true
        c.onPoint(parked(40), nowMillis = t0 + 40_000)
        assertFalse(c.sendDue(t0 + 40_000))
        assertTrue(c.state.value.uploadFailed)
        assertTrue("sigue tocando", c.shouldFlush(t0 + 45_000))

        repo.offline = false
        assertTrue(c.sendDue(t0 + 45_000))
        assertFalse(c.state.value.uploadFailed)
    }

    @Test
    fun `un camion en marcha envia cada 10 segundos y no cada seis puntos`() = runTest {
        val repo = FakeRepository()
        val c = startedAtT0(repo)
        c.onPoint(point(1), nowMillis = t0 + 5_000)
        c.onPoint(point(2), nowMillis = t0 + 10_000)

        assertTrue(c.sendDue(t0 + 10_000))
        assertEquals(2, repo.batches.single().size)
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
    fun `una lectura imprecisa se marca en el mapa pero no entra a la ruta ni se envia`() {
        val c = started()
        val weak = point(0).copy(accuracy = 250f)

        assertFalse(c.onPoint(weak, nowMillis = t0))

        val s = c.state.value
        assertEquals("se ve «mi ubicación»", weak, s.fix)
        assertEquals(GpsStatus.WEAK, s.gps)
        assertNull("no es un punto de la ruta", s.last)
        assertEquals(0, s.pointsCount)
        assertTrue(s.trail.isEmpty())
        assertFalse(c.shouldFlush())

        // En cuanto llega una lectura precisa, el GPS está bien y la ruta empieza.
        assertTrue(c.onPoint(point(1), nowMillis = t0 + 5_000))
        assertEquals(GpsStatus.OK, c.state.value.gps)
        assertEquals(1, c.state.value.pointsCount)
        assertEquals(point(1), c.state.value.fix)
    }

    @Test
    fun `mientras no llega ninguna lectura el GPS esta buscando`() {
        val s = started().state.value
        assertEquals(GpsStatus.SEARCHING, s.gps)
        assertNull(s.fix)
        assertTrue(s.zone.isEmpty())
    }

    @Test
    fun `un salto ignorado no se marca como mi ubicacion`() {
        val c = started()
        repeat(4) { c.onPoint(point(it)) }
        c.onPoint(staleFix(4))
        assertEquals(point(3), c.state.value.fix)
    }

    @Test
    fun `avisa cuando se apaga la ubicacion y cuando vuelve`() {
        val c = started()

        c.setLocationEnabled(false)
        assertEquals(GpsStatus.OFF, c.state.value.gps)

        // Vuelve sin ninguna lectura: se sigue buscando.
        c.setLocationEnabled(true)
        assertEquals(GpsStatus.SEARCHING, c.state.value.gps)

        // Con lecturas, vuelve al estado que corresponde a la última.
        c.onPoint(point(0))
        c.setLocationEnabled(false)
        c.setLocationEnabled(true)
        assertEquals(GpsStatus.OK, c.state.value.gps)

        c.onPoint(point(1).copy(accuracy = 300f))
        c.setLocationEnabled(false)
        c.setLocationEnabled(true)
        assertEquals(GpsStatus.WEAK, c.state.value.gps)
    }

    @Test
    fun `encender la ubicacion no tapa un fallo del GPS`() {
        val c = started()
        c.reportSourceFailure()
        c.setLocationEnabled(true)
        assertEquals(GpsStatus.ERROR, c.state.value.gps)
        // Y una lectura que llega después lo corrige.
        c.onPoint(point(0))
        assertEquals(GpsStatus.OK, c.state.value.gps)
    }

    @Test
    fun `sin recorrido activo no se marca ningun fallo del GPS`() {
        val c = TrackingController(FakeRepository())
        c.reportSourceFailure()
        assertEquals(GpsStatus.SEARCHING, c.state.value.gps)
    }

    @Test
    fun `guarda la zona del recorrido para dibujarla`() {
        val zone = listOf(-6.78 to -79.85, -6.78 to -79.84, -6.79 to -79.845)
        val c = TrackingController(FakeRepository())
        c.begin(9, 3, "Zona Norte", t0, zone, nowMillis = t0 + 1_000)

        assertEquals(zone, c.state.value.zone)
        assertEquals(t0 + 1_000, c.state.value.beganAtMillis)

        c.end()
        assertTrue(c.state.value.zone.isEmpty())
    }

    // ---- Aviso de salida de la zona --------------------------------------------------------------------------------------

    /** Una zona rectangular (lat -6.7850 a -6.7820, lng -79.8470 a -79.8440): los puntos de [point] 0 a 6 caen dentro o a menos de 50 m. */
    private val zone = listOf(-6.7820 to -79.8470, -6.7820 to -79.8440, -6.7850 to -79.8440, -6.7850 to -79.8470)

    /** Una lectura en la columna [i] (55 m por columna) tomada en el segundo [second] del recorrido. */
    private fun reading(i: Int, second: Int) = GeoPoint(-6.7835, -79.8466 + i * 0.0005, accuracy = 5f, speedMs = null, timeMillis = t0 + second * 1_000L)

    private fun inZone() = TrackingController(FakeRepository()).also { it.begin(9, 3, "Zona Norte", t0, zone) }

    @Test
    fun `sale de la zona tras tres lecturas seguidas fuera y vuelve tras dos dentro`() {
        val c = inZone()
        assertEquals(ZoneStatus.UNKNOWN, c.state.value.zoneStatus)

        // Dentro: a la segunda lectura ya se sabe que entró.
        c.onPoint(reading(0, 0)); assertEquals(ZoneStatus.UNKNOWN, c.state.value.zoneStatus)
        c.onPoint(reading(1, 5)); assertEquals(ZoneStatus.INSIDE, c.state.value.zoneStatus)
        // La columna 6 está a unos 44 m del borde: dentro de la holgura de 50 m.
        listOf(2, 3, 4, 5, 6).forEachIndexed { k, i -> c.onPoint(reading(i, 10 + k * 5)) }
        assertEquals(ZoneStatus.INSIDE, c.state.value.zoneStatus)

        // Afuera: una y dos lecturas no alcanzan; la tercera avisa.
        c.onPoint(reading(7, 35)); assertEquals(ZoneStatus.INSIDE, c.state.value.zoneStatus)
        c.onPoint(reading(8, 40)); assertEquals(ZoneStatus.INSIDE, c.state.value.zoneStatus)
        c.onPoint(reading(9, 45))
        val out = c.state.value
        assertEquals(ZoneStatus.OUTSIDE, out.zoneStatus)
        assertEquals(1, out.zoneAlerts)
        assertTrue("dice a cuántos metros del borde está", out.zoneDistanceM in 190..260)

        // Mientras sigue fuera no vuelve a avisar, pero la distancia se actualiza.
        c.onPoint(reading(10, 50))
        assertEquals(1, c.state.value.zoneAlerts)
        assertTrue(c.state.value.zoneDistanceM > out.zoneDistanceM)

        // Vuelve: dos lecturas dentro.
        c.onPoint(reading(2, 400)); assertEquals(ZoneStatus.OUTSIDE, c.state.value.zoneStatus)
        c.onPoint(reading(3, 405))
        assertEquals(ZoneStatus.INSIDE, c.state.value.zoneStatus)
        assertEquals(0, c.state.value.zoneDistanceM)

        // Y si sale otra vez, es otro aviso.
        c.onPoint(reading(8, 800)); c.onPoint(reading(9, 805)); c.onPoint(reading(10, 810))
        assertEquals(2, c.state.value.zoneAlerts)
    }

    @Test
    fun `una lectura suelta fuera de la zona no es una salida`() {
        val c = inZone()
        c.onPoint(reading(0, 0)); c.onPoint(reading(1, 5)); c.onPoint(reading(2, 10))
        c.onPoint(reading(8, 60))   // el GPS «saltó» afuera una vez
        c.onPoint(reading(3, 120))
        c.onPoint(reading(4, 125))

        assertEquals(ZoneStatus.INSIDE, c.state.value.zoneStatus)
        assertEquals(0, c.state.value.zoneAlerts)
    }

    @Test
    fun `si todavia no entro a su zona no se avisa que salio (va camino a ella)`() {
        val c = inZone()
        listOf(7, 8, 9, 10, 11).forEachIndexed { k, i -> c.onPoint(reading(i, k * 5)) }

        assertEquals(ZoneStatus.UNKNOWN, c.state.value.zoneStatus)
        assertEquals(0, c.state.value.zoneAlerts)
    }

    @Test
    fun `sin zona dibujada nunca se avisa`() {
        val c = started()
        repeat(6) { c.onPoint(point(it)) }
        assertEquals(ZoneStatus.UNKNOWN, c.state.value.zoneStatus)
    }

    @Test
    fun `las lecturas imprecisas no cuentan para la salida de la zona`() {
        val c = inZone()
        c.onPoint(reading(0, 0)); c.onPoint(reading(1, 5))
        repeat(4) { c.onPoint(reading(9 + it, 10 + it * 5).copy(accuracy = 300f)) }

        assertEquals(ZoneStatus.INSIDE, c.state.value.zoneStatus)
        assertEquals(0, c.state.value.zoneAlerts)
    }

    // ---- Pausa -----------------------------------------------------------------------------------------------------------

    @Test
    fun `en pausa no se registra la ruta pero se sigue viendo donde esta`() {
        val repo = FakeRepository()
        val c = started(repo)
        repeat(3) { c.onPoint(point(it)) }

        c.pause("almuerzo", sinceMillis = t0 + 30_000)
        assertTrue(c.state.value.paused)
        assertEquals("almuerzo", c.state.value.pauseReason)

        assertFalse(c.onPoint(point(3)))
        assertEquals(3, c.state.value.pointsCount)
        assertEquals(point(3), c.state.value.fix)
        assertFalse(c.shouldFlush())

        c.resume(addedSeconds = 600)
        assertFalse(c.state.value.paused)
        assertEquals(600, c.state.value.pausedBeforeS)
        assertTrue(c.onPoint(point(4)))
        assertEquals(4, c.state.value.pointsCount)
    }

    @Test
    fun `las pausas se suman y la que sigue abierta cuenta hasta ahora`() {
        val c = started()
        c.pause("averia", sinceMillis = t0)
        c.resume(300)
        c.pause("almuerzo", sinceMillis = t0 + 1_000_000)

        val s = c.state.value
        assertEquals(300 + 120L, c.pausedSeconds(s, nowMillis = t0 + 1_120_000))
        // Reanudar suma lo que duró y deja de contar.
        c.resume(120)
        assertEquals(420L, c.pausedSeconds(c.state.value, nowMillis = t0 + 9_999_000))
    }

    @Test
    fun `al retomar un recorrido en pausa vuelve a quedar en pausa con lo acumulado`() {
        val c = TrackingController(FakeRepository())
        c.begin(9, 3, "Zona Norte", t0, pausedAtMillis = t0 + 10_000, pauseReason = "combustible", pausedBeforeS = 90, incidentsCount = 2)

        val s = c.state.value
        assertTrue(s.paused)
        assertEquals("combustible", s.pauseReason)
        assertEquals(90, s.pausedBeforeS)
        assertEquals(2, s.incidentsCount)
        assertFalse(c.onPoint(point(0)))
    }

    @Test
    fun `lo que informa el sistema como pausas incluye la abierta y la app la resta`() {
        // El sistema dice 1 000 s de pausas en total y la abierta lleva 400 s: las ya terminadas son 600 s.
        assertEquals(600L, TrackingController.closedPausedSeconds(1_000, openPauseSinceMillis = t0 - 400_000, nowMillis = t0))
        // Sin pausa abierta, el total es el de las terminadas.
        assertEquals(1_000L, TrackingController.closedPausedSeconds(1_000, openPauseSinceMillis = null, nowMillis = t0))
        // Una diferencia de relojes nunca da un valor negativo.
        assertEquals(0L, TrackingController.closedPausedSeconds(100, openPauseSinceMillis = t0 - 900_000, nowMillis = t0))
    }

    @Test
    fun `cada incidencia reportada se cuenta y sin recorrido no pasa nada`() {
        val c = started()
        c.incidentReported(); c.incidentReported()
        assertEquals(2, c.state.value.incidentsCount)

        val idle = TrackingController(FakeRepository())
        idle.incidentReported()
        assertEquals(0, idle.state.value.incidentsCount)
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

    // ---- Vehículo detenido -----------------------------------------------------------------------------------------------

    /** Una lectura [meters] al norte del origen (111 320 m por grado de latitud) en el tick [i]. */
    private fun north(meters: Double, i: Int, accuracy: Float? = 5f, speedMs: Float? = null) =
        GeoPoint(-6.7835 + meters / 111_320.0, -79.8466, accuracy, speedMs, t0 + i * 5_000L)

    @Test
    fun `detenido con el GPS temblando no suma puntos ni distancia ni envia nada`() {
        val c = started()
        assertTrue(c.onPoint(north(0.0, 0, accuracy = 10f)))

        // Una hora parado: el teléfono «camina» hasta 9 m a cada lado del punto real.
        val jitter = listOf(6.0, -5.0, 8.0, -7.0, 4.0, 9.0, -6.0, 3.0, -9.0, 7.0)
        repeat(60) { assertFalse(c.onPoint(north(jitter[it % jitter.size], it + 1, accuracy = 10f))) }

        val s = c.state.value
        assertEquals(1, s.pointsCount)
        assertEquals(0.0, s.distanceM, 0.0)
        assertEquals(1, s.trail.size)
        assertFalse(c.shouldFlush())
        // Aun así se sigue marcando dónde cree el teléfono que está.
        assertEquals(t0 + 60 * 5_000L, s.fix!!.timeMillis)
        assertEquals(GpsStatus.OK, s.gps)
    }

    @Test
    fun `detenido la velocidad que se muestra es la del GPS y no la del temblor`() {
        val c = started()
        c.onPoint(north(0.0, 0))
        c.onPoint(north(9.0, 1, speedMs = 0f))
        assertEquals(0.0, c.state.value.speedKmh, 0.0)
        assertEquals(1, c.state.value.pointsCount)
    }

    @Test
    fun `un avance lento se registra al sumar el umbral y no se pierde`() {
        val c = started()
        c.onPoint(north(0.0, 0))
        // Cinco metros por lectura con 5 m de error (umbral 12,5 m): se compara con el último punto guardado.
        val kept = (1..9).map { c.onPoint(north(it * 5.0, it)) }
        assertEquals(listOf(false, false, true, false, false, true, false, false, true), kept)
        assertEquals(4, c.state.value.pointsCount)
        assertEquals(45.0, c.state.value.distanceM, 0.5)
    }

    @Test
    fun `un vehiculo que se mueve registra cada lectura aunque sean pocas`() {
        val c = started()
        // 30 m cada 5 s (22 km/h) con 5 m de error: todas superan el umbral.
        repeat(8) { assertTrue(c.onPoint(north(it * 30.0, it, speedMs = 6f))) }
        assertEquals(8, c.state.value.pointsCount)
        assertEquals(210.0, c.state.value.distanceM, 1.0)
    }

    @Test
    fun `arrancar despues de una parada vuelve a registrar la ruta`() {
        val c = started()
        c.onPoint(north(0.0, 0))
        repeat(20) { c.onPoint(north((it % 3) * 2.0, it + 1)) }
        assertEquals(1, c.state.value.pointsCount)

        assertTrue(c.onPoint(north(40.0, 30, speedMs = 5f)))
        assertEquals(2, c.state.value.pointsCount)
        assertEquals(40.0, c.state.value.distanceM, 1.0)
    }
}
