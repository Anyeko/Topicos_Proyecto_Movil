package pe.gob.rsu.conductor.ui.tour

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pe.gob.rsu.conductor.location.GeoPoint
import pe.gob.rsu.conductor.location.GpsStatus
import pe.gob.rsu.conductor.location.TrackSnapshot

class GpsLabelTest {
    private val t0 = 1_700_000_000_000L

    private fun snapshot(
        gps: GpsStatus = GpsStatus.SEARCHING, fix: GeoPoint? = null, fixAt: Long = 0, began: Long = t0,
    ) = TrackSnapshot(active = true, startedAtMillis = t0, beganAtMillis = began, fix = fix, fixReceivedAtMillis = fixAt, gps = gps)

    private fun fix(accuracy: Float? = 5f) = GeoPoint(-6.7775, -79.8401, accuracy, null, t0)

    @Test
    fun `buscando sin consejo al principio y con consejo si tarda`() {
        val soon = gpsLabel(snapshot(), t0 + 5_000)
        assertEquals("Buscando GPS…", soon.text)
        assertFalse(soon.problem)
        assertNull(soon.hint)

        val late = gpsLabel(snapshot(), t0 + GPS_SEARCH_HINT_AFTER_MS + 1)
        assertEquals("Buscando GPS…", late.text)
        assertNotNull(late.hint)
        assertTrue(late.hint!!.contains("lugar abierto"))
    }

    @Test
    fun `con buena senal muestra las coordenadas y no hay problema`() {
        val label = gpsLabel(snapshot(GpsStatus.OK, fix(), t0), t0 + 4_000)
        assertEquals("-6.7775, -79.8401", label.text)
        assertEquals("GPS activo", label.short)
        assertFalse(label.problem)
        assertNull(label.hint)
    }

    @Test
    fun `senal debil dice la precision y que no se guardan puntos`() {
        val label = gpsLabel(snapshot(GpsStatus.WEAK, fix(250f), t0), t0 + 4_000)
        assertEquals("Señal débil (±250 m)", label.text)
        assertTrue(label.problem)
        assertTrue(label.hint!!.contains("no se guardan"))
    }

    @Test
    fun `con solo la ubicacion aproximada aconseja activar la precisa`() {
        val label = gpsLabel(snapshot(GpsStatus.WEAK, fix(2000f), t0), t0 + 4_000, preciseGranted = false)
        assertTrue(label.hint!!.contains("Ubicación precisa"))
    }

    @Test
    fun `ubicacion apagada y fallo de acceso`() {
        val off = gpsLabel(snapshot(GpsStatus.OFF, fix(), t0), t0)
        assertEquals("GPS apagado", off.text)
        assertTrue(off.problem)
        assertTrue(off.hint!!.contains("Actívela"))

        val error = gpsLabel(snapshot(GpsStatus.ERROR), t0)
        assertEquals("Sin acceso al GPS", error.text)
        assertTrue(error.hint!!.contains("permiso"))
    }

    @Test
    fun `el aviso de apagado manda sobre una lectura vieja`() {
        val label = gpsLabel(snapshot(GpsStatus.OFF, fix(), t0), t0 + 10 * 60_000)
        assertEquals("GPS apagado", label.text)
    }

    @Test
    fun `si dejan de llegar lecturas dice hace cuanto se perdio la senal`() {
        val state = snapshot(GpsStatus.OK, fix(), t0)

        val seconds = gpsLabel(state, t0 + 45_000)
        assertEquals("Sin señal hace 45 s", seconds.text)
        assertEquals("Sin señal", seconds.short)
        assertTrue(seconds.problem)

        assertEquals("Sin señal hace 5 min", gpsLabel(state, t0 + 5 * 60_000).text)
        // Justo antes del límite todavía se considera señal.
        assertFalse(gpsLabel(state, t0 + GPS_LOST_AFTER_MS).problem)
    }

    @Test
    fun `en pausa se dice que no se registra la ruta y no se alarma por la senal`() {
        val paused = snapshot(GpsStatus.OK, fix(), t0).copy(paused = true)

        // Aunque hayan pasado minutos sin lecturas: en pausa es lo esperado.
        val label = gpsLabel(paused, t0 + 10 * 60_000)
        assertEquals("En pausa", label.text)
        assertFalse(label.problem)
        assertTrue(label.hint!!.contains("No se registra la ruta"))
    }
}
