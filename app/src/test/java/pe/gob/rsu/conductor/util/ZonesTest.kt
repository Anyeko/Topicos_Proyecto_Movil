package pe.gob.rsu.conductor.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import pe.gob.rsu.conductor.data.model.FollowPoint
import pe.gob.rsu.conductor.data.model.Zone

class ZonesTest {
    /** Una zona rectangular: de [south] a [north] de latitud y de -79.8450 a -79.8410 de longitud. */
    private fun zone(id: Long, name: String, south: Double, north: Double) = Zone(
        id, name,
        polygon = listOf(listOf(south, -79.8450), listOf(south, -79.8410), listOf(north, -79.8410), listOf(north, -79.8450)),
    )

    private val norte = zone(1, "Zona Norte", -6.7600, -6.7560)
    private val sur = zone(2, "Zona Sur", -6.7680, -6.7640)

    // ---- ZoneFinder ------------------------------------------------------------------------------------------------------

    @Test
    fun `la zona que contiene el punto es la que se encuentra`() {
        assertEquals("Zona Norte", ZoneFinder.find(listOf(sur, norte), -6.7580, -79.8430)?.name)
        assertEquals("Zona Sur", ZoneFinder.find(listOf(sur, norte), -6.7660, -79.8430)?.name)
    }

    @Test
    fun `un punto fuera de todas las zonas no tiene zona`() {
        // Entre las dos zonas (a unos 450 m de cada una) y muy lejos de ambas.
        assertNull(ZoneFinder.find(listOf(norte, sur), -6.7620, -79.8430))
        assertNull(ZoneFinder.find(listOf(norte, sur), -6.9000, -79.9000))
    }

    @Test
    fun `un punto a pocos metros del borde cuenta como de esa zona`() {
        // 0,00018° de latitud son unos 20 m: el perímetro se dibuja a mano y el GPS tiene su error.
        assertEquals("Zona Norte", ZoneFinder.find(listOf(norte, sur), -6.7560 + 0.00018, -79.8430)?.name)
    }

    @Test
    fun `a mas de la tolerancia del borde ya no es de la zona`() {
        // 0,0010° son unos 110 m, más de los 50 m de tolerancia.
        assertNull(ZoneFinder.find(listOf(norte, sur), -6.7560 + 0.0010, -79.8430))
    }

    @Test
    fun `si cae cerca de dos zonas gana la mas cercana`() {
        val a = zone(1, "A", -6.7600, -6.7560)
        val b = zone(2, "B", -6.7556, -6.7500) // su borde sur queda unos 44 m por encima del borde norte de A
        // El punto está fuera de las dos: a unos 11 m del borde de A y a unos 33 m del de B (cerca de ambas).
        assertEquals("A", ZoneFinder.find(listOf(b, a), -6.7559, -79.8430)?.name)
        assertEquals("B", ZoneFinder.find(listOf(a, b), -6.7557, -79.8430)?.name)
    }

    @Test
    fun `una zona sin dibujar no se puede ubicar`() {
        val sinDibujar = Zone(3, "Sin dibujar", polygon = listOf(listOf(-6.7580, -79.8430), listOf(-6.7581, -79.8431)))

        assertNull(ZoneFinder.find(listOf(sinDibujar), -6.7580, -79.8430))
        assertNull(ZoneFinder.find(emptyList(), -6.7580, -79.8430))
    }

    // ---- FollowMerge ------------------------------------------------------------------------------------------------------

    private fun point(id: Long, time: String) = FollowPoint(id, -6.75 - id / 10000.0, -79.84, "2026-11-07T$time-05:00")

    @Test
    fun `los puntos nuevos se suman a los anteriores`() {
        val merged = FollowMerge.merge(listOf(point(1, "06:00:00"), point(2, "06:00:05")), listOf(point(3, "06:00:10")))

        assertEquals(listOf(1L, 2L, 3L), merged.map { it.id })
    }

    @Test
    fun `un punto que ya estaba no se repite`() {
        val merged = FollowMerge.merge(listOf(point(1, "06:00:00"), point(2, "06:00:05")), listOf(point(2, "06:00:05"), point(3, "06:00:10")))

        assertEquals(listOf(1L, 2L, 3L), merged.map { it.id })
    }

    @Test
    fun `un lote que llega tarde queda en su lugar por la hora de captura`() {
        // El punto 4 se guardó después pero se capturó entre el 1 y el 2.
        val merged = FollowMerge.merge(listOf(point(1, "06:00:00"), point(2, "06:00:10"), point(3, "06:00:20")), listOf(point(4, "06:00:05")))

        assertEquals(listOf(1L, 4L, 2L, 3L), merged.map { it.id })
    }

    @Test
    fun `sin puntos nuevos queda la misma lista`() {
        val current = listOf(point(1, "06:00:00"))

        assertSame(current, FollowMerge.merge(current, emptyList()))
    }

    @Test
    fun `el ultimo numero es el mayor aunque no sea el ultimo de la lista`() {
        assertEquals(0L, FollowMerge.lastId(emptyList()))
        assertEquals(4L, FollowMerge.lastId(listOf(point(1, "06:00:00"), point(4, "06:00:05"), point(2, "06:00:10"))))
    }
}
