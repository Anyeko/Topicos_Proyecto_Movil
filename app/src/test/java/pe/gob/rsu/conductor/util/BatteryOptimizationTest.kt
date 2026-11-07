package pe.gob.rsu.conductor.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryOptimizationTest {
    @Test
    fun `se pregunta al abrir la app cuando el ahorro de bateria la restringe`() {
        assertTrue(BatteryOptimization.shouldAsk(restricted = true, alreadyAskedInThisSession = false))
    }

    @Test
    fun `no se pregunta si ya no hay restriccion`() {
        assertFalse(BatteryOptimization.shouldAsk(restricted = false, alreadyAskedInThisSession = false))
    }

    @Test
    fun `no se vuelve a preguntar en la misma apertura aunque siga restringida`() {
        assertFalse(BatteryOptimization.shouldAsk(restricted = true, alreadyAskedInThisSession = true))
    }
}
