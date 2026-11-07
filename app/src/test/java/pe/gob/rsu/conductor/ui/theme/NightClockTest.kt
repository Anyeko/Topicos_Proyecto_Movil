package pe.gob.rsu.conductor.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** El tema oscuro del turno de noche: de 22:00 a 06:00 en «Automático», o siempre/nunca si el conductor lo elige. */
class NightClockTest {
    @Test
    fun `es de noche de las 22 a las 6`() {
        listOf(22, 23, 0, 1, 5).forEach { assertTrue("a las $it", NightClock.isNight(it)) }
        listOf(6, 7, 12, 18, 21).forEach { assertFalse("a las $it", NightClock.isNight(it)) }
    }

    @Test
    fun `en automatico el tema oscuro sigue a la noche`() {
        assertTrue(NightClock.useDark(ThemeMode.AUTO, 23))
        assertFalse(NightClock.useDark(ThemeMode.AUTO, 14))
    }

    @Test
    fun `claro y oscuro no dependen de la hora`() {
        listOf(0, 8, 15, 23).forEach {
            assertTrue(NightClock.useDark(ThemeMode.DARK, it))
            assertFalse(NightClock.useDark(ThemeMode.LIGHT, it))
        }
    }

    @Test
    fun `el modo se guarda por su clave y lo desconocido vuelve a automatico`() {
        ThemeMode.entries.forEach { assertEquals(it, ThemeMode.fromKey(it.key)) }
        assertEquals(ThemeMode.AUTO, ThemeMode.fromKey(null))
        assertEquals(ThemeMode.AUTO, ThemeMode.fromKey("sepia"))
    }
}
