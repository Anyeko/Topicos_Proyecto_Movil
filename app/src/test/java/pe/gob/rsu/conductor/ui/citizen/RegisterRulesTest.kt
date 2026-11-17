package pe.gob.rsu.conductor.ui.citizen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RegisterRulesTest {
    @Test
    fun `el DNI tiene exactamente ocho digitos`() {
        assertNull(RegisterRules.dni("71234567"))
        assertNotNull(RegisterRules.dni("1234567"))
        assertNotNull(RegisterRules.dni("123456789"))
        assertNotNull(RegisterRules.dni("1234567a"))
        assertNotNull(RegisterRules.dni(""))
    }

    @Test
    fun `los nombres aceptan tildes enies y espacios pero no numeros`() {
        assertNull(RegisterRules.name("Ana María"))
        assertNull(RegisterRules.name("José Ñañez"))
        assertNull(RegisterRules.lastname("De la Cruz-Núñez"))
        assertNull(RegisterRules.lastname("O'Donnell"))
        assertNotNull(RegisterRules.name("Ana 2"))
        assertNotNull(RegisterRules.name("   "))
        assertNotNull(RegisterRules.lastname(""))
        assertNotNull(RegisterRules.lastname("<b>x</b>"))
    }

    @Test
    fun `el correo necesita arroba y dominio`() {
        assertNull(RegisterRules.email("ana@correo.com"))
        assertNull(RegisterRules.email("  ana.q@mail.pe "))
        assertNotNull(RegisterRules.email("ana"))
        assertNotNull(RegisterRules.email("ana@correo"))
        assertNotNull(RegisterRules.email("ana @correo.com"))
        assertNotNull(RegisterRules.email(""))
    }

    @Test
    fun `la contrasena tiene al menos ocho caracteres`() {
        assertNull(RegisterRules.password("12345678"))
        assertNull(RegisterRules.password("una clave larga"))
        assertEquals("La contraseña debe tener al menos 8 caracteres.", RegisterRules.password("1234567"))
    }

    @Test
    fun `hay que elegir una zona`() {
        assertNull(RegisterRules.zone(3))
        assertEquals("Seleccione su zona.", RegisterRules.zone(null))
    }

    @Test
    fun `el registro esta completo solo con todos los datos bien escritos`() {
        val ok = RegisterState(dni = "71234567", name = "Ana María", lastname = "Quispe", email = "ana@correo.com", password = "clave-segura", zoneId = 1, zoneName = "Zona Norte")

        assertTrue(ok.valid)
        assertFalse(ok.copy(zoneId = null).valid)
        assertFalse(ok.copy(password = "corta").valid)
        assertFalse(ok.copy(dni = "123").valid)
    }

    @Test
    fun `los errores solo se muestran despues de intentar enviar`() {
        val bad = RegisterState(dni = "12", name = "", lastname = "", email = "x", password = "1", zoneId = null)

        assertNull(bad.errorOf("dni"))
        assertNull(bad.errorOf("zone"))
        val shown = bad.copy(validate = true)
        assertNotNull(shown.errorOf("dni"))
        assertNotNull(shown.errorOf("name"))
        assertNotNull(shown.errorOf("lastname"))
        assertNotNull(shown.errorOf("email"))
        assertNotNull(shown.errorOf("password"))
        assertNotNull(shown.errorOf("zone"))
    }

    @Test
    fun `cada cantidad de estrellas tiene su frase`() {
        assertEquals("Toque las estrellas para calificar", starsLabel(0))
        assertEquals("Muy malo", starsLabel(1))
        assertEquals("Regular", starsLabel(3))
        assertEquals("Excelente", starsLabel(5))
    }
}
