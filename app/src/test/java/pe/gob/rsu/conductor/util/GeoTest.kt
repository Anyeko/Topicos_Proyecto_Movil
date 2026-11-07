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
}
