package pe.gob.rsu.conductor.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeoTest {
    @Test
    fun `un grado de latitud mide unos 111 km`() {
        val d = Geo.distance(0.0, 0.0, 1.0, 0.0)
        assertEquals(111_195.0, d, 50.0)
    }

    @Test
    fun `la distancia entre el mismo punto es cero`() {
        assertEquals(0.0, Geo.distance(-6.7835, -79.8466, -6.7835, -79.8466), 0.0001)
    }

    @Test
    fun `la distancia es simetrica`() {
        val a = Geo.distance(-6.7835, -79.8466, -6.7712, -79.8401)
        val b = Geo.distance(-6.7712, -79.8401, -6.7835, -79.8466)
        assertEquals(a, b, 0.0001)
    }

    @Test
    fun `una milesima de longitud en Chiclayo son unos 110 metros`() {
        val d = Geo.distance(-6.7835, -79.8466, -6.7835, -79.8456)
        assertEquals(110.4, d, 1.0)
    }

    @Test
    fun `longitud de una trayectoria suma sus tramos`() {
        val a = -6.7835 to -79.8466
        val b = -6.7835 to -79.8456
        val c = -6.7825 to -79.8456
        val total = Geo.pathLength(listOf(a, b, c))
        assertEquals(Geo.distance(a.first, a.second, b.first, b.second) + Geo.distance(b.first, b.second, c.first, c.second), total, 0.0001)
    }

    @Test
    fun `ir de California a Chiclayo en cinco segundos es un salto imposible`() {
        assertTrue(Geo.isJump(37.4219983, -122.084, 0, -6.7835, -79.8466, 5_000))
    }

    @Test
    fun `marchar a 22 km por hora o ir rapido pero posible no es un salto`() {
        // 31 m en 5 s (22 km/h) y 150 m en 5 s (108 km/h).
        assertFalse(Geo.isJump(-6.7835, -79.8466, 0, -6.7835, -79.8463, 5_000))
        assertFalse(Geo.isJump(-6.7835, -79.8466, 0, -6.7835, -79.8453, 5_000))
    }

    @Test
    fun `el temblor del GPS a pocos metros nunca es un salto aunque sea instantaneo`() {
        assertFalse(Geo.isJump(-6.7835, -79.8466, 0, -6.7835, -79.8462, 100))
        assertFalse(Geo.isJump(-6.7835, -79.8466, 1_000, -6.7835, -79.8462, 1_000))
    }

    @Test
    fun `una trayectoria con menos de dos puntos mide cero`() {
        assertEquals(0.0, Geo.pathLength(emptyList()), 0.0)
        assertEquals(0.0, Geo.pathLength(listOf(-6.78 to -79.84)), 0.0)
    }

    // ---- Zona --------------------------------------------------------------------------------------------------------------

    /** Una zona rectangular: latitud -6.7850 a -6.7820, longitud -79.8470 a -79.8440. */
    private val box = listOf(-6.7820 to -79.8470, -6.7820 to -79.8440, -6.7850 to -79.8440, -6.7850 to -79.8470)

    @Test
    fun `un punto esta dentro o fuera del poligono`() {
        assertTrue(Geo.contains(box, -6.7835, -79.8455))
        assertFalse(Geo.contains(box, -6.7835, -79.8430))
        assertFalse(Geo.contains(box, -6.7800, -79.8455))
    }

    @Test
    fun `la distancia al borde se mide en metros, dentro o fuera`() {
        // 0,0001° de longitud ≈ 11 m: a esa distancia del borde este, por dentro y por fuera.
        assertEquals(11.0, Geo.distanceToEdge(box, -6.7835, -79.8441), 1.0)
        assertEquals(11.0, Geo.distanceToEdge(box, -6.7835, -79.8439), 1.0)
        // Más allá de una esquina se mide a la esquina.
        assertEquals(156.0, Geo.distanceToEdge(box, -6.7810, -79.8430), 5.0)
        assertEquals(Double.POSITIVE_INFINITY, Geo.distanceToEdge(listOf(-6.7 to -79.8), -6.7, -79.8), 0.0)
    }

    @Test
    fun `se perdona hasta 50 metros fuera del borde por el error del GPS y del dibujo`() {
        assertTrue(Geo.isWithinZone(box, -6.7835, -79.8455))      // dentro
        assertTrue(Geo.isWithinZone(box, -6.7835, -79.8436))      // a unos 44 m del borde: dentro de la holgura
        assertFalse(Geo.isWithinZone(box, -6.7835, -79.8430))     // a unos 110 m: fuera
        assertFalse(Geo.isWithinZone(box, -6.7835, -79.8436, toleranceM = 0.0))
    }

    @Test
    fun `una zona sin dibujar no se puede incumplir`() {
        assertTrue(Geo.isWithinZone(emptyList(), -6.7835, -79.8430))
        assertTrue(Geo.isWithinZone(listOf(-6.7 to -79.8, -6.8 to -79.8), -6.0, -79.0))
    }

    @Test
    fun `porcentaje del recorrido dentro de la zona`() {
        val points = listOf(-79.8465, -79.8460, -79.8455, -79.8430).map { -6.7835 to it }
        assertEquals(75, Geo.insidePercent(box, points))
        assertEquals(null, Geo.insidePercent(box, emptyList()))
        assertEquals(null, Geo.insidePercent(emptyList(), points))
    }

    // ---- Vehículo detenido (el GPS «tiembla» aunque no se mueva) ----------------------------------------------------------

    @Test
    fun `el umbral de movimiento crece con el error que declara la lectura y tiene tope`() {
        assertEquals(3.0, Geo.moveThreshold(null), 0.0001)
        assertEquals(3.0, Geo.moveThreshold(1f), 0.0001)
        assertEquals(12.5, Geo.moveThreshold(5f), 0.0001)
        assertEquals(25.0, Geo.moveThreshold(10f), 0.0001)
        assertEquals(30.0, Geo.moveThreshold(80f), 0.0001)
    }

    @Test
    fun `hasta el umbral no es movimiento y mas alla si`() {
        assertFalse(Geo.hasMoved(12.5, 5f, null))
        assertTrue(Geo.hasMoved(12.6, 5f, null))
        assertFalse(Geo.hasMoved(0.0, null, null))
        assertTrue(Geo.hasMoved(3.5, null, null))
    }

    @Test
    fun `si la velocidad dice que esta detenido un tramo corto no es movimiento`() {
        // El Doppler marca casi 0: la posición «saltó» 20 m pero el vehículo no se movió.
        assertFalse(Geo.hasMoved(20.0, 3f, 0.1f))
        // A 0,5 m/s o más sí se mueve.
        assertTrue(Geo.hasMoved(20.0, 3f, 0.5f))
        // Un salto de 50 m o más no es ruido aunque la velocidad diga lo contrario.
        assertTrue(Geo.hasMoved(60.0, 3f, 0.1f))
        // Sin dato de velocidad manda solo el umbral.
        assertTrue(Geo.hasMoved(20.0, 3f, null))
    }
}
